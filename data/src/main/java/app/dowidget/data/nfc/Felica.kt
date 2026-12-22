/*
 * FeliCa (JIS X 6319-4) frames and decoders for DoWidget's read-only card reader.
 *
 * KMT (KAI Commuter) layout, decoded from a real card dump (round 2, see swarm/round2/kmt-fixture.txt):
 *   system 0x90B7
 *   service 0x1017 (purse, 1 block, no key): bytes 0-3 LE = balance, bytes 4-7 LE = last amount, bytes 14-15 BE = count
 *   service 0x200F (history, cyclic, no key): bytes 0-3 BE = seconds since 2000-01-01 00:00 Jakarta local time,
 *     bytes 4-7 BE = amount (always positive), bytes 8-9 = gate code, byte 12 = kind (1 trip, 0 top-up),
 *     bytes 14-15 BE = sequence number
 *   service 0x300B (card number, ASCII digits, no key), 0x30CB (unknown, no key)
 *
 * The legacy Suica-style layout (service 0x090F, balance in bytes 10-11 LE, date in bytes 4-5) is kept as a fallback
 * for cards without service 0x1017. It is ported from osp-kue-reader, FelicaParser.kt:
 *   Copyright 2026 Akmal (@muhakmal) and contributors.
 *   Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance
 *   with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 *   Unless required by applicable law or agreed to in writing, software distributed under the License is distributed
 *   on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * Changes: rewritten as pure functions, block-by-block fallback, ride amounts from balance differences,
 * extra read-only discovery commands (Request System Code, Search Service Code) for the dump.
 *
 * Only read commands are built here: Polling 0x00, Read Without Encryption 0x06, Search Service Code 0x0A,
 * Request System Code 0x0C. Nothing ever writes to a card.
 */
package app.dowidget.data.nfc

import app.dowidget.data.CardScan
import app.dowidget.data.CardTrip
import app.dowidget.data.CardType
import app.dowidget.data.internal.Jakarta
import java.time.LocalDate
import java.time.LocalDateTime

internal object Felica {
    // ---- KMT (KAI Commuter) ----
    const val SYSTEM_KMT = 0x90B7
    const val SERVICE_KMT_PURSE = 0x1017
    const val SERVICE_KMT_HISTORY = 0x200F
    const val SERVICE_KMT_CARD_NO = 0x300B
    const val SERVICE_KMT_EXTRA = 0x30CB

    // ---- legacy Suica-style layout (fallback only) ----
    const val SERVICE_SUICA_HISTORY = 0x090F
    const val SERVICE_SUICA_ATTRIBUTE = 0x008B

    const val MAX_PLAUSIBLE_BALANCE = 2_000_000

    /** Read Without Encryption status flag 2 for "service not found" (status 01 A6). */
    const val STATUS_SERVICE_NOT_FOUND = 0xA6

    /** Services tried in the dump only when the card does not answer Search Service Code. */
    val GUESS_SERVICES = listOf(
        SERVICE_KMT_PURSE, SERVICE_KMT_HISTORY, SERVICE_KMT_EXTRA,
        SERVICE_SUICA_HISTORY, SERVICE_SUICA_ATTRIBUTE,
    )

    private fun b(v: Int): Byte = v.toByte()
    private fun u(x: Byte): Int = x.toInt() and 0xFF

    fun polling(systemCode: Int, requestCode: Int = 0x01): ByteArray =
        byteArrayOf(6, 0x00, b(systemCode shr 8), b(systemCode), b(requestCode), 0x00)

    fun requestSystemCode(idm: ByteArray): ByteArray = byteArrayOf(10, 0x0C) + idm

    fun searchServiceCode(idm: ByteArray, index: Int): ByteArray =
        byteArrayOf(12, 0x0A) + idm + byteArrayOf(b(index), b(index shr 8))

    /** Read Without Encryption for one service, 2-byte block list elements (blocks 0..255). */
    fun readWithoutEncryption(idm: ByteArray, serviceCode: Int, blocks: List<Int>): ByteArray {
        require(blocks.isNotEmpty() && blocks.all { it in 0..255 })
        val size = 14 + blocks.size * 2
        val out = ByteArray(size)
        out[0] = b(size)
        out[1] = 0x06
        System.arraycopy(idm, 0, out, 2, 8)
        out[10] = 1
        out[11] = b(serviceCode)          // service code is little endian
        out[12] = b(serviceCode shr 8)
        out[13] = b(blocks.size)
        blocks.forEachIndexed { i, blk ->
            out[14 + i * 2] = 0x80.toByte()
            out[15 + i * 2] = b(blk)
        }
        return out
    }

