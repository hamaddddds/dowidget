package app.dowidget.widgets.payung

import app.dowidget.data.RainOutlook
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase

/**
 * Render cases for CI (contract in render/RenderCase.kt): the real Glance content with fixed data at
 * RenderClock.NOW (12:20 WIB, so the hourly bars start at 12). Sizes: every bucket the widget info XML can reach
 * (minResize 130 x 57 dp, so 2x1 and 4x1 too; 4x4 by stretching).
 */
internal object PayungRender {
    val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)

    private val rain = PayungData(
        RainOutlook(
            chanceNowPct = 20, chanceLaterPct = 60,
            hourlyPct = listOf(20, 15, 10, 10, 15, 25, 35, 45, 60, 70, 55, 30),
            bringUmbrella = true,
        ),
        fromCode = "KRI", toCode = "SUD", startHour = 12,
    )
    private val dry = PayungData(
        RainOutlook(
            chanceNowPct = 5, chanceLaterPct = 10,
            hourlyPct = listOf(5, 5, 5, 10, 10, 10, 15, 10, 5, 5, 5, 5),
            bringUmbrella = false,
        ),
        fromCode = "KRI", toCode = "SUD", startHour = 12,
    )
    private val noHourly = PayungData(
        RainOutlook(chanceNowPct = 70, chanceLaterPct = 40, hourlyPct = emptyList(), bringUmbrella = true),
        fromCode = "KRI", toCode = "SUD", startHour = 12,
    )
    private val noData = PayungData(null, "KRI", "SUD", 12)

    val cases: List<RenderCase> = listOf(
        RenderCase("payung", "rain", sizes) { PayungContent(rain) },
        RenderCase("payung", "dry", sizes) { PayungContent(dry) },
        RenderCase("payung", "no-hourly", sizes) { PayungContent(noHourly) },
        RenderCase("payung", "no-data", sizes) { PayungContent(noData) },
    )
}
