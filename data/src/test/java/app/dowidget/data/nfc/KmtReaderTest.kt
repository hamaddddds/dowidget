package app.dowidget.data.nfc

import app.dowidget.data.CardType
import app.dowidget.data.internal.Jakarta
import app.dowidget.data.isTopUp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime

/**
 * KMT reader against the real card layout (swarm/round2/kmt-fixture.txt). The card's IDm is blanked to
 * 0102030405060708 here; the blocks are the fixture's, unchanged.
 */
class KmtReaderTest {
    private val idm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
    private val pmm = byteArrayOf(0x03, 0x35, 0x42, 0x82.toByte(), 0x82.toByte(), 0x46, 0x8C.toByte(), 0xFF.toByte())

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private val purseBlock = hex("00000000401F0000000000000000000C")

    private val historyBlocks = listOf(
        "32B6B58700001F40012601010100000C",
        "32B650D500002328017401060100000B",
        "32B6238300002710005700010001000A",
        "325A544000000BB80126010101000009",
        "325A15DD00000BB80178015601000008",
        "325A05E4000027100057000100010007",
        "30F3CBF200000BB80126010101000006",
        "30F37C6400000BB80178015201000005",
        "30F37205000013880055000100010004",
        "2DC8DC0400000BB80125010101000003",
        "2DC8741600000BB80136010101000002",
        "2DC862F4000027100125020100000001",
    ).map { hex(it) }

    /** Made-up card number (ASCII digits), never a real one. */
    private val cardNoBlock = "1234567890123456".toByteArray(Charsets.US_ASCII)

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(Jakarta.zone).toInstant().toEpochMilli()

    // ---------------- fake card ----------------

    private fun readOk(blocks: List<ByteArray>): ByteArray {
        val body = blocks.fold(ByteArray(0)) { a, b -> a + b }
        val out = byteArrayOf(0, 0x07) + idm + byteArrayOf(0, 0, blocks.size.toByte()) + body
        out[0] = out.size.toByte()
        return out
    }

    private fun readError(s1: Int, s2: Int): ByteArray = byteArrayOf(12, 0x07) + idm + byteArrayOf(s1.toByte(), s2.toByte())

    private class Sent(val code: Int, val service: Int, val blocks: List<Int>)

    /**
     * Behaves like the real KMT: 1017 refuses multi-block reads (02 A8) and has one block; 200F answers up to 12
     * blocks per read and has 12; 300B has one block; any other service is "not found" (01 A6).
     */
    private inner class FakeKmt(
        val pollingAnswers: Boolean = true,
        val services: Map<Int, List<ByteArray>> = mapOf(
            Felica.SERVICE_KMT_PURSE to listOf(purseBlock),
            Felica.SERVICE_KMT_HISTORY to historyBlocks,
            Felica.SERVICE_KMT_CARD_NO to listOf(cardNoBlock),
        ),
        val refuseMulti: Set<Int> = setOf(Felica.SERVICE_KMT_PURSE),
        val loseAfter: Int = Int.MAX_VALUE,
    ) : FelicaLink {
        val sent = ArrayList<Sent>()

        override fun transceive(command: ByteArray): ByteArray {
            if (sent.size >= loseAfter) throw IOException("tag lost")
            when (command[1].toInt()) {
                0x00 -> {
                    sent += Sent(0x00, ((command[2].toInt() and 0xFF) shl 8) or (command[3].toInt() and 0xFF), emptyList())
                    if (!pollingAnswers) throw IOException("timeout")
                    return byteArrayOf(20, 0x01) + idm + pmm + byteArrayOf(0x90.toByte(), 0xB7.toByte())
                }
                0x06 -> {
                    val service = (command[11].toInt() and 0xFF) or ((command[12].toInt() and 0xFF) shl 8)
                    val n = command[13].toInt() and 0xFF
                    val want = (0 until n).map { command[15 + it * 2].toInt() and 0xFF }
                    sent += Sent(0x06, service, want)
                    val have = services[service] ?: return readError(0x01, 0xA6)
                    if (n > 1 && service in refuseMulti) return readError(0x02, 0xA8)
                    if (n > 12) return readError(0x02, 0xA2)
                    if (want.any { it >= have.size }) return readError(0x01, 0xA8)
                    return readOk(want.map { have[it] })
                }
                else -> throw IOException("unexpected command")
            }
        }
    }

    // ---------------- decoding ----------------

