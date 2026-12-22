package app.dowidget.widgets.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor

/**
 * Pipeline self-test: a trivial Glance Box + Text. If this renders and a real widget doesn't,
 * the problem is in that widget, not in the render harness.
 */
internal object SmokeRender {
    val cases: List<RenderCase> = listOf(
        RenderCase(widget = "_smoke", state = "normal", sizes = WidgetSize.entries.toList()) { SmokeContent() },
    )
}

@Composable
private fun SmokeContent() {
    val size = LocalSize.current
    val bg = androidx.glance.color.ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
    val ink = androidx.glance.color.ColorProvider(day = Color(0xFF000000), night = Color(0xFFFFFFFF))
    Box(
        modifier = GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(bg).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "OK ${bucketFor(size).label} ${size.width.value.toInt()}×${size.height.value.toInt()}",
            style = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold),
        )
    }
}
