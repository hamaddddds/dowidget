package app.dowidget.data

import android.content.Context
import android.os.Build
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
import app.dowidget.data.internal.Jakarta
import app.dowidget.data.repo.SnapshotSourceImpl
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Background sync. Call [schedule] at app start (idempotent) and [refreshNow] for pull-to-refresh or a route change.
 * Widgets call [refreshIfDue] when their snapshot runs low (throttled, never cancels a running refresh).
 * - every 30 min with network: refresh the snapshot (weather, departures, extras)
 * - daily near 03:00: the big sync (stations, timetables incl. intermediate stops, fares)
 *
 * A refresh downloads the WHOLE grouped timetable of the origin and the train end station (plus intermediate
 * stops) for today's and tomorrow's day type, once per Jakarta day (TrainRepositoryImpl.prefetch). The snapshot
 * the widgets read ([SnapshotSource.current]) recomputes departures from those cached timetables at "now", so the
 * KRL ticker always has the next trains to move to, all day, even offline. The stored snapshot (4 departures)
 * is only the fallback when no timetable is cached for the route.
 */
object DoSync {
    private const val PERIODIC = "dowidget-sync-30m"
    private const val DAILY = "dowidget-sync-daily"
    private const val NOW = "dowidget-sync-now"
    private const val STALE = "dowidget-sync-stale"
    private const val PREFS = "dowidget_sync"
    private const val KEY_STALE_AT = "stale_requested_at"
    internal const val KEY_FORCE = "force"

    /** Widgets ask at most this often (a failing API must not be hit every minute by the KRL ticker). */
    const val STALE_MIN_GAP_MS: Long = 10 * 60_000L

    private fun networkConstraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val periodic = PeriodicWorkRequestBuilder<DoSyncWorker>(30, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .build()
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)

        val daily = PeriodicWorkRequestBuilder<DoSyncWorker>(24, TimeUnit.HOURS)
            .setConstraints(networkConstraints())
            .setInitialDelay(millisUntilNext3am(System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_FORCE to true))
            .build()
        wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, daily)
    }

    fun refreshNow(context: Context) {
        val builder = OneTimeWorkRequestBuilder<DoSyncWorker>()
            .setConstraints(networkConstraints())
            .setInputData(workDataOf(KEY_FORCE to true))
        // Expedited work needs a foreground notification before Android 12, so only ask for it from 12 on.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, builder.build())
    }

    /**
     * For widgets (KRL ticker, safety net): ask for fresh data because the snapshot is stale, the day rolled over
     * or departures run low. Unlike [refreshNow] it never cancels a refresh already queued or running (KEEP), and
     * it is throttled to once per [minGapMillis] across processes, so calling it on every tick is safe.
     * The work waits for a network; once it stores a snapshot every widget re-renders (DoData.onSnapshotUpdated).
     * Returns true when a request was queued.
     */
    fun refreshIfDue(context: Context, minGapMillis: Long = STALE_MIN_GAP_MS): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_STALE_AT, 0L)
        // A clock moved backwards (last in the future) counts as due.
        if (last in (now - minGapMillis + 1)..now) return false
        prefs.edit().putLong(KEY_STALE_AT, now).apply()
        val builder = OneTimeWorkRequestBuilder<DoSyncWorker>()
            .setConstraints(networkConstraints())
            .setInputData(workDataOf(KEY_FORCE to false))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(app).enqueueUniqueWork(STALE, ExistingWorkPolicy.KEEP, builder.build())
        return true
    }

    fun cancel(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(PERIODIC)
        wm.cancelUniqueWork(DAILY)
    }

    internal fun millisUntilNext3am(now: Long): Long {
        val z = Jakarta.zoned(now)
        var next = z.toLocalDate().atTime(3, 0).atZone(Jakarta.zone)
        if (!next.isAfter(z)) next = next.plusDays(1)
        return next.toInstant().toEpochMilli() - now
    }
}

class DoSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val force = inputData.getBoolean(DoSync.KEY_FORCE, false)
        return try {
            val snapshots = DoData.get(applicationContext).snapshots
            if (snapshots is SnapshotSourceImpl) snapshots.refresh(force) else snapshots.refresh()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}