    @Test
    fun purseZeroIsAValidBalance() {
        val p = Felica.decodeKmtPurse(purseBlock)
        assertNotNull(p)
        assertEquals(0, p!!.balance)
        assertEquals(8000, p.lastAmount)
        assertEquals(12, p.count)
    }

    @Test
    fun purseLittleEndianBalance() {
        val b = ByteArray(16)
        b[0] = 0x64; b[1] = 0xE4.toByte()          // 0xE464 = 58468
        assertEquals(58_468, Felica.decodeKmtPurse(b)!!.balance)
        val absurd = ByteArray(16) { 0xFF.toByte() }
        assertNull(Felica.decodeKmtPurse(absurd))
    }

    @Test
    fun historyRecordsKindsAndDates() {
        val recs = Felica.kmtRecords(historyBlocks)
        assertEquals(12, recs.size)
        assertEquals(12, recs.first().sequence)
        assertEquals(1, recs.last().sequence)
        assertEquals(8000, recs.first().amount)
        assertEquals(-8000, recs.first().signed)
        assertEquals(Felica.KIND_TRIP, recs.first().kind)
        assertEquals(0x0126, recs.first().gate)
        assertEquals(millis(2026, 12, 17, 15, 0, 23), recs.first().atMillis)
        assertEquals(millis(2024, 5, 4, 3, 7, 32), recs.last().atMillis)
        assertTrue(recs.last().isTopUp)
        assertEquals(10_000, recs.last().signed)
        assertEquals(4, recs.count { it.isTopUp })
        assertEquals(8, recs.count { !it.isTopUp })
        assertEquals(
            listOf(-8000, -9000, 10000, -3000, -3000, 10000, -3000, -3000, 5000, -3000, -3000, 10000),
            recs.map { it.signed },
        )
        // The history sums exactly to the purse balance (Rp0).
        assertEquals(0, recs.sumOf { it.signed })
    }

    @Test
    fun runningBalanceRebuiltFromPurse() {
        val recs = Felica.kmtRecords(historyBlocks)
        val running = Felica.runningBalances(0, recs)
        assertEquals(listOf(0, 8000, 17000, 7000, 10000, 13000, 3000, 6000, 9000, 4000, 7000, 10000), running)
    }

    @Test
    fun recordsAreSortedNewestFirstWhateverTheBlockOrder() {
        val recs = Felica.kmtRecords(historyBlocks.reversed())
        assertEquals((12 downTo 1).toList(), recs.map { it.sequence })
    }

    @Test
    fun emptyHistoryBlocksAreSkipped() {
        assertNull(Felica.decodeKmtRecord(ByteArray(16)))
        assertEquals(12, Felica.kmtRecords(historyBlocks + ByteArray(16)).size)
    }

    @Test
    fun cardNumberIsMasked() {
        assertEquals("\u2022".repeat(12) + "3456", Felica.maskedCardNumber(cardNoBlock))
        assertNull(Felica.maskedCardNumber(ByteArray(16)))
    }

    // ---------------- frames ----------------

    @Test
    fun multiBlockRefusalFallsBackToSingleBlocks() {
        val card = FakeKmt()
        val r = KmtReader.readBlocks(card, idm, Felica.SERVICE_KMT_PURSE, 12)
        assertFalse(r.serviceMissing)
        assertEquals(1, r.blocks.size)
        assertArrayEquals(purseBlock, r.blocks[0])
        // 12-block read refused (02 A8), then block 0 ok, then block 1 not there (01 A8): stop.
        assertEquals(3, card.sent.size)
        assertEquals((0 until 12).toList(), card.sent[0].blocks)
        assertEquals(listOf(0), card.sent[1].blocks)
        assertEquals(listOf(1), card.sent[2].blocks)
    }

    @Test
    fun refusalFrameParses() {
        val r = Felica.parseRead(hex("0C070102030405060708" + "02A8"))!!
        assertFalse(r.ok)
        assertFalse(r.serviceMissing)
        assertEquals(0x02, r.status1)
        assertEquals(0xA8, r.status2)
        val missing = Felica.parseRead(hex("0C070102030405060708" + "01A6"))!!
        assertTrue(missing.serviceMissing)
    }

    @Test
    fun singleBlockFrameFromTheFixture() {
        val r = Felica.parseRead(hex("1D070102030405060708" + "000001" + "00000000401F0000000000000000000C"))!!
        assertTrue(r.ok)
        assertEquals(1, r.blocks.size)
        assertArrayEquals(purseBlock, r.blocks[0])
    }

