package app.dowidget.data

import app.dowidget.data.api.CommuteParsers
import app.dowidget.data.extras.DensityMath
import app.dowidget.data.extras.ExtrasRepository
import app.dowidget.data.repo.LineDirectory
import app.dowidget.data.repo.Mappers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommuteParsersTest {

    private val lines: (String?) -> app.dowidget.data.repo.LineInfo = { key ->
        LineDirectory.FALLBACK[key] ?: LineDirectory.UNKNOWN
    }

    @Test
    fun fareKranjiSudirman() {
        val dto = CommuteParsers.fare(Fixtures.text("fare_kri_sud.json"))
        val fare = Mappers.fare(dto, lines)
        assertEquals(3000, fare.totalRupiah)
        assertEquals(18132, fare.distanceMeters)
        assertEquals(0, fare.transferCount)
        assertEquals(1, fare.legs.size)
        val leg = fare.legs[0]
        assertEquals("Lin Cikarang", leg.line)
        assertEquals(0xFF25B8EB, leg.lineColor)
        assertEquals("2", leg.platform)
        assertEquals(1, leg.carPosition)
        assertEquals("Pintu B", leg.exitHint)
        assertEquals(8, leg.stops)
        assertEquals("Kranji", leg.fromName)
        assertEquals("Sudirman", leg.toName)
        assertEquals(9, dto.legs[0].stops.size)
        assertEquals("KCI-MRI", dto.legs[0].stops[7].id)
    }

    @Test
    fun fareWithTransferToMrt() {
        val fare = Mappers.fare(CommuteParsers.fare(Fixtures.text("fare_kri_blm.json")), lines)
        assertEquals(10000, fare.totalRupiah)
        assertEquals(1, fare.transferCount)
        assertEquals(3, fare.legs.size)
        assertTrue(fare.legs[1].isTransfer)
        assertEquals(90, fare.legs[1].transferMeters)
        assertEquals("Lin Utara Selatan", fare.legs[2].line)
        assertNull(fare.legs[2].platform)
        assertNull(fare.legs[0].exitHint)
    }

    @Test
    fun groupedCompactTimetable() {
        val tt = CommuteParsers.timetableGrouped(Fixtures.text("timetable_kri_grouped_compact.json"))
        assertTrue(tt.size > 40)
        val t5043 = tt.first { it.trip == "5043" }
        assertEquals(7 * 60 + 4, t5043.min)
        assertEquals("KCI:C", t5043.line)
        assertEquals("Kampung Bandan", t5043.boundFor)
        assertEquals("Manggarai", t5043.via)
        assertEquals("2", t5043.platform)
        val bekasi = tt.first { it.trip == "5028" }
        assertEquals("1", bekasi.platform)
        assertEquals("Pasar Senen", tt.first { it.trip == "6013" }.via)
        // sorted by minute
        assertEquals(tt.sortedBy { it.min }, tt)
    }

    @Test
    fun flatTimetable() {
        val tt = CommuteParsers.timetableFlat(Fixtures.text("timetable_sud_flat.json"), "KCI")
        assertEquals(52, tt.size)
        val e = tt.first { it.trip == "5043" }
        assertEquals(7 * 60 + 37, e.min)
        assertEquals("KCI:C", e.line)
        assertNull(e.platform)
    }

    @Test
    fun transfersPickTjHalte() {
        val transfers = CommuteParsers.transfers(Fixtures.text("transfers_sud.json"))
        assertEquals(6, transfers.size)
        assertEquals("B", transfers[0].fromExit?.ref)
        assertNull(transfers[0].toExit)
        assertEquals("LRTJBDB-DKA:B", transfers[1].toExit?.id)
        val halte = ExtrasRepository.pickHalte("KCI-SUD", transfers)
        assertNotNull(halte)
        assertEquals("Dukuh Atas", halte!!.name)
        assertEquals("TJ-H00047P", halte.stationId)
        assertEquals(listOf("1", "1B", "6B"), halte.routes)   // shuttle 51ST left out
    }

    @Test
    fun densityIsMidpointEstimate() {
        val d = CommuteParsers.density(Fixtures.text("density_kri_wd.json"))
        assertEquals("WD", d.day)
        assertEquals(24, d.hours.size)
        assertNull(DensityMath.levelAt(d, 2))        // no service
        assertEquals(0, DensityMath.levelAt(d, 12))
        assertEquals(1, DensityMath.levelAt(d, 7))
        assertTrue(DataHonesty.DENSITY_IS_ESTIMATE)
    }

    @Test
    fun headway() {
        val hw = CommuteParsers.headway(Fixtures.text("headway_tj_h00047p_wd_17.json"))
        assertEquals(3, hw.size)
        assertEquals(161.0, hw[0].headwayS!!, 0.0)
        assertEquals("TJ:1B", hw[1].line)
    }

    @Test
    fun stationAndOperators() {
        val s = Mappers.station(CommuteParsers.station(Fixtures.text("station_kri.json")))
        assertEquals("KCI-KRI", s.id)
        assertEquals("KRI", s.code)
        assertEquals("KCI", s.operator)
        assertEquals(-6.2244, s.lat, 1e-6)
        val ops = CommuteParsers.operators(Fixtures.text("operators_subset.json"))
        val infos = LineDirectory.fromOperators(ops).associateBy { it.key }
        assertEquals(0xFF25B8EB, infos.getValue("KCI:C").color)
        assertEquals(0xFFCA2A51, infos.getValue("MRTJ:M").color)
        assertEquals("Lin Selatan", infos.getValue("LRTJ:S").name)
    }

    @Test
    fun colorParsing() {
        assertEquals(0xFF25B8EB, CommuteParsers.parseColor("#25B8EB", 0))
        assertEquals(0xFFCA2A51, CommuteParsers.parseColor("#ca2a51", 0))
        assertEquals(7L, CommuteParsers.parseColor("nope", 7L))
        assertFalse(CommuteParsers.parseColor(null, 1L) == 0L)
    }
}
