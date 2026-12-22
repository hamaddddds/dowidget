package app.dowidget.widgets.gempa

import app.dowidget.data.Quake
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/** Render cases for CI: the real [GempaContent] with fixed data at every bucket the widget can be resized to. */
internal object GempaRender {
    private val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)
    private const val MIN = 60_000L

    private fun snap(q: Quake?): WidgetSnapshot = Samples.snapshot(RenderClock.NOW).copy(quake = q)

    val cases: List<RenderCase> = listOf(
        RenderCase("gempa", "recent", sizes) {
            GempaContent(snap(Quake(4.8, "85 km Barat Daya Kab. Sukabumi", 10, RenderClock.NOW - 3 * 60 * MIN, true)), RenderClock.NOW)
        },
        RenderCase("gempa", "strong", sizes) {
            GempaContent(snap(Quake(6.2, "Laut Banda, 210 km Tenggara Maluku Barat Daya", 120, RenderClock.NOW - 25 * MIN, false)), RenderClock.NOW)
        },
        RenderCase("gempa", "none", sizes) { GempaContent(snap(null), RenderClock.NOW) },
    )
}
