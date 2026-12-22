package app.dowidget.wear

import android.app.Application
import android.os.Build
import android.util.Log
import app.dowidget.wear.data.PhoneSync
import app.dowidget.wear.data.WatchRefresh
import app.dowidget.wear.data.WatchStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Loads the watch's stored data before any tile, complication or activity runs, schedules the watch's own
 * schedule refresh, and catches up with the phone's latest Data Layer items once per start.
 */
class WearApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        WatchStore.get(this)
        // Robolectric renders (W5) build this Application too: no WorkManager or Play services there.
        if (Build.FINGERPRINT == "robolectric") return
        try {
            WatchRefresh.schedule(this)
        } catch (e: Exception) {
            Log.w(TAG, "schedule failed", e)
        }
        scope.launch {
            try {
                PhoneSync.pull(this@WearApp)
                if (WatchRefresh.needsFetch(this@WearApp, System.currentTimeMillis())) {
                    WatchRefresh.refreshNow(this@WearApp)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "start sync failed", e)
            }
        }
    }

    private companion object { const val TAG = "DoWidgetWear" }
}
