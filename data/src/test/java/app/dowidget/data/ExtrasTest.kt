package app.dowidget.data

import app.dowidget.data.extras.ExtrasParsers
import app.dowidget.data.extras.RainMath
import app.dowidget.data.internal.Holidays
import app.dowidget.data.internal.Jakarta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class ExtrasTest {
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 22, h, m, 0, 0, Jakarta.zone).toInstant().toEpochMilli()

    @Test
    fun rainOutlook() {
        val o = ExtrasParsers.forecast(Fixtures.text("openmeteo_forecast_kranji.json"))
        val d = ExtrasParsers.forecast(Fixtures.text("openmeteo_forecast_sudirman.json"))
        assertEquals(48, o.times.size)
        val r = RainMath.outlook(o, d, at(7, 10))
        assertEquals(12, r.hourlyPct.size)
        assertEquals(15, r.hourlyPct[0])       // 07:00 at Kranji
        assertEquals(20, r.chanceNowPct)       // max(07:00, 08:00)
        assertEquals(62, r.chanceLaterPct)     // Sudirman 17:00-19:00
        assertTrue(r.bringUmbrella)
    }

    @Test
    fun rainOutlookAtNightLooksAtTomorrow() {
        val o = ExtrasParsers.forecast(Fixtures.text("openmeteo_forecast_kranji.json"))
        val d = ExtrasParsers.forecast(Fixtures.text("openmeteo_forecast_sudirman.json"))
        val r = RainMath.outlook(o, d, at(21, 30))
        // tomorrow: Kranji 06-09 max 25, Sudirman 16-20 = 5
        assertFalse(r.bringUmbrella)
        assertEquals(5, r.chanceLaterPct)
    }

    @Test
    fun airQuality() {
        val a = ExtrasParsers.air(Fixtures.text("openmeteo_air.json"))
        assertNotNull(a)
        assertEquals(92, a!!.aqi)
        assertEquals("Sedang", a.label)
        assertEquals(31.5, a.pm25, 1e-9)
        assertEquals("Baik", ExtrasParsers.aqiLabel(40))
        assertEquals("Tidak sehat", ExtrasParsers.aqiLabel(170))
    }

    @Test
    fun quake() {
        val q = ExtrasParsers.quake(Fixtures.text("bmkg_autogempa.json"))
        assertNotNull(q)
        assertEquals(4.8, q!!.magnitude, 1e-9)
        assertEquals(10, q.depthKm)
        assertEquals("85 km Barat Daya Kab. Sukabumi", q.region)
        assertTrue(q.felt)
        assertEquals(ZonedDateTime.of(2026, 12, 22, 7, 12, 33, 0, Jakarta.zone).toInstant().toEpochMilli(), q.atMillis)
    }

    @Test
    fun holidays() {
        val next = Holidays.next("2026-12-22")!!
        assertEquals("2026-12-24", next.dateIso)
        assertTrue(next.isCutiBersama)
        assertEquals("2026-12-25", Holidays.next("2026-12-25")!!.dateIso)
        assertEquals(26, Holidays.all.count { it.dateIso.startsWith("2027") })
        assertEquals(25, Holidays.all.count { it.dateIso.startsWith("2026") })
    }

    @Test
    fun samplesAreAlive() {
        val now = at(7, 41)
        val s = Samples.snapshot(now)
        assertEquals(4, s.departures.size)
        assertTrue(s.departures.first().departAtMillis > now)
        assertTrue(s.departures.zipWithNext().all { (a, b) -> b.departAtMillis - a.departAtMillis in 600_000L..900_000L })
        assertEquals(3000, s.fare!!.totalRupiah)
        assertEquals("Pintu B", s.fare.legs[0].exitHint)
        assertEquals("Kranji", s.tripStops.first().stationName)
        assertEquals("Sudirman", s.tripStops.last().stationName)
        assertEquals("2026-12-24", s.nextHoliday!!.dateIso)
        assertEquals("ham", s.profile.nickname)
        assertEquals(listOf(true, false, false), s.mealsDoneToday)
        assertEquals(27_500, s.card!!.balanceRupiah)
        assertTrue(s.lastTrain!!.departAtMillis > now)
    }

    @Test
    fun tjFare() {
        assertEquals(2000, DataHonesty.tjFareRupiah(at(6, 30)))
        assertEquals(3500, DataHonesty.tjFareRupiah(at(7, 0)))
    }
}
