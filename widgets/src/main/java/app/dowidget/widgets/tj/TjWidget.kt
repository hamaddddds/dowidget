package app.dowidget.widgets.tj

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
class TjWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) { provideContent { Text("Tj") } }
}
class TjWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TjWidget() }

@Composable
fun TjPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {}
