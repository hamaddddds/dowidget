package app.dowidget.widgets.krl

import app.dowidget.widgets.krl.KrlFixtures.at
import app.dowidget.widgets.krl.KrlFixtures.dep
import app.dowidget.widgets.krl.KrlFixtures.snap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KrlModelTest {

    @Test
    fun trainIsDroppedTheMomentItDeparts() {
        val now = at(12, 21)
        val ui = krlUi(snap(now, listOf(dep(at(12, 21)), dep(at(12, 27)), dep(at(12, 44)))), now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertEquals(at(12, 27), ui.next?.departAtMillis)
        assertEquals("12.27", ui.time)
        assertEquals(6 * 60_000L, ui.msLeft)
        assertEquals(listOf(at(12, 44)), ui.later.map { it.departAtMillis })
    }

    @Test
    fun trainStillShownOneSecondBeforeItLeaves() {
        val now = at(12, 20, 59)
        val ui = krlUi(snap(now, listOf(dep(at(12, 21)), dep(at(12, 27)))), now)
        assertEquals(at(12, 21), ui.next?.departAtMillis)
        assertEquals(1_000L, ui.msLeft)
    }

    /** ham's Samsung at 12:32 with data from about 12:14: the 12.21 and 12.27 are gone, 12.44 is next. */
    @Test
    fun hamsFrozenWidgetCase() {
        val now = at(12, 32)
        val s = snap(now, listOf(dep(at(12, 21)), dep(at(12, 27)), dep(at(12, 44)), dep(at(12, 51))), updatedAt = at(12, 14))
        val ui = krlUi(s, now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertEquals(at(12, 44), ui.next?.departAtMillis)
        assertEquals(12 * 60_000L, ui.msLeft)
        assertEquals(listOf(at(12, 51)), ui.later.map { it.departAtMillis })
        assertFalse(ui.stale)
        assertFalse(ui.noMoreToday)
        // Two trains left of the stored list, data 18 minutes old, the last train is 22.23: ask for more.
        assertTrue(ui.needsRefresh)
    }

    @Test
    fun lateEveningShortListNeedsNoRefresh() {
        val now = at(21, 50)
        val last = dep(at(22, 23))
        val ui = krlUi(snap(now, listOf(dep(at(22, 5)), last), lastTrain = last, updatedAt = at(21, 20)), now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertFalse(ui.needsRefresh)
    }

    @Test
    fun msLeftIsNeverNegative() {
        val base = at(5, 0)
        val trains = (0 until 40).map { dep(base + it * 13 * 60_000L) }
        var now = base - 30 * 60_000L
        while (now < base + 40 * 13 * 60_000L + 30 * 60_000L) {
            val ui = krlUi(snap(now, trains), now)
            assertTrue("msLeft ${ui.msLeft} at $now", ui.msLeft >= 0L)
            ui.next?.let { assertTrue(it.departAtMillis > now) }
            ui.later.forEach { assertTrue(it.departAtMillis > now) }
            now += 17_000L
        }
    }

    @Test
    fun staleWhenAllTrainsPassedButServiceRuns() {
        val now = at(13, 30)
        val ui = krlUi(snap(now, listOf(dep(at(12, 21)), dep(at(12, 27))), updatedAt = at(12, 14)), now)
        assertTrue(ui.stale)
        assertFalse(ui.noMoreToday)
        assertEquals(KrlMode.NoData, ui.mode)
        assertNull(ui.next)
        assertEquals(0L, ui.msLeft)
        assertEquals("Jadwal lama", ui.caption)
        assertTrue(ui.needsRefresh)
    }

    @Test
    fun doneWithFirstTrainTomorrow() {
        val now = at(23, 40)
        val tomorrow = listOf(dep(at(5, 2, dayOffset = 1)), dep(at(5, 15, dayOffset = 1)))
        val ui = krlUi(snap(now, tomorrow, lastTrain = dep(at(22, 23, dayOffset = 1))), now)
        assertTrue(ui.noMoreToday)
        assertFalse(ui.stale)
        assertEquals(KrlMode.Done, ui.mode)
        assertNull(ui.next)
        assertTrue(ui.later.isEmpty())
        assertEquals(at(5, 2, dayOffset = 1), ui.firstTomorrow?.departAtMillis)
        assertEquals("05.02", ui.firstTomorrowTime)
        assertEquals("Besok 05.02", ui.caption)
        assertEquals("Habis", ui.heroText)
        assertFalse(ui.needsRefresh)
    }

    @Test
    fun doneWithoutTomorrowData() {
        val now = at(23, 40)
        val ui = krlUi(snap(now, listOf(dep(at(22, 23))), lastTrain = dep(at(22, 23))), now)
        assertTrue(ui.noMoreToday)
        assertEquals(KrlMode.Done, ui.mode)
        assertNull(ui.firstTomorrow)
        assertEquals("Besok lagi", ui.caption)
    }

    @Test
    fun afterMidnightStillTodaysServiceDay() {
        // 00:10 belongs to the service day that started at 03:00 yesterday; the 00:25 train is still "today".
        val now = at(0, 10, dayOffset = 1)
        val ui = krlUi(snap(now, listOf(dep(at(0, 25, dayOffset = 1))), lastTrain = dep(at(0, 25, dayOffset = 1))), now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertEquals(at(0, 25, dayOffset = 1), ui.next?.departAtMillis)
        assertFalse(ui.noMoreToday)
        assertEquals(krlServiceDay(at(23, 0)), krlServiceDay(now))
    }

    @Test
    fun serviceDayStartsAtThree() {
        assertEquals(krlServiceDay(at(2, 59, dayOffset = 1)), krlServiceDay(at(12, 0)))
        assertTrue(krlServiceDay(at(3, 0, dayOffset = 1)) > krlServiceDay(at(12, 0)))
        // Year boundary keeps the order.
        assertTrue(krlServiceDay(at(12, 0, dayOffset = 10)) > krlServiceDay(at(12, 0, dayOffset = 9)))
    }

    @Test
    fun earlyMorningFirstTrainIsToday() {
        val now = at(3, 30)
        val ui = krlUi(snap(now, listOf(dep(at(4, 40)), dep(at(4, 55))), updatedAt = at(3, 5)), now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertFalse(ui.noMoreToday)
        assertFalse(ui.stale)
    }

    @Test
    fun noDataAtAll() {
        val now = at(12, 20)
        val ui = krlUi(snap(now, emptyList(), lastTrain = null, updatedAt = now), now)
        assertEquals(KrlMode.NoData, ui.mode)
        assertFalse(ui.stale)
        assertFalse(ui.noMoreToday)
        assertEquals("Buka DoWidget", ui.caption)
        assertTrue(ui.needsRefresh)
    }

    @Test
    fun freshDataNeedsNoRefresh() {
        val now = at(12, 20)
        val ui = krlUi(snap(now, listOf(dep(at(12, 27)), dep(at(12, 44)), dep(at(12, 51)))), now)
        assertFalse(ui.needsRefresh)
    }

    @Test
    fun dayRolledOverNeedsRefresh() {
        val now = at(7, 0)
        val ui = krlUi(snap(now, listOf(dep(at(7, 5)), dep(at(7, 12)), dep(at(7, 20))), updatedAt = at(20, 0, dayOffset = -1)), now)
        assertEquals(KrlMode.Countdown, ui.mode)
        assertTrue(ui.needsRefresh)
    }

    @Test
    fun laterModeBeyondThreeHours() {
        val now = at(3, 5)
        val ui = krlUi(snap(now, listOf(dep(at(6, 30))), updatedAt = now), now)
        assertEquals(KrlMode.Later, ui.mode)
        assertEquals("06.30", ui.heroText)
        assertNotNull(ui.next)
    }
}
