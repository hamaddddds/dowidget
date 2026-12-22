package app.dowidget.data

import app.dowidget.data.api.CommuteParsers
import app.dowidget.data.api.TimetableMath
import app.dowidget.data.api.TtEntry
import app.dowidget.data.internal.Jakarta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class DepartureFilterTest {

    private val kri = CommuteParsers.timetableGrouped(Fixtures.text("timetable_kri_grouped_compact.json"))
    private val sud = CommuteParsers.timetableFlat(Fixtures.text("timetable_sud_flat.json"), "KCI")

    @Test
    fun keepsOnlyTrainsThatReachSudirmanLater() {
        val m = TimetableMath.match(kri, sud, fromMin = 7 * 60)
        val trips = m.map { it.origin.trip }
        assertEquals(
            listOf("5043", "5523", "5045", "5047", "5049", "5527", "5051", "5053", "5529", "5055", "5057", "5059"),
            trips,
        )
        // via Pasar Senen never reaches Sudirman
        assertTrue(trips.none { it in setOf("6013", "6015", "6017", "6019", "6021") })
        // Cikarang/Bekasi-bound trips pass Sudirman before Kranji: dropped
        assertFalse("5032" in trips)
        assertFalse("6010" in trips)
        val first = m.first()
        assertEquals(7 * 60 + 4, first.departMin)
        assertEquals(7 * 60 + 37, first.arriveMin)
        assertEquals("2", first.origin.platform)
    }

    @Test
    fun fromMinuteFilters() {
        val m = TimetableMath.match(kri, sud, fromMin = 8 * 60 + 30)
        assertEquals("5055", m.first().origin.trip)
    }

    @Test
    fun afterMidnightBelongsToServiceDay() {
        val origin = listOf(TtEntry("9001", 1430, "KCI:C", "X"), TtEntry("9002", 10, "KCI:C", "X"))
        val dest = listOf(TtEntry("9001", 15, "KCI:C", "X"), TtEntry("9002", 40, "KCI:C", "X"))
        val m = TimetableMath.match(origin, dest, fromMin = 1400)
        assertEquals(listOf("9001", "9002"), m.map { it.origin.trip })
        assertEquals(1440 + 15, m[0].arriveMin)
        assertEquals(1440 + 10, m[1].departMin)
    }

    @Test
    fun serviceClock() {
        val z = ZonedDateTime.of(2026, 12, 23, 0, 20, 0, 0, Jakarta.zone)
        val millis = z.toInstant().toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 22), Jakarta.serviceDate(millis))
        assertEquals(1460, Jakarta.serviceMinute(millis))
        assertEquals(millis, Jakarta.millisAt(LocalDate.of(2026, 12, 22), 1460))
    }

    @Test
    fun dayTypes() {
        assertEquals("WD", Jakarta.dayType(LocalDate.of(2026, 12, 22)))
        assertEquals("SUN", Jakarta.dayType(LocalDate.of(2026, 12, 25)))    // Natal
        assertEquals("WD", Jakarta.dayType(LocalDate.of(2026, 12, 24)))     // cuti bersama keeps the weekday timetable
        assertEquals("SAT", Jakarta.dayType(LocalDate.of(2026, 12, 26)))
        assertEquals("SUN", Jakarta.dayType(LocalDate.of(2026, 12, 27)))
    }
}
