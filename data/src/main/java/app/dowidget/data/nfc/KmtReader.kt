/*
 * KMT (KAI Commuter FeliCa) read flow, kept free of android.* so it runs in plain JVM unit tests with a fake link.
 * Read-only: Polling, Read Without Encryption. Nothing ever writes to a card.
 */
package app.dowidget.data.nfc

import app.dowidget.data.CardScan
import app.dowidget.data.internal.Jakarta
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeFormatter

/** One FeliCa command/response exchange (NfcF.transceive on a device, a fake in tests). Throws IOException when lost. */
internal fun interface FelicaLink {
    @Throws(IOException::class)
    fun transceive(command: ByteArray): ByteArray
}

/** Blocks read from one service. [serviceMissing]: the card answered "service not found" (status 01 A6). */
internal class BlockRead(val blocks: List<ByteArray>, val serviceMissing: Boolean)

internal sealed interface KmtOutcome {
    data class Ok(val scan: CardScan) : KmtOutcome
    /** No KMT purse (service 0x1017 missing) and no legacy Suica-style data either. */
    data object NotKmt : KmtOutcome
    /** The purse answered but its value makes no sense. */
    data object Unreadable : KmtOutcome
}

internal object KmtReader {
    /** Blocks per Read Without Encryption: 13 + 12 * 16 = 205 bytes, under the usual 255-byte FeliCa limit. */
    const val CHUNK = 12
    /** History records asked for (the card keeps fewer; reading stops at the first missing block). */
    const val HISTORY_MAX = 20
    private const val LEGACY_HISTORY_MAX = 10

    fun tx(link: FelicaLink, cmd: ByteArray, log: StringBuilder?): ByteArray {
        log?.append("> ")?.append(cmd.hex())?.append('\n')
        val r = link.transceive(cmd)
        log?.append("< ")?.append(r.hex())?.append('\n')
        return r
    }

    /** IDm of [systemCode] by Polling, or null when the card does not answer for that system. */
    fun pollIdm(link: FelicaLink, systemCode: Int, log: StringBuilder? = null): ByteArray? = try {
        Felica.parsePollingIdm(tx(link, Felica.polling(systemCode), log))
    } catch (e: IOException) {
        log?.append("(no answer)\n")
        null
    }

    /**
     * Reads blocks 0 until [max] of [service]. Asks [CHUNK] blocks per command first; when a command is refused
     * (non-zero status, e.g. 02 A8 on the KMT purse) or gets no answer, that range is read one block per command,
     * stopping at the first block that is not there (e.g. status 01 A8).
     * An IOException before any block was read is thrown (the card left); after that, the blocks so far are kept.
     */
    fun readBlocks(link: FelicaLink, idm: ByteArray, service: Int, max: Int, log: StringBuilder? = null): BlockRead {
        val out = ArrayList<ByteArray>()
        var start = 0
        while (start < max) {
            val end = minOf(start + CHUNK, max)
            val count = end - start
            var multi: Felica.ReadResult? = null
            var multiFailed = false
            try {
                multi = Felica.parseRead(tx(link, Felica.readWithoutEncryption(idm, service, (start until end).toList()), log))
            } catch (e: IOException) {
                if (count == 1) {
                    if (out.isEmpty()) throw e
                    return BlockRead(out, false)
                }
                multiFailed = true
            }
            if (multi != null && multi.ok && multi.blocks.isNotEmpty()) {
                out += multi.blocks
                if (multi.blocks.size < count) return BlockRead(out, false)
                start = end
                continue
            }
            if (multi != null && multi.serviceMissing && out.isEmpty()) return BlockRead(out, true)
            if (count == 1 && !multiFailed) {
                // A one-block command was refused: that block is not there.
                return BlockRead(out, false)
            }
            // Multi-block refused or unanswered: one block per command.
            for (i in start until end) {
                val r = try {
                    Felica.parseRead(tx(link, Felica.readWithoutEncryption(idm, service, listOf(i)), log))
                } catch (e: IOException) {
                    if (out.isEmpty()) throw e
                    return BlockRead(out, false)
                }
                if (r == null || !r.ok || r.blocks.isEmpty()) {
                    return BlockRead(out, out.isEmpty() && r?.serviceMissing == true)
                }
                out += r.blocks[0]
            }
            start = end
        }
        return BlockRead(out, false)
    }

