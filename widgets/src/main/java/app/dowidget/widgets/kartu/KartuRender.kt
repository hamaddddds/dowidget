package app.dowidget.widgets.kartu

import app.dowidget.data.CardScan
import app.dowidget.data.CardTrip
import app.dowidget.data.CardType
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/**
 * Render cases for CI: the real [KartuContent] with fixed data (no photo: the initial disc is drawn).
 * "balance-zero" mirrors ham's real card (Rp0, last rides Rp8.000 and Rp9.000 before a Rp10.000 top-up; places made up).
 */
internal object KartuRender {
    private val sizes = listOf(WidgetSize.S2x1, WidgetSize.S2x2, WidgetSize.S4x1, WidgetSize.S4x2, WidgetSize.S4x4)
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    private fun snap(card: CardScan?): WidgetSnapshot = Samples.snapshot(RenderClock.NOW).copy(card = card)

    private val zero = CardScan(
        cardType = CardType.KMT,
        balanceRupiah = 0,
        atMillis = RenderClock.NOW - 30 * MIN,
        history = listOf(
            CardTrip(RenderClock.NOW - 5 * DAY, -8000, "Tanah Abang"),
            CardTrip(RenderClock.NOW - 5 * DAY - 2 * HOUR, -9000, "Bogor"),
            CardTrip(RenderClock.NOW - 5 * DAY - 3 * HOUR, 10_000, null),
        ),
    )

    private val full = CardScan(
        cardType = CardType.KMT,
        balanceRupiah = 58_500,
        atMillis = RenderClock.NOW - 2 * HOUR,
        history = listOf(
            CardTrip(RenderClock.NOW - 2 * HOUR, -3000, "Sudirman"),
            CardTrip(RenderClock.NOW - 4 * HOUR, -3000, "Kranji"),
            CardTrip(RenderClock.NOW - DAY, 50_000, null),
            CardTrip(RenderClock.NOW - DAY - HOUR, -3000, "Sudirman"),
        ),
    )

    val cases: List<RenderCase> = listOf(
        RenderCase("kartu", "never-scanned", sizes) { KartuContent(snap(null), RenderClock.NOW, null) },
        RenderCase("kartu", "balance-zero", sizes) { KartuContent(snap(zero), RenderClock.NOW, null) },
        RenderCase("kartu", "balance-58500", sizes) { KartuContent(snap(full), RenderClock.NOW, null) },
    )
}
