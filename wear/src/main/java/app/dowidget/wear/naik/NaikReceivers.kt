package app.dowidget.wear.naik

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.dowidget.wear.data.WatchStore

/** Alarm target: the Mode Naik buzz ([NaikScheduler.ACTION_ALERT]) and the tidy-up after arrival. */
class NaikReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            NaikScheduler.ACTION_ALERT -> NaikScheduler.fire(
                app,
                station = intent.getStringExtra(NaikScheduler.EXTRA_STATION).orEmpty(),
                demo = intent.getBooleanExtra(NaikScheduler.EXTRA_DEMO, false),
                alertAt = intent.getLongExtra(NaikScheduler.EXTRA_ALERT_AT, 0L),
            )
            NaikScheduler.ACTION_END -> NaikScheduler.cancel(app)
        }
    }
}

/** After a reboot alarms are gone: re-apply the trip (own copy first, else what WatchStore holds). */
class NaikBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext
        try {
            // WatchStore.get loads from disk synchronously, so naik.value is ready here.
            val naik = NaikScheduler.saved(app) ?: WatchStore.get(app).naik.value
            if (naik != null) NaikScheduler.apply(app, naik)
        } catch (t: Throwable) {
            Log.w("DoWidgetNaik", "boot re-apply failed", t)
        }
    }
}