    class ReadResult(val status1: Int, val status2: Int, val blocks: List<ByteArray>) {
        val ok: Boolean get() = status1 == 0 && status2 == 0
        val serviceMissing: Boolean get() = status1 != 0 && status2 == STATUS_SERVICE_NOT_FOUND
    }

    /** [len][0x07][IDm 8][status1][status2][n][16*n] */
    fun parseRead(resp: ByteArray?): ReadResult? {
        if (resp == null || resp.size < 12 || resp[1] != 0x07.toByte()) return null
        val s1 = u(resp[10])
        val s2 = u(resp[11])
        if (s1 != 0 || s2 != 0 || resp.size < 13) return ReadResult(s1, s2, emptyList())
        val n = u(resp[12])
        val blocks = ArrayList<ByteArray>(n)
        var off = 13
        for (i in 0 until n) {
            if (off + 16 > resp.size) break
            blocks += resp.copyOfRange(off, off + 16)
            off += 16
        }
        return ReadResult(s1, s2, blocks)
    }

    /** Polling response [len][0x01][IDm 8][PMm 8]... -> IDm. */
    fun parsePollingIdm(resp: ByteArray?): ByteArray? {
        if (resp == null || resp.size < 18 || resp[1] != 0x01.toByte()) return null
        return resp.copyOfRange(2, 10)
    }

    /** Request System Code response [len][0x0D][IDm 8][n][codes, big endian]. */
    fun parseSystemCodes(resp: ByteArray?): List<Int> {
        if (resp == null || resp.size < 11 || resp[1] != 0x0D.toByte()) return emptyList()
        val n = u(resp[10])
        return (0 until n).mapNotNull { i ->
            val o = 11 + i * 2
            if (o + 1 < resp.size) (u(resp[o]) shl 8) or u(resp[o + 1]) else null
        }
    }

    class Node(val code: Int, val isArea: Boolean, val endCode: Int?)

    /** Search Service Code response [len][0x0B][IDm 8][code LE (2) | area code LE + end LE (4)]. Null at the end (FFFF). */
    fun parseSearchService(resp: ByteArray?): Node? {
        if (resp == null || resp.size < 12 || resp[1] != 0x0B.toByte()) return null
        val code = u(resp[10]) or (u(resp[11]) shl 8)
        if (code == 0xFFFF) return null
        return if (resp.size >= 14) {
            val end = u(resp[12]) or (u(resp[13]) shl 8)
            Node(code, true, end)
        } else {
            Node(code, false, null)
        }
    }

    /** Bit 0 set = no key needed (Read Without Encryption allowed). */
    fun isReadableWithoutKey(serviceCode: Int): Boolean = serviceCode and 0x01 == 1

    private fun le32(b: ByteArray, o: Int): Long =
        u(b[o]).toLong() or (u(b[o + 1]).toLong() shl 8) or (u(b[o + 2]).toLong() shl 16) or (u(b[o + 3]).toLong() shl 24)

    private fun be32(b: ByteArray, o: Int): Long =
        (u(b[o]).toLong() shl 24) or (u(b[o + 1]).toLong() shl 16) or (u(b[o + 2]).toLong() shl 8) or u(b[o + 3]).toLong()

    private fun be16(b: ByteArray, o: Int): Int = (u(b[o]) shl 8) or u(b[o + 1])

    // =============================== KMT ===============================

    /** KMT purse (service 0x1017 block 0). */
    class KmtPurse(val balance: Int, val lastAmount: Int, val count: Int)

    /** Purse block: balance bytes 0-3 LE (0 is a valid balance), last amount bytes 4-7 LE, count bytes 14-15 BE. */
    fun decodeKmtPurse(block: ByteArray): KmtPurse? {
        if (block.size < 16) return null
        val balance = le32(block, 0)
        if (balance < 0L || balance > MAX_PLAUSIBLE_BALANCE.toLong()) return null
        val last = le32(block, 4).coerceIn(0L, MAX_PLAUSIBLE_BALANCE.toLong())
        return KmtPurse(balance.toInt(), last.toInt(), be16(block, 14))
    }

    const val KIND_TOP_UP = 0
    const val KIND_TRIP = 1

    /** One KMT history record (service 0x200F). [amount] is always positive; [signed] is minus for trips. */
    class KmtRecord(
        val atMillis: Long,
        val amount: Int,
        val kind: Int,
        val gate: Int,
        val sequence: Int,
    ) {
        val isTopUp: Boolean get() = kind == KIND_TOP_UP
        val signed: Int get() = if (isTopUp) amount else -amount
    }

    private val KMT_EPOCH: LocalDateTime = LocalDateTime.of(2000, 1, 1, 0, 0, 0)

