package app.dowidget.wear.ui

import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchState
import app.dowidget.data.watch.WatchStop
import app.dowidget.data.watch.WatchTrain
import app.dowidget.wear.core.WatchModel
import java.util.Calendar

/**
 * Pure view models for the watch app (no Compose, no Android): what each part of the home list says
 * for a given state and clock. The composables only lay these out, so renders and tests agree.
 */
object HomeModel {
    private const val MIN = 60_000L
    const val SOON_MS = 2 * MIN
    const val COUNTDOWN_MS = 60 * MIN

    sealed interface Hero {
        /** A train to catch. [big] is the countdown ("6:59"), "Sekarang" or a clock ("13.35"). */
        data class Train(
            val toName: String,
            val big: String,
            val bigIsWord: Boolean,
            val sub: String,
            val foot: String,
            val progress: Float,
            val soon: Boolean,
            val last: Boolean,
            val stale: Boolean,
        ) : Hero

        /** Fresh data, but no train left today. */
        data class Done(val nickname: String) : Hero

        /** Nothing to show: never got data ([stale] = false) or the data is old and ran out ([stale] = true). */
        data class NoData(val stale: Boolean) : Hero
    }

    fun hero(state: WatchState?, now: Long): Hero {
        state ?: return Hero.NoData(stale = false)
        val stale = WatchModel.isStale(state, now)
        val next = WatchModel.next(state, now)
            ?: return if (stale) Hero.NoData(stale = true) else Hero.Done(state.nickname.ifBlank { "ham" })
        val t = next.train
        val ms = next.msLeft
        val platform = t.platform?.takeIf { it.isNotBlank() }
        return when {
            ms < SOON_MS -> Hero.Train(
                toName = state.toName, big = "Sekarang", bigIsWord = true, sub = "${countdown(ms)} lagi",
                foot = foot(t, platform), progress = next.progress, soon = true, last = next.isLast, stale = stale,
            )
            ms < COUNTDOWN_MS -> Hero.Train(
                toName = state.toName, big = (ms / 60_000L).toString(), bigIsWord = false, sub = "mnt lagi",
                foot = foot(t, platform), progress = next.progress, soon = false, last = next.isLast, stale = stale,
            )
            else -> Hero.Train(
                toName = state.toName, big = WatchModel.clock(t.departAt), bigIsWord = false,
                sub = if (isTomorrow(t.departAt, now)) "Besok" else "${WatchModel.minutes(ms)} lagi",
                foot = platform?.let { "Peron $it" } ?: t.headsign.ifBlank { state.fromName },
                progress = next.progress, soon = false, last = next.isLast, stale = stale,
            )
        }
    }

    private fun foot(t: WatchTrain, platform: String?): String =
        "Berangkat ${WatchModel.clock(t.departAt)}" + (platform?.let { " \u00B7 P$it" } ?: "")

    /** "6:59" (minutes:seconds), for waits under an hour. */
    fun countdown(ms: Long): String {
        val s = (ms.coerceAtLeast(0L) / 1000L).toInt()
        return "%d:%02d".format(s / 60, s % 60)
    }

    fun isTomorrow(at: Long, now: Long): Boolean = dayIndex(at) > dayIndex(now)

