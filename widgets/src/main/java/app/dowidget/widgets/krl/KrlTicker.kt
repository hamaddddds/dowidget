package app.dowidget.widgets.krl

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.dowidget.data.DoSync
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.stack.TumpukWidget
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * Keeps the KRL widget (and the KRL card in Tumpuk) from ever showing a train that has left.
 *
 * Round 1 armed one inexact alarm from inside the Glance composition only. If that render did not happen
 * (Glance session work deferred, process killed, an exception), nothing armed the next alarm and the widget
 * froze: ham saw the 12.21 train at 12:32 with the countdown at -11:15. Now there are five independent paths,
 * any one of which keeps the widget moving:
 *
 * 1. Alarm chain: a non-wakeup RTC [AlarmManager.setWindow] alarm at [nextWake] (the moment a train leaves,
 *    every minute while a train is within 100 minutes, each stop of the line diagram, every top of the hour,
 *    and at most 15 minutes apart). The receiver re-arms FIRST (a 5-minute fallback before any work, then the
 *    real next wake), so a failed render can no longer break the chain. Non-wakeup costs no battery with the
 *    screen off: a due alarm fires as soon as the phone wakes, which is when the widget becomes visible.
 *    No exact-alarm permission: Android 12+ may stretch short windows (up to 10 minutes), so paths 2-5 exist.
 * 2. Safety net: a 15-minute periodic WorkManager job ([KrlFreshWorker]) re-arms the alarm, re-renders KRL and
 *    Tumpuk, and asks DoSync for data when departures run low. It survives reboot and process death.
 * 3. Screen watcher: while the process lives, a context-registered receiver ([KrlScreenWatcher]) re-renders on
 *    screen on / unlock and on the minute tick when a wake is due (SCREEN_ON, USER_PRESENT and TIME_TICK cannot be
 *    declared in the manifest). On Android 14+ these are held while the app is cached, so it is a bonus only.
 * 4. System receiver ([KrlSystemReceiver], manifest): boot, app update, clock and time zone changes.
 * 5. Data: every stored snapshot re-renders everything through WidgetUpdater (DoData.onSnapshotUpdated).
 *
 * Everything stops by itself when no KRL or Tumpuk widget is placed.
 */
internal object KrlTicker {
    /** Written into each widget's Glance state so a running session recomposes with a fresh "now". */
    val Tick = longPreferencesKey("dowidget_tick")

    private const val ACTION = "app.dowidget.widgets.action.KRL_TICK"
    private const val REQUEST = 4101

    /** Never sleep longer than this between renders. */
    internal const val MAX_SLEEP_MS = 15 * 60_000L
    /** Rows read "14m": re-render every minute while the next train is this close. */
    internal const val MINUTE_TICKS_WITHIN_MS = 100 * 60_000L
    /** krlUi switches from "Later" (a clock time) to a live countdown this long before the train. */
    internal const val LIVE_WINDOW_MS = 3 * 60 * 60_000L
    /** Wake this long after a train leaves, so it is surely gone from the list. */
    internal const val DROP_DELAY_MS = 1_000L
    /** Armed before any work in a tick, so the chain survives a tick that dies halfway. */
    private const val FALLBACK_MS = 5 * 60_000L
    /** Upper bound for one tick (a foreground broadcast may only run for 10 s). */
    private const val TICK_TIMEOUT_MS = 9_000L
    /** Screen on / unlock re-render only if the last render is at least this old. */
    internal const val SCREEN_ON_MIN_AGE_MS = 30_000L

    /** When the armed alarm should fire (process memory only; 0 = nothing armed by this process). */
    @Volatile internal var plannedWakeAt: Long = 0L
        private set

    /** When KRL and Tumpuk were last re-rendered by this process. */
    @Volatile internal var lastBumpAt: Long = 0L
        private set

    private val watcherRegistered = AtomicBoolean(false)
    private val safetyNetEnqueued = AtomicBoolean(false)
    private val tickLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Arms the next re-render for [snap] at [now] and makes sure the safety net and screen watcher are running.
     * Called by the KRL and Tumpuk widgets on every render (cheap: one alarm call; the rest runs once per process).
     */
    fun schedule(context: Context, snap: WidgetSnapshot, now: Long) {
        val app = context.applicationContext
        arm(app, nextWake(snap, now), now)
        ensureBackground(app)
    }

    fun nextWake(snap: WidgetSnapshot, now: Long): Long =
        nextWakeAt(snap.departures.map { it.departAtMillis }, snap.tripStops.map { it.atMillis }, now)

