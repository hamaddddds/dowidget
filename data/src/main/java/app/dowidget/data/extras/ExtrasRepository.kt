package app.dowidget.data.extras

import app.dowidget.data.AirQuality
import app.dowidget.data.Quake
import app.dowidget.data.RainOutlook
import app.dowidget.data.Route
import app.dowidget.data.TjInfo
import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.DensityDto
import app.dowidget.data.api.TransferDto
import app.dowidget.data.internal.DiskCache
import app.dowidget.data.internal.Jakarta
import app.dowidget.data.internal.attempt
import kotlinx.serialization.Serializable
import java.time.LocalDateTime

@Serializable
internal data class RainCache(val originKey: String, val destKey: String, val origin: RainSeries, val dest: RainSeries)

@Serializable
internal data class TjHalte(val stationId: String, val name: String, val routes: List<String>, val forStation: String)

@Serializable
internal data class TjHeadway(val stationId: String, val day: String, val hour: Int, val minutes: Int?)

/**
 * Weather, air, quake, TransJakarta and crowding. Fetched by the sync worker, read from cache by widgets.
 * Density is a schedule-based estimate from the API, never live data.
 */
internal class ExtrasRepository(
    private val commute: CommuteApi,
    private val api: ExtrasApi,
    private val cache: DiskCache,
    private val clock: () -> Long,
) {
    private fun key(lat: Double, lon: Double) = "%.3f,%.3f".format(java.util.Locale.ROOT, lat, lon)

    suspend fun refresh(route: Route, origin: Pair<Double, Double>?, dest: Pair<Double, Double>?, now: Long) {
        if (origin != null && dest != null) attempt {
            val o = api.rain(origin.first, origin.second)
            val d = api.rain(dest.first, dest.second)
            cache.write(RAIN, RainCache.serializer(), RainCache(key(origin.first, origin.second), key(dest.first, dest.second), o, d), now)
        }
        if (origin != null) attempt {
            val a = api.air(origin.first, origin.second)
            if (a != null) cache.write(AIR, AirQuality.serializer(), a, now)
        }
        attempt {
            val q = api.quake()
            if (q != null) cache.write(QUAKE, Quake.serializer(), q, now)
        }
        val sd = Jakarta.serviceDate(now)
        val day = Jakarta.dayType(sd)
        attempt { refreshDensity(route.from.id, day, now) }
        attempt { refreshTj(route.to.id, day, now) }
    }

    private suspend fun refreshDensity(stationId: String, day: String, now: Long) {
        val name = "density_${stationId}_$day"
        val cached = cache.read(name, DensityDto.serializer())
        if (cached != null && Jakarta.dateIso(cached.savedAt) == Jakarta.dateIso(now)) return
        cache.write(name, DensityDto.serializer(), commute.density(stationId, day), now)
    }

    private suspend fun refreshTj(destId: String, day: String, now: Long) {
        val cachedHalte = cache.read(TJ_HALTE, TjHalte.serializer())?.takeIf {
            it.data.forStation == destId && now - it.savedAt < 7 * DAY
        }?.data
        val halte: TjHalte = cachedHalte ?: (pickHalte(destId, commute.transfers(destId)) ?: return).also {
            cache.write(TJ_HALTE, TjHalte.serializer(), it, now)
        }
        val hour = Jakarta.hour(now)
        val hw = commute.headway(halte.stationId, day, hour)
        val secs = hw.filter { row -> halte.routes.any { row.line == "TJ:$it" } }.mapNotNull { it.headwayS }.minOrNull()
        val minutes = secs?.let { Math.round(it / 60.0).toInt().coerceAtLeast(1) }
        cache.write(TJ_HEADWAY, TjHeadway.serializer(), TjHeadway(halte.stationId, day, hour, minutes), now)
    }

    // ---- reading (no network) ----

    suspend fun rain(origin: Pair<Double, Double>?, dest: Pair<Double, Double>?, now: Long): RainOutlook? {
        val c = cache.read(RAIN, RainCache.serializer()) ?: return null
        if (now - c.savedAt > 12 * HOUR) return null
        if (origin != null && c.data.originKey != key(origin.first, origin.second)) return null
        if (dest != null && c.data.destKey != key(dest.first, dest.second)) return null
        return RainMath.outlook(c.data.origin, c.data.dest, now)
    }

    suspend fun air(now: Long): AirQuality? {
        val c = cache.read(AIR, AirQuality.serializer()) ?: return null
        return if (now - c.savedAt > 6 * HOUR) null else c.data
    }

    suspend fun quake(): Quake? = cache.read(QUAKE, Quake.serializer())?.data

    suspend fun density(stationId: String, now: Long): Int? {
        val sd = Jakarta.serviceDate(now)
        val c = cache.read("density_${stationId}_${Jakarta.dayType(sd)}", DensityDto.serializer()) ?: return null
        return DensityMath.levelAt(c.data, Jakarta.hour(now))
    }

    suspend fun tj(destId: String, now: Long): TjInfo? {
        val halte = cache.read(TJ_HALTE, TjHalte.serializer())?.data?.takeIf { it.forStation == destId } ?: return null
        val hw = cache.read(TJ_HEADWAY, TjHeadway.serializer())
            ?.takeIf { it.data.stationId == halte.stationId && now - it.savedAt < 3 * HOUR }?.data
        return TjInfo(halte.name, halte.routes, hw?.minutes)
    }

    companion object {
        private const val RAIN = "rain"
        private const val AIR = "air"
        private const val QUAKE = "quake"
        private const val TJ_HALTE = "tj_halte"
        private const val TJ_HEADWAY = "tj_headway"
        private const val HOUR = 3_600_000L
        private const val DAY = 86_400_000L

        /** Nearest TransJakarta halte reachable from the destination (INTERNAL transfer), shuttles ("ST") left out. */
        fun pickHalte(destId: String, transfers: List<TransferDto>): TjHalte? {
            val t = transfers
                .filter { it.toStation.operator == "TJ" && !it.toStation.id.isNullOrBlank() }
                .sortedWith(compareBy({ if (it.dataType == "INTERNAL") 0 else 1 }, { it.distanceM }))
                .firstOrNull() ?: return null
            val routes = t.toStation.lines
                .map { it.substringAfter(':') }
                .filter { it.isNotBlank() && !it.endsWith("ST") }
            return TjHalte(t.toStation.id!!, t.toStation.name, routes, destId)
        }
    }
}

