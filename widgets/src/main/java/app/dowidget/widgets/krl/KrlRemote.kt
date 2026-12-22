package app.dowidget.widgets.krl

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import app.dowidget.widgets.R

/**
 * Small RemoteViews pieces embedded in Glance through AndroidRemoteViews:
 * a live countdown Chronometer and auto-sized text (Glance text cannot auto-size, so these keep big
 * numbers and names inside their boxes at any font scale).
 */
internal object KrlRemote {
    const val White: Int = 0xFFFFFFFF.toInt()

    fun text(context: Context, text: String, alignEnd: Boolean = false, color: Int = White): RemoteViews {
        val rv = RemoteViews(context.packageName, if (alignEnd) R.layout.krl_auto_end else R.layout.krl_auto_start)
        rv.setTextViewText(R.id.krl_auto, text)
        rv.setTextColor(R.id.krl_auto, color)
        return rv
    }

    /** Counts down to [targetMillis] (wall clock), ticking every second while visible. */
    fun countdown(context: Context, targetMillis: Long, alignEnd: Boolean = false): RemoteViews {
        val rv = RemoteViews(context.packageName, if (alignEnd) R.layout.krl_chrono_end else R.layout.krl_chrono_start)
        val base = SystemClock.elapsedRealtime() + (targetMillis - System.currentTimeMillis())
        rv.setChronometer(R.id.krl_chrono, base, "%s", true)
        rv.setChronometerCountDown(R.id.krl_chrono, true)
        return rv
    }

    /** The hero slot: live countdown when the train is near, otherwise plain text ("04.12", "Habis"). */
    fun hero(context: Context, ui: KrlUi, alignEnd: Boolean = false): RemoteViews {
        val next = ui.next
        return if (ui.mode == KrlMode.Countdown && next != null) countdown(context, next.departAtMillis, alignEnd)
        else text(context, ui.heroText, alignEnd)
    }
}
