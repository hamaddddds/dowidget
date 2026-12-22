package app.dowidget.widgets.krl

import app.dowidget.data.Departure
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import java.time.ZoneId
import java.time.ZonedDateTime

/** Plain JVM fixtures for the KRL model and ticker tests (no Android needed). */
internal object KrlFixtures {
    private val zone: ZoneId = ZoneId.of("Asia/Jakarta")

    /** 2026-12-22 (+[dayOffset] days) at [h]:[m]:[s] Jakarta, epoch millis. */
    fun at(h: Int, m: Int, s: Int = 0, dayOffset: Long = 0): Long =
        ZonedDateTime.of(2026, 12, 22, h, m, s, 0, zone).plusDays(dayOffset).toInstant().toEpochMilli()

    fun dep(atMillis: Long, trip: String = "T${atMillis / 60_000L % 10_000L}"): Departure =
        Departure(trip, "Cikarang Line", 0xFF25B8EB, "Kampung Bandan", atMillis, atMillis + 29 * 60_000L, "2")

    /**
     * The demo snapshot with our own trains. [updatedAt] defaults to a few minutes before [now], like a fresh sync.
     */
    fun snap(
        now: Long,
        departures: List<Departure>,
        lastTrain: Departure? = dep(at(22, 23)),
        updatedAt: Long = now - 3 * 60_000L,
    ): WidgetSnapshot = Samples.snapshot(now).copy(
        departures = departures,
        lastTrain = lastTrain,
        tripStops = emptyList(),
        updatedAtMillis = updatedAt,
    )
}
