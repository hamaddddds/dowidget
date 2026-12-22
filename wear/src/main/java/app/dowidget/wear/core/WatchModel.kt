package app.dowidget.wear.core

import app.dowidget.data.watch.WatchState
import app.dowidget.data.watch.WatchTrain
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Shared watch logic (lead-owned contract): which train is next, and how times/money read.
 * Tile, complication and app all use this, so the three never disagree.
 */
object WatchModel {
    val Jakarta: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")
    private val Id = Locale.forLanguageTag("id-ID")

    /** A train counts as catchable until 20 s before it leaves. */
    const val CATCH_MARGIN_MS = 20_000L
    /** Phone data older than this is "stale" (the watch then fetches itself, and the UI shows a quiet mark). */
    const val STALE_MS = 45 * 60_000L

    data class Next(
        val train: WatchTrain,
        val msLeft: Long,
        val following: List<WatchTrain>,
        /** 0..1: how much of the wait since the previous train has passed (for rings and bars). */
        val progress: Float,
        val isLast: Boolean,
    )

    fun next(state: WatchState?, now: Long): Next? {
        state ?: return null
        val upcoming = state.trains.filter { it.departAt - now > CATCH_MARGIN_MS }.sortedBy { it.departAt }
        val t = upcoming.firstOrNull() ?: return null
        val prev = state.trains.filter { it.departAt <= now }.maxOfOrNull { it.departAt }
        val span = (t.departAt - (prev ?: (t.departAt - 15 * 60_000L))).coerceAtLeast(60_000L)
        val p = (1f - (t.departAt - now).toFloat() / span).coerceIn(0f, 1f)
        val lastAt = state.lastTrainAt
        val last = lastAt != null && t.departAt >= lastAt
        return Next(t, t.departAt - now, upcoming.drop(1), p, last)
    }

    fun isStale(state: WatchState?, now: Long): Boolean = state == null || now - state.updatedAt > STALE_MS

    /** True when no train is left today in the data (and the data is fresh enough to say so). */
    fun doneForToday(state: WatchState?, now: Long): Boolean =
        state != null && !isStale(state, now) && next(state, now) == null

    /** "12.27" in Jakarta time (Indonesian style, dot). */
    fun clock(millis: Long): String {
        val c = Calendar.getInstance(Jakarta).apply { timeInMillis = millis }
        return "%02d.%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    /** "7 mnt", "1j 5m", "<1 mnt". */
    fun minutes(ms: Long): String {
        val m = (ms / 60_000L).toInt()
        return when {
            ms < 60_000L -> "<1 mnt"
            m < 60 -> "$m mnt"
            else -> "${m / 60}j ${m % 60}m"
        }
    }

    /** Short form for tight places: "7m", "1j". */
    fun minutesShort(ms: Long): String {
        val m = (ms / 60_000L).toInt()
        return if (m < 60) "${m.coerceAtLeast(0)}m" else "${m / 60}j"
    }

    /** "Rp27.500". */
    fun rupiah(amount: Int): String = "Rp" + NumberFormat.getIntegerInstance(Id).format(amount)

    /** How many trips the balance still covers at the route fare, or null if unknown. */
    fun tripsLeft(state: WatchState?): Int? {
        val bal = state?.cardBalance ?: return null
        val fare = state.fareRupiah ?: return null
        return if (fare > 0) bal / fare else null
    }
}
