package app.dowidget.wear.complication

import app.dowidget.data.watch.WatchState
import app.dowidget.wear.core.WatchModel
import java.util.Calendar

internal enum class TrainKind { NORMAL, SOON, LATER, TOMORROW, DONE, NO_DATA }

/**
 * What the next-train complication shows at one moment, independent of the complication type and of Android
 * (so renders and the service agree). Strings with a live countdown hold what it reads at that moment.
 */
internal data class TrainFace(
    val kind: TrainKind,
    /** Short-text / ranged title: destination code ("SUD"), "Besok" or "KRL". */
    val title: String,
    /** Short text: "7m" (live countdown when [shortLive]), "Skrg", "14.05", "Habis", "--". */
    val shortText: String,
    val shortLive: Boolean,
    /** Departure instant the live texts count down to. */
    val countdownTo: Long?,
    /** Long-text title: "7m lagi" (live when [longTitleLive]), "Kereta habis", or null. */
    val longTitle: String?,
    val longTitleLive: Boolean,
    /** "SUD 12.27 · P2", "Sekarang · SUD 12.27 · P2", "Kereta habis", "Buka DoWidget di HP". */
    val longText: String,
    val progress: Float,
    val description: String,
)

internal object TrainFaces {
    const val MIN = 60_000L
    const val SOON_MS = 2 * MIN
    const val LATER_MS = 60 * MIN

    fun at(state: WatchState?, now: Long): TrainFace {
        if (state == null) return noData(null)
        val next = WatchModel.next(state, now) ?: return if (isDone(state, now)) done(state) else noData(state)
        val t = next.train
        val code = state.toCode
        val clock = WatchModel.clock(t.departAt)
        val plat = t.platform?.takeIf { it.isNotBlank() }?.let { " · P$it" } ?: ""
        val line = "$code $clock$plat"
        val left = next.msLeft
        return when {
            left < SOON_MS -> TrainFace(
                kind = TrainKind.SOON, title = code, shortText = "Skrg", shortLive = false, countdownTo = null,
                longTitle = if (next.isLast) "Terakhir" else null, longTitleLive = false,
                longText = "Sekarang · $line", progress = next.progress,
                description = "KRL ke ${state.toName} berangkat sekarang, $clock",
            )
            left < LATER_MS -> TrainFace(
                kind = TrainKind.NORMAL, title = code, shortText = WatchModel.minutesShort(left), shortLive = true,
                countdownTo = t.departAt,
                longTitle = WatchModel.minutesShort(left) + " lagi", longTitleLive = true,
                longText = (if (next.isLast) "Terakhir · " else "") + line, progress = next.progress,
                description = "KRL ke ${state.toName} $clock, ${WatchModel.minutes(left)} lagi",
            )
            !sameDay(now, t.departAt) -> TrainFace(
                kind = TrainKind.TOMORROW, title = "Besok", shortText = clock, shortLive = false, countdownTo = null,
                longTitle = "Kereta habis", longTitleLive = false,
                longText = "Besok $clock · $code", progress = 0f,
                description = "Kereta ke ${state.toName} habis, besok $clock",
            )
            else -> TrainFace(
                kind = TrainKind.LATER, title = code, shortText = clock, shortLive = false, countdownTo = t.departAt,
                longTitle = WatchModel.minutes(left) + " lagi", longTitleLive = true,
                longText = (if (next.isLast) "Terakhir · " else "") + line, progress = next.progress,
                description = "KRL ke ${state.toName} $clock, ${WatchModel.minutes(left)} lagi",
            )
        }
    }

    /** No catchable train in the data, and the data reaches today's last train (or is fresh and says so). */
    private fun isDone(state: WatchState, now: Long): Boolean {
        val last = state.lastTrainAt
        return if (last != null) last - WatchModel.CATCH_MARGIN_MS <= now else WatchModel.doneForToday(state, now)
    }

    private fun done(state: WatchState) = TrainFace(
        kind = TrainKind.DONE, title = state.toCode, shortText = "Habis", shortLive = false, countdownTo = null,
        longTitle = null, longTitleLive = false, longText = "Kereta habis", progress = 0f,
        description = "Kereta ke ${state.toName} habis untuk hari ini",
    )

