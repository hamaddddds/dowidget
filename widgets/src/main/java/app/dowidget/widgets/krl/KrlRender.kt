package app.dowidget.widgets.krl

import app.dowidget.data.Departure
import app.dowidget.data.Samples
import app.dowidget.data.TripStop
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.render.RenderCase
import app.dowidget.widgets.render.RenderClock

/**
 * KRL widget states for the CI renders: the real [KrlContent] fed fixed data at [RenderClock.NOW]
 * (2026-12-22 12:20 WIB). No DoData, no clock, no network.
 */
internal object KrlRender {
    private const val NOW = RenderClock.NOW
    private const val MIN = 60_000L
    private const val LINE = "Lin Cikarang"
    private const val COLOR = 0xFF25B8EB
    private const val RIDE = 33 * MIN

    /** Kranji -> Sudirman stops and minutes from Kranji. */
    private val STOPS = listOf(
        "Kranji" to 0, "Cakung" to 4, "Klender Baru" to 8, "Buaran" to 11, "Klender" to 14,
        "Jatinegara" to 19, "Matraman" to 23, "Manggarai" to 27, "Sudirman" to 33,
    )

    private fun dep(trip: String, atMillis: Long) =
        Departure(trip, LINE, COLOR, "Kampung Bandan", atMillis, atMillis + RIDE, "2")

    /** Last weekday train 22:23 WIB (NOW is 12:20 WIB). */
    private val lastTonight = dep("5173", NOW + (10 * 60 + 3) * MIN)

    private fun stopsOf(d: Departure?): List<TripStop> =
        if (d == null) emptyList() else STOPS.map { (name, off) -> TripStop(name, d.departAtMillis + off * MIN) }

    private fun snap(
        departures: List<Departure>,
        lastTrain: Departure? = lastTonight,
        updatedAgoMin: Long = 2,
        empty: Boolean = false,
    ): WidgetSnapshot {
        val base = Samples.snapshot(NOW)
        return base.copy(
            departures = departures,
            lastTrain = lastTrain,
            tripStops = stopsOf(departures.firstOrNull()),
            fare = if (empty) null else base.fare,
            card = if (empty) null else base.card,
            densityLevel = if (empty) null else base.densityLevel,
            updatedAtMillis = NOW - updatedAgoMin * MIN,
        )
    }

    private fun case(state: String, s: WidgetSnapshot) = RenderCase(
        widget = "krl",
        state = state,
        sizes = WidgetSize.entries.toList(),
        content = { KrlContent(krlUi(s, NOW), NOW) },
    )

    val cases: List<RenderCase> by lazy {
        listOf(
            // Next train in 7 min, three more after it.
            case(
                "normal",
                snap(listOf(dep("5043", NOW + 7 * MIN), dep("5523", NOW + 19 * MIN), dep("5045", NOW + 29 * MIN), dep("5047", NOW + 43 * MIN))),
            ),
            // Next train in about a minute (countdown near zero, must not go negative).
            case(
                "soon",
                snap(listOf(dep("5043", NOW + 65_000L), dep("5523", NOW + 13 * MIN), dep("5045", NOW + 25 * MIN))),
            ),
            // One train left tonight.
            case("last-train", dep("5173", NOW + 7 * MIN).let { last -> snap(listOf(last), lastTrain = last) }),
            // Next train more than an hour away: hero is the departure clock, not a countdown.
            case("later", snap(listOf(dep("5101", NOW + 95 * MIN), dep("5103", NOW + 110 * MIN)))),
            // Nothing loaded yet.
            case("no-data", snap(emptyList(), lastTrain = null, updatedAgoMin = 0, empty = true)),
            // Data two hours old: every stored train has left, more run tonight -> "Jadwal perlu update".
            case(
                "stale",
                snap(listOf(dep("4031", NOW - 110 * MIN), dep("4033", NOW - 98 * MIN), dep("4035", NOW - 86 * MIN)), updatedAgoMin = 120),
            ),
            // Today's last train has gone; tomorrow's first (05.01) is known -> "Kereta habis", chip "Besok 05.01".
            case(
                "done",
                snap(listOf(dep("5001", NOW + (16 * 60 + 41) * MIN)), lastTrain = dep("5173", NOW - 20 * MIN), updatedAgoMin = 5),
            ),
        )
    }
}
