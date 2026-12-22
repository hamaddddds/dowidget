package app.dowidget.widgets

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.updateAll
import app.dowidget.data.DoData
import app.dowidget.widgets.gempa.GempaWidget
import app.dowidget.widgets.kartu.KartuWidget
import app.dowidget.widgets.krl.KrlTicker
import app.dowidget.widgets.krl.KrlWidget
import app.dowidget.widgets.libur.LiburWidget
import app.dowidget.widgets.makan.MakanWidget
import app.dowidget.widgets.ongkos.OngkosWidget
import app.dowidget.widgets.payung.PayungWidget
import app.dowidget.widgets.stack.TumpukWidget
import app.dowidget.widgets.tj.TjWidget
import app.dowidget.widgets.udara.UdaraWidget
import kotlin.coroutines.cancellation.CancellationException

/** Re-renders every placed DoWidget widget. Call after a fresh snapshot is stored or a setting changes. */
object WidgetUpdater {

    /** Every Glance widget in [WidgetCatalog]: all 10. KRL and Tumpuk go through [KrlTicker.bump]. */
    private fun all(): List<GlanceAppWidget> = listOf(
        KrlWidget(), TumpukWidget(), PayungWidget(), TjWidget(), MakanWidget(),
        OngkosWidget(), UdaraWidget(), LiburWidget(), GempaWidget(), KartuWidget(),
    )

    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        var krlDone = false
        for (widget in all()) {
            try {
                if (widget is KrlWidget || widget is TumpukWidget) {
                    // Both at once: bump writes a fresh tick into their Glance state, so a running session
                    // recomposes with a fresh "now". Tumpuk's cards are built inline, so a re-render refreshes them.
                    if (!krlDone) {
                        krlDone = true
                        KrlTicker.bump(app)
                    }
                } else {
                    widget.updateAll(app)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One broken widget must not stop the others.
            }
        }
        // New data means new departures: re-arm the KRL ticker now, even if the Glance render is delayed.
        try {
            KrlTicker.rearm(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next render arms it.
        }
    }

    /** Re-renders only KRL and Tumpuk (the cheap path for the clock, a route swap, a card scan). */
    suspend fun updateKrl(context: Context) {
        try {
            KrlTicker.bump(context.applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never crash a caller over a widget.
        }
    }

    /** Hook for app start (DoApp.onCreate): widgets re-render whenever the data layer stores a snapshot. */
    fun install() {
        DoData.onSnapshotUpdated = { ctx -> updateAll(ctx) }
    }
}
