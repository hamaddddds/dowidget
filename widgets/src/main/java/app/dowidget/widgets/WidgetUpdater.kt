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

    /** Every Glance widget in [WidgetCatalog]. */
    private fun all(): List<GlanceAppWidget> = listOf(
        KrlWidget(), TumpukWidget(), PayungWidget(), TjWidget(), MakanWidget(),
        OngkosWidget(), UdaraWidget(), LiburWidget(), GempaWidget(), KartuWidget(),
    )

    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        // KRL and Tumpuk: bump their tick so a running Glance session recomposes with a fresh "now".
        // Tumpuk's cards are RemoteCollectionItems (12+) or flipper children (<12) built inline, so a
        // re-render is how its collection is refreshed; no notifyAppWidgetViewDataChanged needed.
        KrlTicker.bump(app)
        for (widget in all()) {
            if (widget is KrlWidget || widget is TumpukWidget) continue
            try {
                widget.updateAll(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One broken widget must not stop the others.
            }
        }
    }

    /** Hook for app start (DoApp.onCreate): widgets re-render whenever the data layer stores a snapshot. */
    fun install() {
        DoData.onSnapshotUpdated = { ctx -> updateAll(ctx) }
    }
}