internal object DensityMath {
    /** Level 0..3 for an hour: the midpoint of the API's min..max estimate, rounded up. Null = no service. */
    fun levelAt(d: DensityDto, hour: Int): Int? {
        val lv = d.hours.firstOrNull { it.hour == hour }?.level ?: return null
        return ((lv.min + lv.max + 1) / 2).coerceIn(0, 3)
    }
}

internal object RainMath {
    const val UMBRELLA_PCT = 40

    private fun at(series: RainSeries, t: LocalDateTime): Int? {
        val key = t.withMinute(0).withSecond(0).withNano(0).toString().take(16)   // "2026-12-22T07:00"
        val i = series.times.indexOfFirst { it.startsWith(key) }
        return if (i >= 0) series.pct.getOrNull(i) else null
    }

    /**
     * chanceNow = origin, max of this and next hour. chanceLater = destination around the usual return (17:00-19:00).
     * bringUmbrella when either side reaches 40% in its commute window (origin: next 3 hours; destination: 16:00-20:00).
     * After 20:00 everything looks at tomorrow's commute (origin 06:00-09:00).
     */
    fun outlook(origin: RainSeries, dest: RainSeries, now: Long): RainOutlook {
        val z = Jakarta.zoned(now).toLocalDateTime()
        val hourly = (0 until 12).map { at(origin, z.plusHours(it.toLong())) ?: 0 }
        val tomorrow = z.hour >= 20
        val baseDay = if (tomorrow) z.toLocalDate().plusDays(1) else z.toLocalDate()
        val originWindow = if (tomorrow) (6..9).map { baseDay.atTime(it, 0) } else (0..2).map { z.plusHours(it.toLong()) }
        val destWindow = (16..20).map { baseDay.atTime(it, 0) }.filter { tomorrow || it.hour >= z.hour }
        val originMax = originWindow.mapNotNull { at(origin, it) }.maxOrNull() ?: 0
        val destMax = destWindow.mapNotNull { at(dest, it) }.maxOrNull() ?: 0
        val now2 = maxOf(at(origin, z) ?: 0, at(origin, z.plusHours(1)) ?: 0)
        val later = (17..19).mapNotNull { at(dest, baseDay.atTime(it, 0)) }.maxOrNull() ?: destMax
        return RainOutlook(
            chanceNowPct = now2,
            chanceLaterPct = later,
            hourlyPct = hourly,
            bringUmbrella = originMax >= UMBRELLA_PCT || destMax >= UMBRELLA_PCT,
        )
    }
}