    /**
     * Pure: the earliest moment the KRL layouts change. Always at least 1 s after [now], never more than
     * [MAX_SLEEP_MS] away. [departs] and [stops] are epoch millis in any order (past ones are ignored).
     */
    internal fun nextWakeAt(departs: List<Long>, stops: List<Long>, now: Long): Long {
        val candidates = ArrayList<Long>(8)
        candidates.add(now + MAX_SLEEP_MS)
        val next = departs.asSequence().filter { it > now }.minOrNull()
        if (next != null) {
            // The train drops off the list the moment it departs.
            candidates.add(next + DROP_DELAY_MS)
            val ms = next - now
            if (ms <= MINUTE_TICKS_WITHIN_MS) {
                // Minutes in rows ("13m") and the bar change on whole minutes (timetables are whole minutes).
                candidates.add(nextMinute(now))
            } else {
                candidates.add(next - MINUTE_TICKS_WITHIN_MS)
                if (ms > LIVE_WINDOW_MS) candidates.add(next - LIVE_WINDOW_MS + DROP_DELAY_MS)
            }
        }
        // The train badge moves to the next stop of the line diagram.
        stops.asSequence().filter { it > now }.minOrNull()?.let { candidates.add(it + DROP_DELAY_MS) }
        // Greeting ("Pagi" -> "Siang") and the service day change on whole hours (Jakarta is UTC+7, whole hours).
        candidates.add(nextHour(now) + DROP_DELAY_MS)
        val best = candidates.asSequence().filter { it > now }.minOrNull() ?: (now + 60_000L)
        return best.coerceAtLeast(now + 1_000L)
    }

    private fun nextMinute(now: Long): Long = now - Math.floorMod(now, 60_000L) + 60_000L + 500L

    private fun nextHour(now: Long): Long = now - Math.floorMod(now, 3_600_000L) + 3_600_000L

    /** Window the system may deliver in: tight for minute ticks, looser for long sleeps. */
    internal fun windowFor(delayMs: Long): Long = (delayMs / 4L).coerceIn(15_000L, 5 * 60_000L)

    private fun arm(app: Context, at: Long, now: Long) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        try {
            am.setWindow(AlarmManager.RTC, at, windowFor(at - now), pendingIntent(app))
            plannedWakeAt = at
        } catch (e: Exception) {
            // Alarm quota or a locked-down device: the WorkManager safety net still re-renders every 15 minutes.
        }
    }

    /** True when a planned wake has passed without its alarm (alarm deferred, or armed by a dead process). */
    internal fun isDue(now: Long): Boolean {
        val at = plannedWakeAt
        return at == 0L || now >= at - 1_000L
    }

    private fun ensureBackground(app: Context) {
        if (watcherRegistered.compareAndSet(false, true)) {
            if (!KrlScreenWatcher.register(app)) watcherRegistered.set(false)
        }
        if (safetyNetEnqueued.compareAndSet(false, true)) {
            if (!KrlFreshWorker.enqueue(app)) safetyNetEnqueued.set(false)
        }
    }

    /** No KRL or Tumpuk widget left: stop the alarm, the watcher and the safety net. */
    private fun stopAll(app: Context) {
        try {
            app.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(app))
        } catch (e: Exception) {
            // Nothing armed.
        }
        plannedWakeAt = 0L
        if (watcherRegistered.compareAndSet(true, false)) KrlScreenWatcher.unregister(app)
        safetyNetEnqueued.set(false)
        // Last: when called from the worker itself, this cancels the running doWork.
        KrlFreshWorker.cancel(app)
    }

    /** Whether a KRL or Tumpuk widget is placed. Errs on "yes" so a lookup failure never stops the ticker. */
    internal suspend fun hasWidgets(context: Context): Boolean =
        try {
            val manager = GlanceAppWidgetManager(context)
            manager.getGlanceIds(KrlWidget::class.java).isNotEmpty() ||
                manager.getGlanceIds(TumpukWidget::class.java).isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            true
        }

    /** Re-render KRL and Tumpuk now. Each widget instance is isolated: one failure never stops the others. */
    suspend fun bump(context: Context) {
        val app = context.applicationContext
        val manager = GlanceAppWidgetManager(app)
        val now = System.currentTimeMillis()
        lastBumpAt = now
        val widgets: List<GlanceAppWidget> = listOf(KrlWidget(), TumpukWidget())
        for (widget in widgets) {
            val ids = try {
                manager.getGlanceIds(widget.javaClass)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            for (id in ids) {
                try {
                    updateAppWidgetState(app, id) { prefs -> prefs[Tick] = now }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // State write failed: still re-render below, the widget reads the clock itself.
                }
                try {
                    widget.update(app, id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One broken widget must not stop the others.
                }
            }
        }
    }

    /**
     * Re-arms from a fresh snapshot without rendering (WidgetUpdater calls this after a data update,
     * so the chain follows the new departures even if the Glance render is delayed).
     */
    suspend fun rearm(context: Context) {
        val app = context.applicationContext
        if (!hasWidgets(app)) return
        val snap = loadSnapshot(app)
        val now = System.currentTimeMillis()
        arm(app, nextWake(snap, now), now)
        ensureBackground(app)
    }

    /**
     * One tick: keep the chain alive, re-render, and ask for data when the snapshot runs low or is stale.
     * Ticks never overlap; a tick that finds another running is dropped (the running one renders anyway).
     */
    internal suspend fun onTick(context: Context) {
        val app = context.applicationContext
        if (!tickLock.tryLock()) return
        try {
            val start = System.currentTimeMillis()
            // 1. Before anything can fail: a fallback alarm, so the chain survives this tick dying halfway.
            arm(app, start + FALLBACK_MS, start)
            if (!hasWidgets(app)) {
                stopAll(app)
                return
            }
            // 2. The real next wake, from the snapshot as it is now (computed from cached timetables at "now").
            val snap = loadSnapshot(app)
            val now = System.currentTimeMillis()
            arm(app, nextWake(snap, now), now)
            ensureBackground(app)
            // 3. Render.
            bump(app)
            // 4. Fresh data when trains run low, the snapshot is stale or the day rolled over (throttled in DoSync).
            if (krlFreshness(snap, now).needsRefresh && loadSettings(app).autoRefresh) {
                try {
                    DoSync.refreshIfDue(app)
                } catch (e: Exception) {
                    // WorkManager not ready; the next tick tries again.
                }
            }
        } finally {
            tickLock.unlock()
        }
    }

    /** Runs [onTick] for a broadcast receiver, inside goAsync, bounded by [TICK_TIMEOUT_MS]. */
    internal fun tickFromReceiver(receiver: BroadcastReceiver, context: Context) {
        val pending = receiver.goAsync()
        val app = context.applicationContext
        scope.launch {
            try {
                withTimeoutOrNull(TICK_TIMEOUT_MS) { onTick(app) }
            } catch (e: CancellationException) {
                // The scope was cancelled: the fallback alarm is armed.
            } catch (e: Exception) {
                // Never crash the app from a widget tick.
            } finally {
                try {
                    pending.finish()
                } catch (e: Exception) {
                    // Already finished.
                }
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
        KrlTicker.tickFromReceiver(this, context)
    }
}

/**
 * Boot, app update, clock and time zone changes (all allowed in the manifest on Android 8+). Alarms do not survive
 * a reboot or an app update, and a changed clock makes the armed wake wrong, so re-arm and re-render.
 * Exported only because these come from the system; every one of these actions is a protected broadcast.
 */
class KrlSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> KrlTicker.tickFromReceiver(this, context)
            else -> Unit
        }
    }
}