    @Test
    fun historyReadsTwelveThenStops() {
        val card = FakeKmt()
        val r = KmtReader.readBlocks(card, idm, Felica.SERVICE_KMT_HISTORY, KmtReader.HISTORY_MAX)
        assertEquals(12, r.blocks.size)
        assertEquals(KmtReader.CHUNK, card.sent[0].blocks.size)
    }

    @Test
    fun missingServiceIsReported() {
        val r = KmtReader.readBlocks(FakeKmt(), idm, 0x090F, 10)
        assertTrue(r.serviceMissing)
        assertTrue(r.blocks.isEmpty())
    }

    // ---------------- full read ----------------

    @Test
    fun fullReadGivesBalanceAndTrips() {
        val card = FakeKmt()
        val out = KmtReader.read(card, idm, 99L)
        assertTrue(out is KmtOutcome.Ok)
        val scan = (out as KmtOutcome.Ok).scan
        assertEquals(CardType.KMT, scan.cardType)
        assertEquals(0, scan.balanceRupiah)
        assertEquals(99L, scan.atMillis)
        assertEquals(12, scan.history.size)
        assertEquals(-8000, scan.history[0].amountRupiah)
        assertFalse(scan.history[0].isTopUp)
        assertTrue(scan.history[2].isTopUp)
        assertEquals(10_000, scan.history[2].amountRupiah)
        assertEquals(0, scan.history.sumOf { it.amountRupiah })
        assertEquals(millis(2026, 12, 17, 15, 0, 23), scan.history[0].atMillis)
        // Polled system 90B7 first, never asked the Suica services.
        assertEquals(Felica.SYSTEM_KMT, card.sent[0].service)
        assertTrue(card.sent.none { it.service == Felica.SERVICE_SUICA_HISTORY })
    }

    @Test
    fun noPollingAnswerUsesTheTagIdm() {
        val out = KmtReader.read(FakeKmt(pollingAnswers = false), idm, 0L)
        assertTrue(out is KmtOutcome.Ok)
        assertEquals(0, (out as KmtOutcome.Ok).scan.balanceRupiah)
    }

    @Test
    fun lostDuringHistoryKeepsTheBalance() {
        // Polling + purse read succeed, then the card leaves.
        val out = KmtReader.read(FakeKmt(loseAfter = 2), idm, 0L)
        assertTrue(out is KmtOutcome.Ok)
        assertEquals(0, (out as KmtOutcome.Ok).scan.balanceRupiah)
        assertTrue(out.scan.history.isEmpty())
    }

    @Test(expected = IOException::class)
    fun lostBeforeThePurseThrows() {
        KmtReader.read(FakeKmt(loseAfter = 1), idm, 0L)
    }

    @Test
    fun cardWithoutKmtServicesIsNotKmt() {
        val out = KmtReader.read(FakeKmt(services = emptyMap()), idm, 0L)
        assertTrue(out === KmtOutcome.NotKmt)
    }

    @Test
    fun legacySuicaFallbackOnlyWithoutPurse() {
        val b = ByteArray(16)
        b[4] = 0x35; b[5] = 0x96.toByte()   // 2026-12-22
        b[10] = 0x64; b[11] = 0x00          // Rp100
        val out = KmtReader.read(FakeKmt(services = mapOf(Felica.SERVICE_SUICA_HISTORY to listOf(b))), idm, 0L)
        assertTrue(out is KmtOutcome.Ok)
        assertEquals(100, (out as KmtOutcome.Ok).scan.balanceRupiah)
    }

    // ---------------- dump ----------------

    @Test
    fun dumpPrintsDecodedValuesAndHidesTheCardNumber() {
        val card = FakeKmt()
        val sb = StringBuilder()
        val state = KmtReader.DumpState()
        for (svc in listOf(Felica.SERVICE_KMT_PURSE, Felica.SERVICE_KMT_HISTORY, Felica.SERVICE_KMT_CARD_NO)) {
            KmtReader.dumpService(card, idm, svc, sb, state)
        }
        val text = sb.toString()
        assertEquals(0, state.purseBalance)
        assertTrue(text.contains("saldo Rp0"))
        assertTrue(text.contains("2026-12-17 15:00:23"))
        assertTrue(text.contains("2024-05-04 03:07:32"))
        assertTrue(text.contains("-Rp8000"))
        assertTrue(text.contains("\u2022".repeat(12) + "3456"))
        assertFalse(text.contains("1234567890123456"))
        assertFalse(text.contains(cardNoBlock.hex()))
    }
}
