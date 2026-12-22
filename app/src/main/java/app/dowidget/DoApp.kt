package app.dowidget

import android.app.Application
import android.util.Log
import app.dowidget.data.DoData
import app.dowidget.data.DoSync
import app.dowidget.wear.WearSync
import app.dowidget.widgets.WidgetUpdater
import app.dowidget.widgets.makan.MakanReminders
import app.dowidget.widgets.naik.NaikNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * App start wiring: widget refresh hook, background sync, notification channels, meal reminders.
 *
 * Only a field assignment runs on the main thread. Channels, the settings read, sync scheduling and meal
 * alarms all run on a background dispatcher, so the first frame (and every widget broadcast that wakes the
 * process) is never held up. The notifiers create their channel again before posting, so nothing races.
 */
class DoApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        // Every fresh snapshot the sync stores re-renders all widgets.
        DoData.onSnapshotUpdated = { ctx -> WidgetUpdater.updateAll(ctx) }
        // Galaxy Watch: wraps the hook above (widgets first), sends state + Mode Naik over the Data Layer.
        step("wear sync") { WearSync.install(this) }

        appScope.launch {
            // Each step is isolated so one failing piece never blocks the others.
            step("naik channel") { NaikNotifier.createChannel(this@DoApp) }
            step("makan channel") { MakanReminders.createChannel(this@DoApp) }

            val settings = try {
                DoData.get(this@DoApp).stores.settings.first()
            } catch (e: Exception) {
                Log.w(Tag, "settings not readable at start", e)
                return@launch
            }
            step("sync") {
                if (settings.autoRefresh) DoSync.schedule(this@DoApp) else DoSync.refreshNow(this@DoApp)
            }
            step("meal reminders") {
                if (settings.notifyMeals) MakanReminders.schedule(this@DoApp, settings.mealTimes)
            }
        }
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(Tag, "start step failed: $name", e)
        }
    }

    private companion object {
        const val Tag = "DoApp"
    }
}
