/*
 * Read-only balance and history readers for Indonesian bank e-money cards (IsoDep / ISO 14443-4 APDUs).
 *
 * Ported from osp-kue-reader (MandiriParser.kt, BrizziParser.kt, TapCashParser.kt, FlazzParser.kt):
 *   Copyright 2026 Akmal (@muhakmal) and contributors.
 *   Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance
 *   with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 *   Unless required by applicable law or agreed to in writing, software distributed under the License is distributed
 *   on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * Changes: no Android types (testable), java.time dates, amounts signed (negative = paid, positive = top-up),
 * JakCard left out, Flazz history left out (it needs a proprietary command we could not verify as read-only).
 * Every command here is a SELECT, READ RECORD/BINARY or a purse/value read; nothing writes to a card.
 */
package app.dowidget.data.nfc

import app.dowidget.data.CardTrip
import app.dowidget.data.CardType
import app.dowidget.data.internal.Jakarta
import java.time.LocalDateTime

internal fun interface Apdu {
    fun transceive(command: ByteArray): ByteArray
}

internal sealed interface BankRead {
    class Ok(val type: CardType, val balance: Int, val history: List<CardTrip>) : BankRead
    class Protected(val type: CardType) : BankRead      // e.g. Flazz Gen 1: balance is not readable by phones
    object NotRecognized : BankRead
}

internal object BankCards {
    private const val MAX_PLAUSIBLE_BALANCE = 20_000_000L

    fun ByteArray.isSuccess() = size >= 2 && this[size - 2] == 0x90.toByte() && this[size - 1] == 0x00.toByte()
    fun ByteArray.isDesfireSuccess() = size >= 2 && this[size - 2] == 0x91.toByte() && this[size - 1] == 0x00.toByte()
    fun ByteArray.hasStatus(sw1: Int, sw2: Int) = size >= 2 && this[size - 2] == sw1.toByte() && this[size - 1] == sw2.toByte()
    fun ByteArray.payload(): ByteArray = if (size >= 2) copyOfRange(0, size - 2) else ByteArray(0)

    private fun u(b: Byte) = b.toInt() and 0xFF
    private fun be32(a: ByteArray, o: Int): Long =
        (u(a[o]).toLong() shl 24) or (u(a[o + 1]).toLong() shl 16) or (u(a[o + 2]).toLong() shl 8) or u(a[o + 3]).toLong()
    private fun le32(a: ByteArray, o: Int): Long =
        (u(a[o + 3]).toLong() shl 24) or (u(a[o + 2]).toLong() shl 16) or (u(a[o + 1]).toLong() shl 8) or u(a[o]).toLong()

    /** Logged transceive: every command and answer goes to [log] (used by the dump). */
    private class Logged(private val apdu: Apdu, private val log: StringBuilder?) {
        fun tx(cmd: ByteArray): ByteArray {
            val r = apdu.transceive(cmd)
            log?.append("> ")?.append(cmd.hex())?.append("\n< ")?.append(r.hex())?.append('\n')
            return r
        }
    }

