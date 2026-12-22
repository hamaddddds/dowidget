package app.dowidget.widgets.stack

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.text.Text
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize

// STUB: Agent 4 replaces this file. Keep the class and function names.
class TumpukWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) { provideContent { Text("Tumpuk") } }
}
class TumpukPinReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TumpukWidget() }

@Composable
fun TumpukPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {}