    private fun noData(state: WatchState?) = TrainFace(
        kind = TrainKind.NO_DATA, title = state?.toCode ?: "KRL", shortText = "--", shortLive = false,
        countdownTo = null, longTitle = null, longTitleLive = false, longText = "Buka DoWidget di HP",
        progress = 0f, description = "Belum ada jadwal, buka DoWidget di HP",
    )

    private fun sameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = a }
        val cb = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    /**
     * Moments after [now] where the face changes: each train's 60-min and 2-min marks and its departure, plus
     * progress steps (every 5 min, every 2 min in the last 10) for the ranged arc. Sorted, at most [max].
     * Returns the points and whether more were cut off.
     */
    fun changePoints(state: WatchState, now: Long, withProgress: Boolean, max: Int = 72): Pair<List<Long>, Boolean> {
        val pts = sortedSetOf<Long>()
        val departs = state.trains.map { it.departAt }.filter { it - now > WatchModel.CATCH_MARGIN_MS }.sorted()
        var prevLeave = now
        for (d in departs) {
            val leave = d - WatchModel.CATCH_MARGIN_MS
            pts += leave
            pts += d - SOON_MS
            pts += d - LATER_MS
            if (withProgress) {
                var k = 1
                while (true) {
                    val back = if (k <= 5) k * 2 * MIN else 10 * MIN + (k - 5) * 5 * MIN
                    val p = d - back
                    if (p <= prevLeave || back >= LATER_MS) break
                    pts += p
                    k++
                }
            }
            prevLeave = leave
        }
        state.lastTrainAt?.let { pts += it - WatchModel.CATCH_MARGIN_MS }
        val future = pts.filter { it > now }
        return future.take(max) to (future.size > max)
    }

    /** Only the moments where the kind or text changes (for the wake-up tick on faces without timelines). */
    fun nextKindChange(state: WatchState?, now: Long): Long? {
        state ?: return null
        return changePoints(state, now, withProgress = false, max = 1).first.firstOrNull()
    }
}

/** KMT complication at one moment. */
internal data class KmtFace(
    val title: String,
    val shortText: String,
    val longTitle: String?,
    val longText: String,
    val zero: Boolean,
    val description: String,
)

internal object KmtFaces {
    private val months = arrayOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    fun at(state: WatchState?, now: Long): KmtFace {
        val never = KmtFace("KMT", "--", null, "Scan KMT di HP", false, "Saldo KMT belum ada, scan kartu di HP")
        if (state == null) return never
        val bal = state.cardBalance ?: return never
        val scan = state.cardAt?.let { scanLabel(it, now) }
        if (bal <= 0) {
            return KmtFace("KMT", "Rp0", scan, "KMT Rp0 · isi dulu", true, "Saldo KMT nol, isi dulu sebelum naik")
        }
        val trips = WatchModel.tripsLeft(state)
        val long = "KMT " + WatchModel.rupiah(bal) + (trips?.let { " · ${it}x" } ?: "")
        val desc = "Saldo KMT " + WatchModel.rupiah(bal) + (trips?.let { ", cukup $it kali naik" } ?: "")
        return KmtFace("KMT", compact(bal), scan, long, false, desc)
    }

    /** Fits a short-text slot (about 7 characters): "Rp9.500", "27,5rb", "100rb". */
    fun compact(bal: Int): String {
        if (bal < 10_000) return WatchModel.rupiah(bal)
        val k = bal / 1000
        val h = (bal % 1000) / 100
        return if (h == 0) "${k}rb" else "$k,${h}rb"
    }

    /** "Scan 11.50" today, else "Scan 21 Des". */
    fun scanLabel(at: Long, now: Long): String {
        val ca = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = at }
        val cn = Calendar.getInstance(WatchModel.Jakarta).apply { timeInMillis = now }
        val same = ca.get(Calendar.YEAR) == cn.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cn.get(Calendar.DAY_OF_YEAR)
        return if (same) "Scan " + WatchModel.clock(at) else "Scan ${ca.get(Calendar.DAY_OF_MONTH)} ${months[ca.get(Calendar.MONTH)]}"
    }
}
