package app.dowidget.widgets.tj

import app.dowidget.data.TjInfo
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase

/** Render cases for CI: the real Glance content [TjContent] with fixed data (contract in render/RenderCase.kt). */
internal object TjRender {
    val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private val normal = TjInfo("Dukuh Atas", listOf("1", "1B", "6B"), 6)
    private val manyRoutes = TjInfo("Harmoni", listOf("1", "2", "3", "8", "2B", "3F", "10H", "13C"), 4)
    private val noHeadway = TjInfo("Halte Kranji", listOf("11D"), null)

    val cases: List<RenderCase> = listOf(
        RenderCase("tj", "normal", sizes) { TjContent(normal) },
        RenderCase("tj", "many-routes", sizes) { TjContent(manyRoutes) },
        RenderCase("tj", "no-headway", sizes) { TjContent(noHeadway) },
        RenderCase("tj", "no-data", sizes) { TjContent(null) },
    )
}
