package app.dowidget.widgets.ongkos

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.text.Text
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize

// STUB: Agent 5 replaces this file. Keep the class and function names.
class OngkosWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) { provideContent { Text("Ongkos") } }
}
class OngkosWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = OngkosWidget() }

@Composable
fun OngkosPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {}
