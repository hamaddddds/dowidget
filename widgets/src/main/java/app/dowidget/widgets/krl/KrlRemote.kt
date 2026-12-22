package app.dowidget.widgets.krl

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import app.dowidget.widgets.R

internal enum class KrlAlign { Start, Center, End }

/**
 * Small RemoteViews pieces embedded in Glance through AndroidRemoteViews:
 * a live countdown Chronometer and auto-sized text (Glance text cannot auto-size, so these keep big
 * numbers and names inside their boxes at any font scale). The box the caller gives decides the size.
 */
internal object KrlRemote {
    const val White: Int = 0xFFFFFFFF.toInt()
    const val White2: Int = 0xC7FFFFFF.toInt()

    /** A countdown is shown only this far ahead; further out the hero is the departure clock. */
    const val CHRONO_MAX_MS: Long = 60 * 60_000L

    /** Below this the train is dropped by krlUi (and KrlTicker re-renders), so never count into it. */
    const val CHRONO_MIN_MS: Long = 20_000L

    fun text(context: Context, text: String, align: KrlAlign = KrlAlign.Start, color: Int = White): RemoteViews {
        val layout = when (align) {
            KrlAlign.Start -> R.layout.krl_auto_start
            KrlAlign.Center -> R.layout.krl_auto_center
            KrlAlign.End -> R.layout.krl_auto_end
        }
        val rv = RemoteViews(context.packageName, layout)
        rv.setTextViewText(R.id.krl_auto, text)
        rv.setTextColor(R.id.krl_auto, color)
        return rv
    }

    /**
     * Counts down to [targetMillis] (wall clock), ticking every second while visible. [now] is the wall clock the
     * widget was composed at (RenderClock.NOW in renders), so the base matches the rest of the layout.
     */
    fun countdown(context: Context, targetMillis: Long, now: Long, align: KrlAlign = KrlAlign.Start): RemoteViews {
        val layout = when (align) {
            KrlAlign.Start -> R.layout.krl_chrono_start
            KrlAlign.Center -> R.layout.krl_chrono_center
            KrlAlign.End -> R.layout.krl_chrono_end
        }
        val rv = RemoteViews(context.packageName, layout)
        val base = SystemClock.elapsedRealtime() + (targetMillis - now)
        rv.setChronometer(R.id.krl_chrono, base, "%s", true)
        rv.setChronometerCountDown(R.id.krl_chrono, true)
        return rv
    }

    /** True when the hero should be a live countdown: the model's next train, 20 s to 60 min away. */
    fun isLive(ui: KrlUi): Boolean =
        ui.mode == KrlMode.Countdown && ui.next != null && ui.msLeft > CHRONO_MIN_MS && ui.msLeft <= CHRONO_MAX_MS

    /** Static hero text when not live: departure clock, "Habis" or a dash. Never a negative time. */
    fun staticHero(ui: KrlUi): String = when {
        ui.next != null -> ui.time
        ui.mode == KrlMode.Done -> "Habis"
        else -> "\u2013"
    }

    /**
     * The hero slot: live countdown when the next train is near, otherwise the departure clock ("13.27").
     * The countdown only runs inside a window KrlTicker re-renders every minute, so it never reaches zero on screen.
     */
    fun hero(context: Context, ui: KrlUi, now: Long, align: KrlAlign = KrlAlign.Start): RemoteViews {
        val next = ui.next
        return if (isLive(ui) && next != null) countdown(context, next.departAtMillis, now, align)
        else text(context, staticHero(ui), align)
    }
}
