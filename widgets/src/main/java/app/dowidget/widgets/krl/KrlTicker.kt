package app.dowidget.widgets.krl

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import app.dowidget.data.DoSync
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.stack.TumpukWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Keeps the KRL widget (and the KRL card in Tumpuk) from ever showing a train that has left.
 *
 * - The big countdown is a Chronometer, so seconds tick on the home screen by themselves.
 * - Everything else (next train, rows "14m", bar, line diagram) re-renders on a non-wakeup RTC alarm:
 *   the moment the next train drops off, every minute while it is within an hour, at each stop of
 *   the train in the line diagram, and at least every 15 minutes. Non-wakeup means no battery cost
 *   with the screen off: a missed alarm fires as soon as the phone wakes, which is exactly when the
 *   widget becomes visible again.
 * - The chain stops by itself when no KRL or Tumpuk widget is placed (nothing renders, nothing reschedules).
 */
internal object KrlTicker {
    /** Written into each widget's Glance state so a running session recomposes with a fresh "now". */
    val Tick = longPreferencesKey("dowidget_tick")

    private const val ACTION = "app.dowidget.widgets.action.KRL_TICK"
    private const val REQUEST = 4101

    fun schedule(context: Context, snap: WidgetSnapshot, now: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            am.set(AlarmManager.RTC, nextWake(snap, now), pendingIntent(context))
        } catch (e: Exception) {
            // Alarm quota or a locked-down device: the widget still updates on the next data refresh.
        }
    }

    fun nextWake(snap: WidgetSnapshot, now: Long): Long {
        val candidates = ArrayList<Long>(5)
        candidates.add(now + 15 * 60_000L)
        val next = snap.departures.asSequence().map { it.departAtMillis }.filter { it > now + 20_000L }.minOrNull()
        if (next != null) {
            // krlUi drops a train 20 s before it leaves; wake 1 s after that.
            candidates.add(next - 19_000L)
            val ms = next - now
            if (ms <= 60 * 60_000L) {
                val r = ms % 60_000L
                candidates.add(now + (if (r == 0L) 60_000L else r) + 500L)
            } else {
                candidates.add(next - 60 * 60_000L)
            }
        }
        snap.tripStops.asSequence().map { it.atMillis }.filter { it > now }.minOrNull()?.let { candidates.add(it + 1_000L) }
        return candidates.filter { it > now + 5_000L }.minOrNull() ?: (now + 60_000L)
    }

    /** Re-render KRL and Tumpuk now. */
    suspend fun bump(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        val now = System.currentTimeMillis()
        val widgets: List<GlanceAppWidget> = listOf(KrlWidget(), TumpukWidget())
        for (widget in widgets) {
            try {
                for (id in manager.getGlanceIds(widget.javaClass)) {
                    updateAppWidgetState(context, id) { prefs -> prefs[Tick] = now }
                    widget.update(context, id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One broken widget must not stop the others.
            }
        }
    }

    internal suspend fun onTick(context: Context) {
        bump(context)
        // Running out of departures (late evening, or a stale snapshot): ask for fresh data.
        val snap = loadSnapshot(context)
        val now = System.currentTimeMillis()
        val left = snap.departures.count { it.departAtMillis > now + 20_000L }
        if (left < 2 && now - snap.updatedAtMillis > 10 * 60_000L) {
            try {
                DoSync.refreshNow(context)
            } catch (e: Exception) {
                // Data layer not ready; the next tick tries again.
            }
        }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST,
            Intent(context, KrlTickReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

/** Alarm target for [KrlTicker]. Not exported. */
class KrlTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                KrlTicker.onTick(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never crash the app from a widget tick.
            } finally {
                pending.finish()
            }
        }
    }
}