    /** Seconds since 2000-01-01 00:00 local Jakarta time -> epoch millis. */
    fun kmtMillis(seconds: Long): Long =
        KMT_EPOCH.plusSeconds(seconds).atZone(Jakarta.zone).toInstant().toEpochMilli()

    /** Empty (all zero) or implausible blocks give null. */
    fun decodeKmtRecord(block: ByteArray): KmtRecord? {
        if (block.size < 16 || block.all { it == 0.toByte() }) return null
        val secs = be32(block, 0)
        val amount = be32(block, 4)
        if (secs == 0L || amount <= 0L || amount > MAX_PLAUSIBLE_BALANCE.toLong()) return null
        return KmtRecord(
            atMillis = kmtMillis(secs),
            amount = amount.toInt(),
            kind = u(block[12]),
            gate = be16(block, 8),
            sequence = be16(block, 14),
        )
    }

    /** Records newest first: highest sequence number first, then latest time. */
    fun kmtRecords(blocks: List<ByteArray>): List<KmtRecord> =
        blocks.mapNotNull { decodeKmtRecord(it) }
            .sortedWith(compareByDescending<KmtRecord> { it.sequence }.thenByDescending { it.atMillis })

    /**
     * Balance right after each record (same order as [recordsNewestFirst]), rebuilt backwards from the purse balance:
     * the newest record leaves the purse balance, each older one leaves (balance after the newer one) minus its amount.
     */
    fun runningBalances(purseBalance: Int, recordsNewestFirst: List<KmtRecord>): List<Int> {
        val out = ArrayList<Int>(recordsNewestFirst.size)
        var after = purseBalance
        for (r in recordsNewestFirst) {
            out += after
            after -= r.signed
        }
        return out
    }

    /** CardScan for a KMT: trips negative, top-ups positive, newest first, exact gate times. */
    fun kmtScan(purse: KmtPurse, historyBlocks: List<ByteArray>, nowMillis: Long): CardScan {
        val trips = kmtRecords(historyBlocks).map { CardTrip(it.atMillis, it.signed, null) }
        return CardScan(CardType.KMT, purse.balance, nowMillis, trips)
    }

    /** Card number block (service 0x300B, ASCII digits) masked to its last 4 digits. The clear number never leaves. */
    fun maskedCardNumber(block: ByteArray): String? {
        val digits = StringBuilder()
        for (x in block) {
            val c = u(x)
            if (c in 0x30..0x39) digits.append(c.toChar())
        }
        if (digits.length < 4) return null
        return "\u2022".repeat(digits.length - 4) + digits.substring(digits.length - 4)
    }

    // ============================ legacy Suica ============================

    class HistoryRecord(val balance: Int, val year: Int, val month: Int, val day: Int) {
        val date: LocalDate?
            get() = if (month in 1..12 && day in 1..31) runCatching { LocalDate.of(year, month, day) }.getOrNull() else null
    }

    /** One 16-byte history block (Suica layout as used by osp-kue-reader). Empty blocks give null. */
    fun decodeSuicaHistory(block: ByteArray): HistoryRecord? {
        if (block.size < 16 || block.all { it == 0.toByte() }) return null
        val balance = u(block[10]) or (u(block[11]) shl 8)
        val dateRaw = (u(block[4]) shl 8) or u(block[5])
        return HistoryRecord(balance, (dateRaw shr 9) + 2000, (dateRaw shr 5) and 0x0F, dateRaw and 0x1F)
    }

    /** Suica-style attribute block: balance in bytes 11-12, little endian. */
    fun decodeSuicaAttributeBalance(block: ByteArray): Int? {
        if (block.size < 16 || block.all { it == 0.toByte() }) return null
        return u(block[11]) or (u(block[12]) shl 8)
    }

    /**
     * Legacy scan from Suica-style history blocks (newest first). Ride amounts come from balance differences between
     * consecutive blocks: negative = paid, positive = top-up. Dates have day precision (00:00 Jakarta).
     */
    fun suicaScan(blocks: List<ByteArray>, nowMillis: Long): CardScan? {
        val records = blocks.mapNotNull { decodeSuicaHistory(it) }
        val first = records.firstOrNull() ?: return null
        if (first.balance > MAX_PLAUSIBLE_BALANCE) return null
        val trips = ArrayList<CardTrip>()
        for (i in 0 until records.size - 1) {
            val diff = records[i].balance - records[i + 1].balance
            val date = records[i].date ?: continue
            if (diff == 0) continue
            trips += CardTrip(Jakarta.startOfDayMillis(date), diff, null)
        }
        return CardScan(CardType.KMT, first.balance, nowMillis, trips)
    }
}

internal fun ByteArray.hex(): String = joinToString("") { "%02X".format(it.toInt() and 0xFF) }
