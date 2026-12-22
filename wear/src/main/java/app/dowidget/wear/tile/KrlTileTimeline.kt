package app.dowidget.wear.tile

import android.content.Context
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.TimelineBuilders
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.core.WatchModel

/**
 * Builds the tile's timeline so it moves on by itself, without the app or the phone: a new entry every minute
 * of the countdown (for the next [HORIZON_MS]), at "Sekarang" (2 min before), when a train leaves (next one takes
 * over), at the 60-minute switch, and when the phone data turns stale. Each entry is a static layout from
 * [KrlTileLayout.root] evaluated just inside its interval, so the minute number is always right.
 * No dynamic expressions: works on every Wear OS tile renderer (Galaxy Watch 4 on Wear OS 3 included).
 */
object KrlTileTimeline {
    private const val MIN = 60_000L
    /** Per-minute entries this far ahead; later trains get only their switch points. */
    const val HORIZON_MS = 40 * MIN
    /** Hard cap on entries, keeps the tile payload small. */
    const val MAX_ENTRIES = 48
    /** Ask for a fresh tile this often (re-reads WatchStore; data changes also push an update via W2). */
    const val FRESHNESS_MS = 15 * MIN
    /** Entry layouts are evaluated this far inside their interval (minute numbers truncate). */
    private const val NUDGE_MS = 1_000L

    fun build(context: Context, deviceParams: DeviceParameters, state: WatchState?, now: Long): TimelineBuilders.Timeline {
        val points = listOf(now) + boundaries(state, now)
        val timeline = TimelineBuilders.Timeline.Builder()
        for (i in points.indices) {
            val from = points[i]
            val to = points.getOrNull(i + 1)
            val at = if (i == 0) now else from + NUDGE_MS
            val validity = TimelineBuilders.TimeInterval.Builder()
            if (i > 0) validity.setStartMillis(from)
            if (to != null) validity.setEndMillis(to)
            timeline.addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setValidity(validity.build())
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(KrlTileLayout.root(context, deviceParams, state, at))
                            .build()
                    )
                    .build()
            )
        }
        return timeline.build()
    }

    /** Sorted switch times strictly after [now] (at most MAX_ENTRIES - 1). Public for tests. */
    fun boundaries(state: WatchState?, now: Long): List<Long> {
        state ?: return emptyList()
        val out = sortedSetOf<Long>()
        val horizon = now + HORIZON_MS
        val trains = state.trains.sortedBy { it.departAt }
        var prevLeave = Long.MIN_VALUE
        for (t in trains) {
            val leave = t.departAt - WatchModel.CATCH_MARGIN_MS
            out += leave
            out += t.departAt - 2 * MIN
            out += t.departAt - 60 * MIN
            // Every minute of this train's countdown while it is the next one, inside the horizon.
            var k = 2L
            while (k < 60L) {
                val b = t.departAt - k * MIN
                if (b <= now || b <= prevLeave) break
                if (b < horizon) out += b
                k++
            }
            prevLeave = leave
        }
        val staleAt = state.updatedAt + WatchModel.STALE_MS
        out += staleAt
        return out.filter { it > now }.take(MAX_ENTRIES - 1)
    }
}
