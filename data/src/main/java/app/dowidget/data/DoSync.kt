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
 * - every 30 min with network: refresh the snapshot (weather, departures, extras)
 * - daily near 03:00: the big sync (stations, timetables incl. intermediate stops, fares)
 */
object DoSync {
    private const val PERIODIC = "dowidget-sync-30m"
    private const val DAILY = "dowidget-sync-daily"
    private const val NOW = "dowidget-sync-now"
    internal const val KEY_FORCE = "force"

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
