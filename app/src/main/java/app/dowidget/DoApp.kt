package app.dowidget

import android.app.Application
import android.util.Log
import app.dowidget.data.DoData
import app.dowidget.data.DoSync
import app.dowidget.widgets.WidgetUpdater
import app.dowidget.widgets.makan.MakanReminders
import app.dowidget.widgets.naik.NaikNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** App start wiring: widget refresh hook, background sync, notification channels, meal reminders. */
class DoApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        // Every fresh snapshot the sync stores re-renders all widgets.
        DoData.onSnapshotUpdated = { ctx -> WidgetUpdater.updateAll(ctx) }

        // Each step is isolated so one failing piece never blocks app start.
        step("naik channel") { NaikNotifier.createChannel(this) }
        step("makan channel") { MakanReminders.createChannel(this) }

        appScope.launch {
            try {
                val settings = DoData.get(this@DoApp).stores.settings.first()
                if (settings.autoRefresh) DoSync.schedule(this@DoApp) else DoSync.refreshNow(this@DoApp)
                if (settings.notifyMeals) MakanReminders.schedule(this@DoApp, settings.mealTimes)
            } catch (e: Exception) {
                Log.w(Tag, "meal reminders not scheduled", e)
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
