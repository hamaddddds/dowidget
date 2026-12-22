package app.dowidget.data.repo

import app.dowidget.data.Defaults
import app.dowidget.data.Station
import app.dowidget.data.StationRepository
import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.StationDto
import app.dowidget.data.internal.DiskCache
import app.dowidget.data.internal.Jakarta
import kotlinx.serialization.builtins.ListSerializer
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Rail stations only (KCI, MRT, LRT, airport rail); TransJakarta stops are not route choices. Refreshed daily. */
internal class StationRepositoryImpl(
    private val api: CommuteApi,
    private val cache: DiskCache,
    private val clock: () -> Long,
) : StationRepository {

    @Volatile private var memo: List<StationDto>? = null

    internal suspend fun rows(allowNetwork: Boolean): List<StationDto> {
        val cached = cache.read(NAME, ListSerializer(StationDto.serializer()))
        val fresh = cached != null && Jakarta.dateIso(cached.savedAt) == Jakarta.dateIso(clock())
        if (allowNetwork && !fresh) {
            try {
                val list = api.railStations().filter { it.operator != "TJ" }
                cache.write(NAME, ListSerializer(StationDto.serializer()), list, clock())
                memo = list
                return list
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // fall through to cache
            }
        }
        memo?.let { return it }
        val list = cached?.data ?: FALLBACK
        memo = list
        return list
    }

    override suspend fun all(): List<Station> =
        rows(allowNetwork = true).sortedByDescending { it.score }.map(Mappers::station)

    override suspend fun search(query: String): List<Station> {
        val q = norm(query)
        val list = rows(allowNetwork = true)
        if (q.isEmpty()) return list.sortedByDescending { it.score }.map(Mappers::station)
        return list.mapNotNull { s ->
            val name = norm(s.name)
            val official = norm(s.officialName ?: "")
            val code = s.code.lowercase(Locale.ROOT)
            val rank = when {
                code == q || name == q -> 0
                name.startsWith(q) || official.startsWith(q) -> 1
                name.split(' ').any { it.startsWith(q) } -> 2
                name.contains(q) || official.contains(q) -> 3
                else -> return@mapNotNull null
            }
            Triple(rank, -s.score, s)
        }.sortedWith(compareBy({ it.first }, { it.second })).map { Mappers.station(it.third) }
    }

    override suspend fun nearest(lat: Double, lon: Double, n: Int): List<Station> =
        rows(allowNetwork = true)
            .filter { it.latitude != null && it.longitude != null }
            .sortedBy { distanceMeters(lat, lon, it.latitude!!, it.longitude!!) }
            .take(n)
            .map(Mappers::station)

    /** Coordinates for a station id from cache (no network), for weather lookups. */
    internal suspend fun coordinates(station: Station): Pair<Double, Double>? {
        if (station.lat != 0.0 || station.lon != 0.0) return station.lat to station.lon
        val row = rows(allowNetwork = false).firstOrNull { it.id == station.id } ?: return null
        val la = row.latitude ?: return null
        val lo = row.longitude ?: return null
        return la to lo
    }

    companion object {
        private const val NAME = "stations"

        private fun norm(s: String): String =
            s.lowercase(Locale.ROOT).replace("stasiun", "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2 * r * asin(sqrt(a))
        }

        private val FALLBACK: List<StationDto> = listOf(
            StationDto(Defaults.kranji.id, "Kranji", "KRANJI", "KRI", "KCI", "CGK", listOf("KCI:C"), Defaults.kranji.lat, Defaults.kranji.lon, 46.0),
            StationDto(Defaults.sudirman.id, "Sudirman", "SUDIRMAN", "SUD", "KCI", "CGK", listOf("KCI:C"), Defaults.sudirman.lat, Defaults.sudirman.lon, 80.0),
        )
    }
}