/**
 * Screen on, unlock and the minute tick, registered on the application context while the process lives
 * (these cannot be declared in the manifest). TIME_TICK only renders when a planned wake is due, so a stretched
 * alarm window is covered while the screen is on. On Android 14+ the system holds these while the app is cached,
 * so this is a bonus on top of the alarm and the WorkManager safety net, never the only path.
 */
internal object KrlScreenWatcher {

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val now = System.currentTimeMillis()
            val due = when (intent.action) {
                Intent.ACTION_TIME_TICK -> KrlTicker.isDue(now)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT ->
                    KrlTicker.isDue(now) || now - KrlTicker.lastBumpAt > KrlTicker.SCREEN_ON_MIN_AGE_MS
                Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> true
                else -> false
            }
            if (due) KrlTicker.tickFromReceiver(this, context)
        }
    }

    /** Returns false when registering failed (the caller retries on the next render). */
    fun register(app: Context): Boolean {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // System broadcasts only: they still reach a not-exported receiver.
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun unregister(app: Context) {
        try {
            app.unregisterReceiver(receiver)
        } catch (e: Exception) {
            // Not registered.
        }
    }
}

/**
 * The 15-minute safety net: re-arms the alarm, re-renders KRL and Tumpuk, and asks for data when departures run
 * low. No constraints (rendering needs no network; DoSync's own work waits for the network). Cancels itself when
 * no KRL or Tumpuk widget is placed.
 */
class KrlFreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            KrlTicker.onTick(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Next period tries again.
        }
        return Result.success()
    }

    internal companion object {
        private const val NAME = "dowidget-krl-fresh"

        fun enqueue(context: Context): Boolean =
            try {
                val request = PeriodicWorkRequestBuilder<KrlFreshWorker>(15, TimeUnit.MINUTES).build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
                true
            } catch (e: Exception) {
                false
            }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(NAME)
            } catch (e: Exception) {
                // WorkManager not initialised.
            }
        }
    }
}