    /**
     * Full KMT read: poll system 0x90B7 (fallback: the tag's IDm), purse 0x1017 block 0, history 0x200F.
     * Rp0 is a valid balance. Falls back to the legacy Suica-style layout only when service 0x1017 is absent.
     * IOException from the purse read is thrown (card moved); a lost history keeps the balance.
     */
    fun read(link: FelicaLink, tagIdm: ByteArray, nowMillis: Long, log: StringBuilder? = null): KmtOutcome {
        val idm = pollIdm(link, Felica.SYSTEM_KMT, log) ?: tagIdm
        val purseRead = readBlocks(link, idm, Felica.SERVICE_KMT_PURSE, 1, log)
        val purseBlock = purseRead.blocks.firstOrNull()
        if (purseBlock != null) {
            val purse = Felica.decodeKmtPurse(purseBlock) ?: return KmtOutcome.Unreadable
            val history = try {
                readBlocks(link, idm, Felica.SERVICE_KMT_HISTORY, HISTORY_MAX, log).blocks
            } catch (e: IOException) {
                emptyList()
            }
            return KmtOutcome.Ok(Felica.kmtScan(purse, history, nowMillis))
        }
        // Service 0x1017 absent: legacy Suica-style layout.
        val legacy = try {
            readBlocks(link, idm, Felica.SERVICE_SUICA_HISTORY, LEGACY_HISTORY_MAX, log).blocks
        } catch (e: IOException) {
            emptyList()
        }
        Felica.suicaScan(legacy, nowMillis)?.let { return KmtOutcome.Ok(it) }
        val attr = try {
            readBlocks(link, idm, Felica.SERVICE_SUICA_ATTRIBUTE, 1, log).blocks.firstOrNull()
        } catch (e: IOException) {
            null
        }
        val bal = attr?.let { Felica.decodeSuicaAttributeBalance(it) }
        if (bal != null && bal <= Felica.MAX_PLAUSIBLE_BALANCE) {
            return KmtOutcome.Ok(CardScan(app.dowidget.data.CardType.KMT, bal, nowMillis, emptyList()))
        }
        return KmtOutcome.NotKmt
    }

    // ------------------------------- dump -------------------------------

    private val dumpTime: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private fun time(millis: Long): String = Instant.ofEpochMilli(millis).atZone(Jakarta.zone).format(dumpTime)

    private fun signedRp(v: Int): String = (if (v >= 0) "+" else "-") + "Rp" + kotlin.math.abs(v)

    /**
     * Reads one service for the dump and prints its blocks and what they mean. The card number service (0x300B)
     * never prints frames or hex: only its last 4 digits.
     */
    fun dumpService(link: FelicaLink, idm: ByteArray, service: Int, sb: StringBuilder, state: DumpState) {
        sb.append("\n# Read %04X".format(service))
        val max = when (service) {
            Felica.SERVICE_KMT_HISTORY -> HISTORY_MAX
            Felica.SERVICE_KMT_PURSE, Felica.SERVICE_KMT_CARD_NO -> 4
            else -> CHUNK
        }
        if (service == Felica.SERVICE_KMT_CARD_NO) {
            sb.append(" (nomor kartu, frame disembunyikan)\n")
            val r = try {
                readBlocks(link, idm, service, max, null)
            } catch (e: IOException) {
                sb.append("(no answer)\n"); return
            }
            sb.append("blocks: ").append(r.blocks.size).append('\n')
            val masked = r.blocks.firstOrNull()?.let { Felica.maskedCardNumber(it) }
            sb.append("  nomor kartu: ").append(masked ?: "-").append('\n')
            return
        }
        sb.append('\n')
        val r = try {
            readBlocks(link, idm, service, max, sb)
        } catch (e: IOException) {
            sb.append("(no answer)\n"); return
        }
        if (r.serviceMissing) {
            sb.append("blocks: 0 (service tidak ada)\n"); return
        }
        sb.append("blocks: ").append(r.blocks.size).append('\n')
        r.blocks.forEachIndexed { i, blk -> sb.append("  [%02d] ".format(i)).append(blk.hex()).append('\n') }
        when (service) {
            Felica.SERVICE_KMT_PURSE -> {
                val p = r.blocks.firstOrNull()?.let { Felica.decodeKmtPurse(it) }
                if (p == null) {
                    sb.append("  decode: saldo tidak masuk akal\n")
                } else {
                    sb.append("  decode: saldo Rp").append(p.balance)
                        .append(", transaksi terakhir Rp").append(p.lastAmount)
                        .append(", jumlah transaksi ").append(p.count).append('\n')
                }
            }
            Felica.SERVICE_KMT_HISTORY -> {
                val recs = Felica.kmtRecords(r.blocks)
                sb.append("  decode (waktu WIB, nominal, gate, urutan, saldo setelahnya*):\n")
                val purse = state.purseBalance
                val running = purse?.let { Felica.runningBalances(it, recs) }
                recs.forEachIndexed { i, rec ->
                    sb.append("   ").append(time(rec.atMillis)).append("  ")
                        .append(signedRp(rec.signed)).append(if (rec.isTopUp) " isi" else " jalan")
                        .append("  gate %04X  #%d".format(rec.gate, rec.sequence))
                    if (running != null) sb.append("  Rp").append(running[i])
                    sb.append('\n')
                }
                if (running == null) sb.append("  (*saldo setelahnya butuh purse 1017 dibaca dulu)\n")
            }
            Felica.SERVICE_SUICA_HISTORY -> {
                if (r.blocks.isNotEmpty()) {
                    sb.append("  decode legacy (bal = bytes 10-11 LE, date = bytes 4-5):\n")
                    r.blocks.mapNotNull { Felica.decodeSuicaHistory(it) }.forEach { h ->
                        sb.append("   Rp").append(h.balance).append("  ").append(h.year).append('-')
                            .append(h.month).append('-').append(h.day).append('\n')
                    }
                }
            }
        }
        if (service == Felica.SERVICE_KMT_PURSE) {
            state.purseBalance = r.blocks.firstOrNull()?.let { Felica.decodeKmtPurse(it) }?.balance
        }
    }

    /** What one dump has seen so far: the purse balance feeds the running balance column of 0x200F. */
    class DumpState {
        var purseBalance: Int? = null
    }
}