    private fun select(t: Logged, aid: ByteArray): Boolean {
        val cmd = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)
        return try { t.tx(cmd).isSuccess() } catch (e: java.io.IOException) { throw e } catch (e: Exception) { false }
    }

    private fun plausible(balance: Long?): Int? =
        balance?.takeIf { it in 0..MAX_PLAUSIBLE_BALANCE }?.toInt()

    private fun jakartaMillis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int): Long? = try {
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(Jakarta.zone).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }

    /** Tries each card family in osp-kue-reader's order. IOExceptions (card moved away) propagate. */
    fun read(apdu: Apdu, log: StringBuilder? = null): BankRead {
        val t = Logged(apdu, log)
        mandiri(t, log)?.let { return it }
        tapCash(t, log)?.let { return it }
        brizzi(t, log)?.let { return it }
        flazz(t, log)?.let { return it }
        return BankRead.NotRecognized
    }

    // ---- Mandiri e-money ----
    private val MANDIRI_AID = byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x18, 0x30, 0x00, 0x01)
    private val MANDIRI_FALLBACK_AID = byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01)

    private fun mandiri(t: Logged, log: StringBuilder?): BankRead? {
        if (!select(t, MANDIRI_AID) && !select(t, MANDIRI_FALLBACK_AID)) return null
        log?.append("Mandiri e-money\n")
        var balance: Long? = null
        val r1 = t.tx(byteArrayOf(0x00, 0xB2.toByte(), 0x01, 0x04, 0x00))
        if (r1.isSuccess() && r1.payload().size >= 16) {
            balance = be32(r1, 12)
        } else {
            val r2 = t.tx(byteArrayOf(0x00, 0xB5.toByte(), 0x00, 0x00, 0x0A))
            if (r2.isSuccess() && r2.payload().size >= 4) balance = le32(r2, 0)
        }
        val bal = plausible(balance) ?: return BankRead.Protected(CardType.EMONEY)
        return BankRead.Ok(CardType.EMONEY, bal, runCatchingIo { mandiriHistory(t) } ?: emptyList())
    }

    private fun mandiriHistory(t: Logged): List<CardTrip> {
        val sb = StringBuilder()
        for (i in 0 until 32) {
            val r = t.tx(byteArrayOf(0x00, 0xD1.toByte(), i.toByte(), 0x00, 0x00))
            if (!r.isSuccess()) break
            val data = r.payload()
            if (data.all { it == 0.toByte() }) break
            sb.append(data.hex())
        }
        val out = ArrayList<CardTrip>()
        val s = sb.toString()
        if (s.isNotEmpty() && s.length % 48 == 0) {
            for (j in s.indices step 48) {
                val rec = s.substring(j, j + 48)
                val at = mandiriDate(rec.substring(0, 6), rec.substring(6, 12)) ?: continue
                val typeInt = rec.substring(28, 32).toIntOrNull() ?: 0
                val amount = rec.substring(32, 40).chunked(2).reversed().joinToString("").toLongOrNull(16) ?: 0L
                if (amount <= 0) continue
                val term = asciiOrNull(rec.substring(14, 28))
                out += CardTrip(at, if (typeInt == 100) amount.toInt() else -amount.toInt(), term)
            }
        }
        return out.distinctBy { it.atMillis to it.amountRupiah }
    }

    /** dd MM yy and HH mm ss written as decimal digits in the hex string. */
    private fun mandiriDate(d: String, tm: String): Long? {
        val day = d.substring(0, 2).toIntOrNull() ?: return null
        val mo = d.substring(2, 4).toIntOrNull() ?: return null
        val y = d.substring(4, 6).toIntOrNull()?.plus(2000) ?: return null
        val h = tm.substring(0, 2).toIntOrNull() ?: return null
        val mi = tm.substring(2, 4).toIntOrNull() ?: return null
        val se = tm.substring(4, 6).toIntOrNull() ?: return null
        return jakartaMillis(y, mo, day, h, mi, se)
    }

    private fun asciiOrNull(hexStr: String): String? = try {
        val bytes = hexStr.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        String(bytes, Charsets.US_ASCII).replace(Regex("[^\\x20-\\x7E]"), "").trim().takeIf { it.length >= 3 }
    } catch (e: Exception) {
        null
    }

    // ---- BNI TapCash ----
    private val TAPCASH_AID = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66)

    private fun tapCash(t: Logged, log: StringBuilder?): BankRead? {
        if (!select(t, TAPCASH_AID)) return null
        log?.append("BNI TapCash\n")
        val r = t.tx(byteArrayOf(0x90.toByte(), 0x32, 0x03, 0x00, 0x00))
        val balance = if (r.isSuccess() && r.size >= 5) {
            ((u(r[2]).toLong() shl 16) or (u(r[3]).toLong() shl 8) or u(r[4]).toLong())
        } else {
            null
        }
        val bal = plausible(balance) ?: return BankRead.Protected(CardType.TAPCASH)
        val history = runCatchingIo {
            val out = ArrayList<CardTrip>()
            for (i in 1..10) {
                val rr = t.tx(byteArrayOf(0x90.toByte(), 0x32, 0x01, 0x00, 0x01, i.toByte(), 0x00))
                if (!rr.isSuccess() || rr.size < 18) break
                tapCashRecord(rr.copyOfRange(0, 16))?.let { out += it }
            }
            out.distinctBy { it.atMillis to it.amountRupiah }
        } ?: emptyList()
        return BankRead.Ok(CardType.TAPCASH, bal, history)
    }

    /** type(1) amount(3, BE) seconds since 1995-01-01 00:00 WIB (4, BE) terminal(6). */
    fun tapCashRecord(rec: ByteArray): CardTrip? {
        if (rec.size < 8) return null
        val type = u(rec[0])
        val amount = (u(rec[1]) shl 16) or (u(rec[2]) shl 8) or u(rec[3])
        val secs = be32(rec, 4)
        val epoch1995 = LocalDateTime.of(1995, 1, 1, 0, 0).atZone(Jakarta.zone).toInstant().toEpochMilli()
        val isTopUp = type == 0x03 || type == 0x04
        if (amount <= 0) return null
        return CardTrip(epoch1995 + secs * 1000L, if (isTopUp) amount else -amount, null)
    }

    // ---- BRI BRIZZI (DESFire) ----
    private fun brizzi(t: Logged, log: StringBuilder?): BankRead? {
        val sel = t.tx(byteArrayOf(0x90.toByte(), 0x5A, 0x00, 0x00, 0x03, 0x01, 0x00, 0x00, 0x00))
        if (!sel.isDesfireSuccess() && !sel.isSuccess()) return null
        val r = t.tx(byteArrayOf(0x90.toByte(), 0x6C, 0x00, 0x00, 0x01, 0x00, 0x00))
        if (!r.isDesfireSuccess() || r.payload().size < 4) return null
        log?.append("BRI BRIZZI\n")
        val bal = plausible(le32(r, 0)) ?: return BankRead.Protected(CardType.BRIZZI)
        val history = runCatchingIo {
            val sb = StringBuilder()
            val start = t.tx(byteArrayOf(0x90.toByte(), 0xBB.toByte(), 0x00, 0x00, 0x07, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
            if (start.isDesfireSuccess() || start.hasStatus(0x91, 0xAF)) {
                sb.append(start.payload().hex())
                var more = start.hasStatus(0x91, 0xAF)
                var guard = 0
                while (more && guard++ < 32) {
                    val n = t.tx(byteArrayOf(0x90.toByte(), 0xAF.toByte(), 0x00, 0x00, 0x00))
                    if (n.size >= 2 && n[n.size - 2] == 0x91.toByte()) {
                        more = n.hasStatus(0x91, 0xAF)
                        sb.append(n.payload().hex())
                    } else {
                        break
                    }
                }
            }
            brizziRecords(sb.toString())
        } ?: emptyList()
        return BankRead.Ok(CardType.BRIZZI, bal, history)
    }

    /** 32-byte records: time HHmmss (hex values) at 32..38, date ddMMyy at 38..44, type at 44, amount LE at 46..52. */
    fun brizziRecords(raw: String): List<CardTrip> {
        if (raw.isEmpty() || raw.length % 64 != 0) return emptyList()
        val out = ArrayList<CardTrip>()
        for (i in raw.indices step 64) {
            val rec = raw.substring(i, i + 64)
            val tm = rec.substring(32, 38)
            val d = rec.substring(38, 44)
            val type = rec.substring(44, 46)
            val amount = rec.substring(46, 52).chunked(2).reversed().joinToString("").toLongOrNull(16) ?: 0L
            val at = try {
                jakartaMillis(
                    d.substring(4, 6).toInt(16) + 2000, d.substring(2, 4).toInt(16), d.substring(0, 2).toInt(16),
                    tm.substring(0, 2).toInt(16), tm.substring(2, 4).toInt(16), tm.substring(4, 6).toInt(16),
                )
            } catch (e: NumberFormatException) {
                null
            } ?: continue
            if (amount <= 0) continue
            val topUp = type.equals("EC", true) || type.equals("ED", true)
            out += CardTrip(at, if (topUp) amount.toInt() else -amount.toInt(), null)
        }
        return out
    }

    // ---- BCA Flazz ----
    private val FLAZZ_GEN2_AID = byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x18, 0x0F, 0x00, 0x00, 0x01, 0x80.toByte(), 0x01)
    private val FLAZZ_GEN1_AID = byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x03, 0x86.toByte(), 0x98.toByte(), 0x07, 0x01)

    private fun flazz(t: Logged, log: StringBuilder?): BankRead? {
        if (select(t, FLAZZ_GEN2_AID)) {
            log?.append("BCA Flazz (applet 0200)\n")
            val f = t.tx(byteArrayOf(0x00, 0xA4.toByte(), 0x01, 0x00, 0x02, 0x02, 0x00))
            if (f.isSuccess()) {
                val bin = t.tx(byteArrayOf(0x00, 0xB0.toByte(), 0x81.toByte(), 0x00, 0x8E.toByte()))
                if (bin.isSuccess()) {
                    val r = t.tx(byteArrayOf(0x80.toByte(), 0x32, 0x00, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00))
                    if (r.size >= 5) {
                        val bal = plausible((u(r[1]).toLong() shl 16) or (u(r[2]).toLong() shl 8) or u(r[3]).toLong())
                        val gen2 = bin.size > 4 && bin[3] == 0x00.toByte()
                        if (bal != null && gen2) return BankRead.Ok(CardType.FLAZZ, bal, emptyList())
                    }
                }
            }
            return BankRead.Protected(CardType.FLAZZ)
        }
        if (select(t, FLAZZ_GEN1_AID)) {
            log?.append("BCA Flazz Gen 1 (balance protected)\n")
            return BankRead.Protected(CardType.FLAZZ)
        }
        return null
    }

    /** History is a bonus: a failing history read keeps the balance, but a lost card still aborts. */
    private inline fun <T> runCatchingIo(block: () -> T): T? = try {
        block()
    } catch (e: java.io.IOException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
