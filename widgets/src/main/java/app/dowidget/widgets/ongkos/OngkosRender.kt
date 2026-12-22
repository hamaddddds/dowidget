package app.dowidget.widgets.ongkos

import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase

/**
 * Render cases for CI: the real Glance content [OngkosContent] with fixed data. RenderClock.NOW is Tuesday
 * 22 Dec 2026, so today = index 1 (Monday = 0).
 */
internal object OngkosRender {
    val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private val normal = OngkosData(total = 9_000, trips = 3, days = listOf(6_000, 3_000, 0, 0, 0, 0, 0), today = 1)
    private val heavy = OngkosData(
        total = 84_000, trips = 24,
        days = listOf(13_000, 10_000, 16_000, 6_000, 19_000, 12_000, 8_000), today = 4,
    )
    private val empty = OngkosData(total = 0, trips = 0, days = List(7) { 0 }, today = 1)

    val cases: List<RenderCase> = listOf(
        RenderCase("ongkos", "normal", sizes) { OngkosContent(normal) },
        RenderCase("ongkos", "full-week", sizes) { OngkosContent(heavy) },
        RenderCase("ongkos", "empty-week", sizes) { OngkosContent(empty) },
    )
}
