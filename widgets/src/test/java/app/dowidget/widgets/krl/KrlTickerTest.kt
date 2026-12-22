package app.dowidget.widgets.krl

import app.dowidget.widgets.krl.KrlFixtures.at
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KrlTickerTest {

    private fun wake(departs: List<Long>, now: Long, stops: List<Long> = emptyList()) =
        KrlTicker.nextWakeAt(departs, stops, now)

    @Test
    fun minuteTicksWhileTrainIsNear() {
        val now = at(12, 14, 20)
        // 12.21 is 6m40s away: rows change at 12:15:00, wake half a second after.
        assertEquals(at(12, 15) + 500L, wake(listOf(at(12, 21), at(12, 27)), now))
    }

    @Test
    fun wakesWhenTrainLeaves() {
        val now = at(12, 20, 59, )
        val w = wake(listOf(at(12, 21), at(12, 27)), now)
        // The minute boundary (12:21:00.5) is when the 12.21 is gone.
        assertEquals(at(12, 21) + 500L, w)
        assertTrue(w > at(12, 21))
    }

    @Test
    fun ignoresPastTrains() {
        val now = at(12, 32, 10)
        assertEquals(at(12, 33) + 500L, wake(listOf(at(12, 21), at(12, 27), at(12, 44)), now))
    }

    @Test
    fun farTrainSleepsAtMostFifteenMinutes() {
        val now = at(12, 0, 30)
        val w = wake(listOf(at(17, 0)), now)
        assertEquals(now + KrlTicker.MAX_SLEEP_MS, w)
    }

    @Test
    fun topOfTheHourWinsWhenSooner() {
        val now = at(12, 55)
        // Train 4 h away: the next hour boundary (13:00:01) is sooner than the 15 min cap.
        assertEquals(at(13, 0) + KrlTicker.DROP_DELAY_MS, wake(listOf(at(17, 0)), now))
    }

    @Test
    fun startsMinuteTicksHundredMinutesBefore() {
        val now = at(12, 0, 30)
        // Train at 13:50: minute ticks start at 12:10 (100 min before), sooner than the 15 min cap.
        assertEquals(at(12, 10), wake(listOf(at(13, 50)), now))
    }

    @Test
    fun noTrainsStillWakes() {
        val now = at(12, 20, 30)
        val w = wake(emptyList(), now)
        assertTrue(w > now)
        assertTrue(w <= now + KrlTicker.MAX_SLEEP_MS)
    }

    @Test
    fun followsTripStops() {
        val now = at(12, 0, 5)
        // Departure far away, but the line diagram's next stop is at 12:03.
        val w = wake(listOf(at(16, 0)), now, stops = listOf(at(11, 58), at(12, 3), at(12, 9)))
        assertEquals(at(12, 3) + KrlTicker.DROP_DELAY_MS, w)
    }

    @Test
    fun alwaysInTheFutureAndBounded() {
        val base = at(4, 50)
        val trains = (0 until 30).map { base + it * 11 * 60_000L + (it % 3) * 1_000L }
        var now = base - 3 * 60 * 60_000L
        val end = base + 30 * 11 * 60_000L + 60 * 60_000L
        while (now < end) {
            val w = wake(trains, now)
            assertTrue("wake $w not after $now", w >= now + 1_000L)
            assertTrue("wake $w too far from $now", w <= now + KrlTicker.MAX_SLEEP_MS)
            // A train that leaves before the wake would be shown as gone too late.
            val next = trains.filter { it > now }.minOrNull()
            if (next != null) assertTrue("missed train $next (wake $w, now $now)", w <= next + KrlTicker.DROP_DELAY_MS)
            now += 7_919L
        }
    }

    @Test
    fun windowIsTightForMinuteTicks() {
        assertEquals(15_000L, KrlTicker.windowFor(60_000L))
        assertEquals(5 * 60_000L, KrlTicker.windowFor(KrlTicker.MAX_SLEEP_MS * 2))
    }
}
