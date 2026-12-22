/*
 * FeliCa (JIS X 6319-4) frames for DoWidget's read-only KMT reader.
 *
 * The KMT history layout (service 0x090F, balance in bytes 10-11 little endian, date in bytes 4-5) is ported from
 * osp-kue-reader, FelicaParser.kt:
 *   Copyright 2026 Akmal (@muhakmal) and contributors.
 *   Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance
 *   with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 *   Unless required by applicable law or agreed to in writing, software distributed under the License is distributed
 *   on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * Changes: rewritten as pure functions, block-by-block fallback, ride amounts from balance differences,
 * extra read-only discovery commands (Request System Code, Search Service Code) for the dump.
 * Only read commands are built here: Polling 0x00, Read Without Encryption 0x06, Search Service Code 0x0A,
 * Request System Code 0x0C. Nothing ever writes to a card.
 */
package app.dowidget.data.nfc

import app.dowidget.data.CardScan
import app.dowidget.data.CardTrip
import app.dowidget.data.CardType
import app.dowidget.data.internal.Jakarta
import java.time.LocalDate

internal object Felica {
    const val SERVICE_HISTORY = 0x090F     // cyclic, read-only, no key (Suica-style history, used by KMT)
    const val SERVICE_ATTRIBUTE = 0x008B   // random, read-only, no key (Suica-style card attribute)
    const val MAX_PLAUSIBLE_BALANCE = 2_000_000

    /** Services tried in the dump when the card does not answer Search Service Code. */
    val GUESS_SERVICES = listOf(0x090F, 0x008B, 0x108F, 0x10CB, 0x184B, 0x000B, 0x100B, 0x0009)

    private fun b(v: Int): Byte = v.toByte()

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
    }

    /** [len][0x07][IDm 8][status1][status2][n][16*n] */
    fun parseRead(resp: ByteArray?): ReadResult? {
        if (resp == null || resp.size < 12 || resp[1] != 0x07.toByte()) return null
        val s1 = resp[10].toInt() and 0xFF
        val s2 = resp[11].toInt() and 0xFF
        if (s1 != 0 || s2 != 0 || resp.size < 13) return ReadResult(s1, s2, emptyList())
        val n = resp[12].toInt() and 0xFF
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
        val n = resp[10].toInt() and 0xFF
        return (0 until n).mapNotNull { i ->
            val o = 11 + i * 2
            if (o + 1 < resp.size) ((resp[o].toInt() and 0xFF) shl 8) or (resp[o + 1].toInt() and 0xFF) else null
        }
    }

    class Node(val code: Int, val isArea: Boolean, val endCode: Int?)

    /** Search Service Code response [len][0x0B][IDm 8][code LE (2) | area code LE + end LE (4)]. Null at the end (FFFF). */
    fun parseSearchService(resp: ByteArray?): Node? {
        if (resp == null || resp.size < 12 || resp[1] != 0x0B.toByte()) return null
        val code = (resp[10].toInt() and 0xFF) or ((resp[11].toInt() and 0xFF) shl 8)
        if (code == 0xFFFF) return null
        return if (resp.size >= 14) {
            val end = (resp[12].toInt() and 0xFF) or ((resp[13].toInt() and 0xFF) shl 8)
            Node(code, true, end)
        } else {
            Node(code, false, null)
        }
    }

    /** Bit 0 set = no key needed (Read Without Encryption allowed). */
    fun isReadableWithoutKey(serviceCode: Int): Boolean = serviceCode and 0x01 == 1

    class HistoryRecord(val balance: Int, val year: Int, val month: Int, val day: Int) {
        val date: LocalDate?
            get() = if (month in 1..12 && day in 1..31) runCatching { LocalDate.of(year, month, day) }.getOrNull() else null
    }

    /** One 16-byte history block (Suica layout as used by osp-kue-reader). Empty blocks give null. */
    fun decodeHistory(block: ByteArray): HistoryRecord? {
        if (block.size < 16 || block.all { it == 0.toByte() }) return null
        val balance = (block[10].toInt() and 0xFF) or ((block[11].toInt() and 0xFF) shl 8)
        val dateRaw = ((block[4].toInt() and 0xFF) shl 8) or (block[5].toInt() and 0xFF)
        return HistoryRecord(balance, (dateRaw shr 9) + 2000, (dateRaw shr 5) and 0x0F, dateRaw and 0x1F)
    }

    /** Suica-style attribute block: balance in bytes 11-12, little endian. */
    fun decodeAttributeBalance(block: ByteArray): Int? {
        if (block.size < 16 || block.all { it == 0.toByte() }) return null
        return (block[11].toInt() and 0xFF) or ((block[12].toInt() and 0xFF) shl 8)
    }

    /**
     * KMT scan from history blocks (newest first). Ride amounts come from balance differences between consecutive
     * blocks: negative = paid, positive = top-up. Dates have day precision (00:00 Jakarta).
     */
    fun kmtScan(blocks: List<ByteArray>, nowMillis: Long): CardScan? {
        val records = blocks.mapNotNull { decodeHistory(it) }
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
