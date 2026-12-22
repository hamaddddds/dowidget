package app.dowidget.data

import app.dowidget.data.internal.Jakarta
import app.dowidget.data.nfc.Apdu
import app.dowidget.data.nfc.BankCards
import app.dowidget.data.nfc.BankRead
import app.dowidget.data.nfc.Felica
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class CardAndTripTest {
    private val idm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)

    private fun block(balance: Int, y: Int, m: Int, d: Int): ByteArray {
        val b = ByteArray(16)
        b[0] = 0x16
        val date = ((y - 2000) shl 9) or (m shl 5) or d
        b[4] = (date shr 8).toByte(); b[5] = date.toByte()
        b[10] = balance.toByte(); b[11] = (balance shr 8).toByte()
        b[14] = 1
        return b
    }

    @Test
    fun readCommandLayout() {
        val cmd = Felica.readWithoutEncryption(idm, 0x090F, listOf(0, 1))
        assertEquals(18, cmd.size)
        assertEquals(18, cmd[0].toInt())
        assertEquals(0x06, cmd[1].toInt())
        assertArrayEquals(idm, cmd.copyOfRange(2, 10))
        assertEquals(1, cmd[10].toInt())
        assertEquals(0x0F, cmd[11].toInt())   // little endian service code
        assertEquals(0x09, cmd[12].toInt())
        assertEquals(2, cmd[13].toInt())
        assertEquals(0x80.toByte(), cmd[14]); assertEquals(0, cmd[15].toInt())
        assertEquals(0x80.toByte(), cmd[16]); assertEquals(1, cmd[17].toInt())
    }

    @Test
    fun legacySuicaHistoryFromReadResponse() {
        val blocks = listOf(block(27_500, 2026, 12, 22), block(30_500, 2026, 12, 22), block(3_500, 2026, 12, 21), block(6_500, 2026, 12, 20))
        val resp = byteArrayOf(0, 0x07) + idm + byteArrayOf(0, 0, blocks.size.toByte()) + blocks.reduce { a, b -> a + b }
        resp[0] = resp.size.toByte()
        val r = Felica.parseRead(resp)!!
        assertTrue(r.ok)
        assertEquals(4, r.blocks.size)
        val scan = Felica.suicaScan(r.blocks, 123L)!!
        assertEquals(CardType.KMT, scan.cardType)
        assertEquals(27_500, scan.balanceRupiah)
        assertEquals(3, scan.history.size)
        assertEquals(-3000, scan.history[0].amountRupiah)          // paid
        assertEquals(27_000, scan.history[1].amountRupiah)         // top-up
        assertTrue(scan.history[1].isTopUp)
        assertEquals(Jakarta.startOfDayMillis(LocalDate.of(2026, 12, 22)), scan.history[0].atMillis)
    }

    @Test
    fun felicaErrorStatus() {
        val resp = byteArrayOf(12, 0x07) + idm + byteArrayOf(0x01, 0xA6.toByte())
        val r = Felica.parseRead(resp)!!
        assertEquals(false, r.ok)
        assertNull(Felica.suicaScan(emptyList(), 0))
    }

    @Test
    fun searchServiceAndSystemCodes() {
        val svc = Felica.parseSearchService(byteArrayOf(12, 0x0B) + idm + byteArrayOf(0x0F, 0x09))!!
        assertEquals(0x090F, svc.code)
        assertTrue(Felica.isReadableWithoutKey(svc.code))
        assertNull(Felica.parseSearchService(byteArrayOf(12, 0x0B) + idm + byteArrayOf(0xFF.toByte(), 0xFF.toByte())))
        val sys = Felica.parseSystemCodes(byteArrayOf(15, 0x0D) + idm + byteArrayOf(2, 0x00, 0x03, 0xFE.toByte(), 0x00))
        assertEquals(listOf(0x0003, 0xFE00), sys)
    }

    @Test
    fun brizziBalanceThroughFakeCard() {
        val ok = byteArrayOf(0x91.toByte(), 0x00)
        val card = Apdu { cmd ->
            when {
                cmd[0] == 0x00.toByte() && cmd[1] == 0xA4.toByte() -> byteArrayOf(0x6A, 0x82.toByte())   // no ISO applets
                cmd[1] == 0x5A.toByte() -> ok
                cmd[1] == 0x6C.toByte() -> byteArrayOf(0x10, 0x27, 0x00, 0x00) + ok                      // 10000 LE
                else -> byteArrayOf(0x91.toByte(), 0xAE.toByte())
            }
        }
        val r = BankCards.read(card)
        assertTrue(r is BankRead.Ok)
        r as BankRead.Ok
        assertEquals(CardType.BRIZZI, r.type)
        assertEquals(10_000, r.balance)
    }

    @Test
    fun unknownIsoCardIsNotRecognized() {
        val r = BankCards.read(Apdu { byteArrayOf(0x6A, 0x82.toByte()) })
        assertTrue(r === BankRead.NotRecognized)
    }

    @Test
    fun tapCashRecord() {
        val secs = 1_000_000L
        val rec = byteArrayOf(0x01, 0x00, 0x0B, 0xB8.toByte(), 0, 0x0F, 0x42, 0x40, 0, 0, 0, 0, 0, 0, 0, 0)
        val t = BankCards.tapCashRecord(rec)
        assertNotNull(t)
        assertEquals(-3000, t!!.amountRupiah)
        val epoch = ZonedDateTime.of(1995, 1, 1, 0, 0, 0, 0, Jakarta.zone).toInstant().toEpochMilli()
        assertEquals(epoch + secs * 1000L, t.atMillis)
    }

    @Test
    fun weekTotalsPreferCardRidesPerDay() {
        fun at(d: Int, h: Int) = ZonedDateTime.of(2026, 12, d, h, 0, 0, 0, Jakarta.zone).toInstant().toEpochMilli()
        val now = at(23, 18)   // Wednesday
        val entries = listOf(
            TripEntry(at(21, 7), 3000, TripSource.ROUTE),             // Mon, logged
            TripEntry(at(21, 17), 3000, TripSource.ROUTE),
            TripEntry(at(22, 0), 3000, TripSource.CARD),              // Tue: card wins over the logged ride
            TripEntry(at(22, 0), 3000, TripSource.CARD),
            TripEntry(at(22, 7), 3000, TripSource.ROUTE),
            TripEntry(at(23, 7), 3000, TripSource.MANUAL),            // Wed
            TripEntry(at(20, 7), 3000, TripSource.ROUTE),             // Sun before: other week
        )
        val w = TripMath.week(entries, now)
        assertEquals(5, w.trips)
        assertEquals(15_000, w.fareRupiah)
    }

    @Test
    fun cardRidesAreOnlyPayments() {
        val scan = CardScan(CardType.KMT, 27_500, 0, listOf(CardTrip(1, -3000, null), CardTrip(2, 20_000, null)))
        val rides = TripMath.cardRides(scan)
        assertEquals(1, rides.size)
        assertEquals(3000, rides[0].fareRupiah)
    }
}
