package app.dowidget.wear.data

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.dowidget.wear.core.WatchModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * The watch fetches the schedule itself when the phone's data runs stale (watch on Wi-Fi/LTE, or through the
 * phone's Bluetooth proxy): every 30 min with a network, plus on demand. Card balance and profile only come
 * from the phone and are kept as they are.
 */
object WatchRefresh {
    private const val TAG = "DoWidgetWear"
    private const val PERIODIC = "dowidget-watch-refresh-30m"
    private const val NOW = "dowidget-watch-refresh-now"
    private const val DUE = "dowidget-watch-refresh-due"
    private const val TICK = "dowidget-watch-tick"
    private const val PREFS = "dowidget_watch_refresh"
    private const val KEY_DUE_AT = "due_requested_at"
    internal const val KEY_FORCE = "force"

    /** Callers may ask on every render; at most one request per this gap. */
    const val MIN_GAP_MS: Long = 10 * 60_000L

    private fun net() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Idempotent; WearApp calls it at start. */
    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<WatchRefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(net())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Fetch now (waits for a network), even if the data looks fresh. */
    fun refreshNow(context: Context) {
        enqueue(context, NOW, ExistingWorkPolicy.REPLACE, force = true)
    }

    /** Throttled: only when the stored data is stale or runs low. Safe to call from tiles/complications. */
    fun refreshIfDue(context: Context): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_DUE_AT, 0L)
        if (last in (now - MIN_GAP_MS + 1)..now) return false
        prefs.edit().putLong(KEY_DUE_AT, now).apply()
        return try {
            enqueue(app, DUE, ExistingWorkPolicy.KEEP, force = false)
            true
        } catch (e: Exception) {
            Log.w(TAG, "refreshIfDue failed", e)
            false
        }
    }

    /**
     * Wakes up shortly after [atMillis] to refresh the tile and complications (for watch faces that ignore
     * complication timelines, so a departed train does not linger until the next 15-min update).
     */
    fun scheduleTick(context: Context, atMillis: Long) {
        val delay = atMillis - System.currentTimeMillis()
        if (delay > 6 * 60 * 60_000L) return
        try {
            val req = OneTimeWorkRequestBuilder<WatchTickWorker>()
                .setInitialDelay(delay.coerceAtLeast(0L) + 5_000L, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(TICK, ExistingWorkPolicy.REPLACE, req)
        } catch (e: Exception) {
            Log.w(TAG, "scheduleTick failed", e)
        }
    }

    private fun enqueue(context: Context, name: String, policy: ExistingWorkPolicy, force: Boolean) {
        val b = OneTimeWorkRequestBuilder<WatchRefreshWorker>()
            .setConstraints(net())
            .setInputData(workDataOf(KEY_FORCE to force))
        // Expedited work needs a foreground notification before Android 12.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(name, policy, b.build())
    }

    /** True when the stored state needs a fetch: none, stale, or fewer than 3 trains left in it. */
    fun needsFetch(context: Context, now: Long): Boolean {
        val st = WatchStore.get(context).state.value ?: return true
        if (WatchModel.isStale(st, now)) return true
        val left = st.trains.count { it.departAt - now > WatchModel.CATCH_MARGIN_MS }
        val lastAt = st.lastTrainAt
        val pastLast = lastAt != null && st.trains.any { it.departAt >= lastAt }
        return left < 3 && !pastLast
    }
}

class WatchRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val now = System.currentTimeMillis()
        val force = inputData.getBoolean(WatchRefresh.KEY_FORCE, false)
        if (!force && !WatchRefresh.needsFetch(ctx, now)) return Result.success()
        return try {
            val store = WatchStore.get(ctx)
            val base = store.current()
            val fresh = WatchFetch.fetch(ctx, base, now)
                ?: return if (runAttemptCount < 2) Result.retry() else Result.failure()
            store.update { cur -> WatchFetch.mergeFetched(fresh, cur) }
            WatchUpdates.requestAll(ctx)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DoWidgetWear", "watch refresh failed", e)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

/** See [WatchRefresh.scheduleTick]. */
class WatchTickWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WatchUpdates.requestAll(applicationContext)
        return Result.success()
    }
}
