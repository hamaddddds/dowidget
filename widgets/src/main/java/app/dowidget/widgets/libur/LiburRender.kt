package app.dowidget.widgets.libur

import app.dowidget.data.Holiday
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/** Render cases for CI: the real [LiburContent] with fixed data (RenderClock.NOW = Tue 22 Dec 2026, 12:20 WIB). */
internal object LiburRender {
    private val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private fun snap(h: Holiday?): WidgetSnapshot = Samples.snapshot(RenderClock.NOW).copy(nextHoliday = h)

    val cases: List<RenderCase> = listOf(
        // Christmas, three days out.
        RenderCase("libur", "soon", sizes) { LiburContent(snap(Holiday("2026-12-25", "Hari Raya Natal", false)), RenderClock.NOW) },
        // Fixture only: a cuti bersama dated on the render day, to draw the "today" state and the cuti tag.
        RenderCase("libur", "today", sizes) { LiburContent(snap(Holiday("2026-12-22", "Cuti Bersama Natal", true)), RenderClock.NOW) },
        RenderCase("libur", "no-data", sizes) { LiburContent(snap(null), RenderClock.NOW) },
    )
}
