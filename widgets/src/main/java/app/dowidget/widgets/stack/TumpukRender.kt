package app.dowidget.widgets.stack

import app.dowidget.data.Samples
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/**
 * CI renders of Tumpuk: the real [TumpukContent] in its Glance-only face (front card at full size + page marks),
 * which is the exact [TumpukCard] composable every StackView card is composed from. One case per card in front,
 * plus the empty and last-train states. Fixed data at [RenderClock.NOW] (2026-12-22 12:20 WIB).
 */
internal object TumpukRender {

    private val sizes = listOf(WidgetSize.S2x2, WidgetSize.S4x2)

    private val sample: WidgetSnapshot by lazy { Samples.snapshot(RenderClock.NOW) }

    /** Nothing synced yet: no trains, no weather, no card, nothing ridden this week. */
    private val empty: WidgetSnapshot by lazy {
        sample.copy(
            departures = emptyList(),
            lastTrain = null,
            fare = null,
            tripStops = emptyList(),
            densityLevel = null,
            rain = null,
            card = null,
            weekFareRupiah = 0,
            weekTrips = 0,
            mealsDoneToday = emptyList(),
        )
    }

    /** Stored trains ran out while trains still run today (the ticker asks for fresh data): "Jadwal perlu update". */
    private val stale: WidgetSnapshot by lazy { sample.copy(departures = emptyList()) }

    /** Last train of the day already gone (moved to 09.20 today): "Kereta habis". */
    private val done: WidgetSnapshot by lazy {
        val last = sample.lastTrain
        sample.copy(
            departures = emptyList(),
            lastTrain = last?.copy(departAtMillis = RenderClock.NOW - 3 * 60 * 60_000L, arriveAtMillis = RenderClock.NOW - 150 * 60_000L),
        )
    }

    private fun front(kind: TumpukKind): List<TumpukKind> = listOf(kind) + TumpukKind.Default.filter { it != kind }

    private fun case(state: String, snap: WidgetSnapshot, kinds: List<TumpukKind> = TumpukKind.Default): RenderCase =
        RenderCase(widget = "tumpuk", state = state, sizes = sizes) {
            TumpukContent(TumpukData(snap, Settings(), kinds, RenderClock.NOW))
        }

    val cases: List<RenderCase>
        get() = listOf(
            case("normal", sample),
            case("payung", sample, front(TumpukKind.Payung)),
            case("makan", sample, front(TumpukKind.Makan)),
            case("ongkos", sample, front(TumpukKind.Ongkos)),
            case("stale", stale),
            case("done", done),
            case("empty", empty),
            case("empty-payung", empty, front(TumpukKind.Payung)),
            case("empty-ongkos", empty, front(TumpukKind.Ongkos)),
        )
}
