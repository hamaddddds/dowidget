package app.dowidget.widgets.udara

import app.dowidget.data.AirQuality
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/** Render cases for CI: the real [UdaraContent] with fixed data at every bucket the widget can be resized to. */
internal object UdaraRender {
    private val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private fun snap(air: AirQuality?): WidgetSnapshot = Samples.snapshot(RenderClock.NOW).copy(air = air)

    val cases: List<RenderCase> = listOf(
        RenderCase("udara", "normal", sizes) { UdaraContent(snap(AirQuality(92, 31.5, "Sedang")), RenderClock.NOW) },
        RenderCase("udara", "unhealthy", sizes) { UdaraContent(snap(AirQuality(168, 88.9, "Tidak sehat")), RenderClock.NOW) },
        RenderCase("udara", "no-data", sizes) { UdaraContent(snap(null), RenderClock.NOW) },
    )
}