    private fun dayIndex(millis: Long): Int {
        val c = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = millis }
        return c.get(Calendar.YEAR) * 400 + c.get(Calendar.DAY_OF_YEAR)
    }

    // ------------------------------------------------------------------ next trains

    data class Row(val clock: String, val platform: String?, val left: String, val last: Boolean, val key: Long)

    fun rows(state: WatchState?, now: Long, max: Int = 4): List<Row> {
        val next = WatchModel.next(state, now) ?: return emptyList()
        val lastAt = state?.lastTrainAt
        return next.following.take(max).map { t ->
            Row(
                clock = WatchModel.clock(t.departAt),
                platform = t.platform?.takeIf { it.isNotBlank() }?.let { "P$it" },
                left = WatchModel.minutes(t.departAt - now),
                last = lastAt != null && t.departAt >= lastAt,
                key = t.departAt,
            )
        }
    }

    // ------------------------------------------------------------------ route

    data class Route(val from: String, val to: String, val car: String?, val fare: String?, val updated: String, val stale: Boolean)

    fun route(state: WatchState?, now: Long): Route? {
        state ?: return null
        val car = state.car?.let { c -> "Gerbong $c" + (state.exitHint?.takeIf { it.isNotBlank() }?.let { " \u00B7 $it" } ?: "") }
        return Route(
            from = state.fromName,
            to = state.toName,
            car = car,
            fare = state.fareRupiah?.let { WatchModel.rupiah(it) },
            updated = "Data ${WatchModel.clock(state.updatedAt)}",
            stale = WatchModel.isStale(state, now),
        )
    }

    // ------------------------------------------------------------------ KMT

    enum class Level { Never, Zero, Low, Ok }

    data class Kmt(val level: Level, val balance: String?, val trips: String?, val scanned: String?)

    fun kmt(state: WatchState?, now: Long): Kmt? {
        state ?: return null
        val bal = state.cardBalance ?: return Kmt(Level.Never, null, null, null)
        val fare = state.fareRupiah
        val level = when {
            bal <= 0 -> Level.Zero
            fare != null && fare > 0 && bal < fare * 2 -> Level.Low
            else -> Level.Ok
        }
        val trips = WatchModel.tripsLeft(state)?.let { n ->
            when {
                bal <= 0 -> "Saldo habis \u00B7 isi dulu"
                n <= 0 -> "Kurang buat 1x jalan"
                else -> "${n}x jalan lagi"
            }
        } ?: if (bal <= 0) "Saldo habis \u00B7 isi dulu" else null
        return Kmt(level, WatchModel.rupiah(bal.coerceAtLeast(0)), trips, scanned(state.cardAt, now))
    }

    /** "Scan 11.50 di HP" today, "Scan kemarin di HP", "Scan 3 hari lalu". */
    fun scanned(at: Long?, now: Long): String? {
        at ?: return null
        val days = dayIndexDiff(now, at)
        return when {
            days <= 0 -> "Scan ${WatchModel.clock(at)} di HP"
            days == 1 -> "Scan kemarin di HP"
            else -> "Scan $days hari lalu"
        }
    }

    private fun dayIndexDiff(a: Long, b: Long): Int {
        val ca = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = a }
        val cb = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = b }
        var d = 0
        // Count whole calendar days from b up to a (small numbers only, so a loop is fine).
        while (d < 400 && (cb.get(Calendar.YEAR) != ca.get(Calendar.YEAR) || cb.get(Calendar.DAY_OF_YEAR) != ca.get(Calendar.DAY_OF_YEAR))) {
            if (cb.timeInMillis > ca.timeInMillis) return 0
            cb.add(Calendar.DAY_OF_YEAR, 1)
            d++
        }
        return d
    }

    // ------------------------------------------------------------------ Mode Naik

    data class Naik(
        val active: Boolean,
        val toName: String,
        /** "Berikut Manggarai · 12.38", or null when off / arrived. */
        val nextStop: String?,
        /** "2 stasiun lagi", "Turun berikutnya", "Udah sampai". */
        val left: String?,
        /** "Getar 12.38". */
        val buzzAt: String?,
    )

    fun naik(naik: WatchNaik?, now: Long): Naik {
        if (naik == null || !naik.active || (naik.arriveAt > 0 && naik.arriveAt < now - 5 * MIN)) {
            return Naik(false, "", null, null, null)
        }
        val ahead: List<WatchStop> = naik.stops.filter { it.at > now }
        val next = ahead.firstOrNull()
        val left = when {
            naik.stops.isEmpty() -> if (naik.arriveAt > now) "Tiba ${WatchModel.clock(naik.arriveAt)}" else "Udah sampai"
            ahead.isEmpty() -> "Udah sampai"
            ahead.size == 1 -> "Turun berikutnya"
            else -> "${ahead.size} stasiun lagi"
        }
        return Naik(
            active = true,
            toName = naik.toName.ifBlank { naik.stops.lastOrNull()?.name.orEmpty() },
            nextStop = next?.let { "Berikut ${it.name} \u00B7 ${WatchModel.clock(it.at)}" },
            left = left,
            buzzAt = naik.alertAt.takeIf { it > now }?.let { "Getar ${WatchModel.clock(it)}" },
        )
    }

    /** Mode Naik for the next catchable train, started on the watch itself. null when no train is left. */
    fun startNaik(state: WatchState?, now: Long): WatchNaik? {
        state ?: return null
        val next = WatchModel.next(state, now) ?: return null
        val t = next.train
        val sameTrain = state.trains.firstOrNull()?.departAt == t.departAt
        val stops = if (sameTrain) state.stops.filter { it.at >= t.departAt - 60_000L } else emptyList()
        val alert = if (stops.size >= 2) stops[stops.size - 2].at else t.arriveAt - 3 * 60_000L
        return WatchNaik(true, state.toName, stops, alert, t.arriveAt, now)
    }

    /** Label time for the start button: the next catchable train's departure. */
    fun startLabel(state: WatchState?, now: Long): String? =
        WatchModel.next(state, now)?.let { WatchModel.clock(it.train.departAt) }
}
