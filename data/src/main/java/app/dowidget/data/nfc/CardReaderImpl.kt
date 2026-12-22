/*
 * Read-only NFC card reader for DoWidget. KMT = Sony FeliCa (NfcF); bank cards = IsoDep APDUs.
 * Reading logic ported from osp-kue-reader, Copyright 2026 Akmal (@muhakmal) and contributors,
 * Apache License 2.0 (http://www.apache.org/licenses/LICENSE-2.0). See data/NOTICE.
 */
package app.dowidget.data.nfc

import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.IsoDep
import android.nfc.tech.NfcF
import app.dowidget.data.CardReadResult
import app.dowidget.data.CardReader
import app.dowidget.data.CardScan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import java.io.IOException

internal class CardReaderImpl(private val clock: () -> Long) : CardReader {

    override suspend fun read(tag: Tag): CardReadResult = try {
        withTimeout(TOTAL_TIMEOUT_MS) { runInterruptible(Dispatchers.IO) { readBlocking(tag) } }
    } catch (e: TimeoutCancellationException) {
        CardReadResult.Failed(MSG_MOVED)
    }

    override suspend fun dump(tag: Tag): String = try {
        withTimeout(DUMP_TIMEOUT_MS) { runInterruptible(Dispatchers.IO) { dumpBlocking(tag) } }
    } catch (e: TimeoutCancellationException) {
        "Dump kelamaan (lebih dari ${DUMP_TIMEOUT_MS / 1000} detik). Tempel lagi dan tahan."
    }

    // ---------------- read ----------------

    private fun readBlocking(tag: Tag): CardReadResult {
        val techs = tag.techList.toSet()
        return try {
            when {
                NFC_F in techs -> readFelica(tag)
                ISO_DEP in techs -> readIsoDep(tag)
                else -> CardReadResult.Unsupported(MSG_UNSUPPORTED)
            }
        } catch (e: TagLostException) {
            CardReadResult.Failed(MSG_MOVED)
        } catch (e: IOException) {
            CardReadResult.Failed(MSG_MOVED)
        } catch (e: SecurityException) {
            CardReadResult.Failed(MSG_MOVED)   // tag out of date: the card left the field
        } catch (e: Exception) {
            CardReadResult.Failed("Gagal baca kartu. Coba tempel lagi.")
        }
    }

    private fun readFelica(tag: Tag): CardReadResult {
        val f = NfcF.get(tag) ?: return CardReadResult.Unsupported(MSG_UNSUPPORTED)
        try {
            f.connect()
            f.timeout = FELICA_TIMEOUT_MS
            val idm = tag.id
            val history = readService(f, idm, Felica.SERVICE_HISTORY, 10)
            val scan = Felica.kmtScan(history, clock())
            if (scan != null) return CardReadResult.Ok(scan)
            val attr = readService(f, idm, Felica.SERVICE_ATTRIBUTE, 1).firstOrNull()
            val bal = attr?.let { Felica.decodeAttributeBalance(it) }
            if (bal != null && bal <= Felica.MAX_PLAUSIBLE_BALANCE) {
                return CardReadResult.Ok(CardScan(app.dowidget.data.CardType.KMT, bal, clock(), emptyList()))
            }
            return CardReadResult.Failed("Saldo KMT belum kebaca. Coba Dump kartu buat cek isinya.")
        } finally {
            try { f.close() } catch (e: Exception) { }
        }
    }

    /** Reads [count] blocks at once, falling back to one block per command (some cards limit blocks per read). */
    private fun readService(f: NfcF, idm: ByteArray, service: Int, count: Int, log: StringBuilder? = null): List<ByteArray> {
        try {
            val r = Felica.parseRead(tx(f, Felica.readWithoutEncryption(idm, service, (0 until count).toList()), log))
            if (r != null && r.ok && r.blocks.isNotEmpty()) return r.blocks
        } catch (e: TagLostException) {
            throw e
        } catch (e: IOException) {
            // no answer to a multi-block read: try block by block
        }
        val out = ArrayList<ByteArray>()
        for (i in 0 until count) {
            val r = try {
                Felica.parseRead(tx(f, Felica.readWithoutEncryption(idm, service, listOf(i)), log))
            } catch (e: TagLostException) {
                throw e
            } catch (e: IOException) {
                null
            }
            if (r == null || !r.ok || r.blocks.isEmpty()) break
            out += r.blocks[0]
        }
        return out
    }

    private fun tx(f: NfcF, cmd: ByteArray, log: StringBuilder?): ByteArray {
        log?.append("> ")?.append(cmd.hex())?.append('\n')
        val r = f.transceive(cmd)
        log?.append("< ")?.append(r.hex())?.append('\n')
        return r
    }

    private fun readIsoDep(tag: Tag): CardReadResult {
        val iso = IsoDep.get(tag) ?: return CardReadResult.Unsupported(MSG_UNSUPPORTED)
        try {
            iso.connect()
            iso.timeout = ISO_TIMEOUT_MS
            return when (val r = BankCards.read(Apdu { iso.transceive(it) })) {
                is BankRead.Ok -> CardReadResult.Ok(CardScan(r.type, r.balance, clock(), r.history))
                is BankRead.Protected -> CardReadResult.Unsupported(MSG_UNSUPPORTED)
                BankRead.NotRecognized -> CardReadResult.Unsupported(MSG_UNSUPPORTED)
            }
        } finally {
            try { iso.close() } catch (e: Exception) { }
        }
    }

    // ---------------- dump ----------------

    private fun dumpBlocking(tag: Tag): String {
        val sb = StringBuilder()
        sb.append("DoWidget card dump (read-only)\n")
        sb.append("UID/IDm: ").append(tag.id.hex()).append('\n')
        sb.append("Tech: ").append(tag.techList.joinToString { it.substringAfterLast('.') }).append('\n')
        try {
            val techs = tag.techList.toSet()
            when {
                NFC_F in techs -> dumpFelica(tag, sb)
                ISO_DEP in techs -> dumpIsoDep(tag, sb)
                else -> sb.append("Bukan FeliCa/IsoDep: HP nggak bisa baca saldonya.\n")
            }
        } catch (e: Exception) {
            sb.append("\nBerhenti: ").append(e.javaClass.simpleName).append(' ').append(e.message ?: "").append('\n')
        }
        return sb.toString()
    }

    private fun dumpFelica(tag: Tag, sb: StringBuilder) {
        val f = NfcF.get(tag) ?: run { sb.append("NfcF tidak tersedia\n"); return }
        try {
            f.connect()
            f.timeout = FELICA_TIMEOUT_MS
            val idm = tag.id
            sb.append("PMm: ").append(f.manufacturer.hex()).append('\n')
            sb.append("System code (poll): ").append(f.systemCode.hex()).append('\n')
            sb.append("Max transceive: ").append(f.maxTransceiveLength).append('\n')

            sb.append("\n# Request System Code\n")
            val systems = try {
                Felica.parseSystemCodes(tx(f, Felica.requestSystemCode(idm), sb))
            } catch (e: IOException) {
                sb.append("(no answer)\n"); emptyList()
            }
            sb.append("Systems: ").append(systems.joinToString { "%04X".format(it) }.ifEmpty { "-" }).append('\n')

            val targets = LinkedHashMap<Int, ByteArray>()
            for (sys in systems) {
                val sysIdm = try {
                    sb.append("\n# Polling %04X\n".format(sys))
                    Felica.parsePollingIdm(tx(f, Felica.polling(sys), sb))
                } catch (e: IOException) {
                    sb.append("(no answer)\n"); null
                }
                if (sysIdm != null) targets[sys] = sysIdm
            }
            if (targets.isEmpty()) targets[-1] = idm

            for ((sys, sysIdm) in targets) {
                sb.append("\n## System ").append(if (sys < 0) "primary" else "%04X".format(sys))
                    .append(" IDm ").append(sysIdm.hex()).append('\n')
                val found = ArrayList<Int>()
                sb.append("# Search Service Code\n")
                for (index in 0 until 64) {
                    val node = try {
                        Felica.parseSearchService(f.transceive(Felica.searchServiceCode(sysIdm, index)))
                    } catch (e: IOException) {
                        sb.append("(stops at index ").append(index).append(")\n"); null
                    } ?: break
                    if (node.isArea) {
                        sb.append("area %04X..%04X\n".format(node.code, node.endCode ?: 0))
                    } else {
                        sb.append("service %04X%s\n".format(node.code, if (Felica.isReadableWithoutKey(node.code)) " (no key)" else " (key)"))
                        found += node.code
                    }
                }
                val toRead = (found.filter { Felica.isReadableWithoutKey(it) } + Felica.GUESS_SERVICES).distinct()
                for (svc in toRead) {
                    sb.append("\n# Read %04X\n".format(svc))
                    val blocks = readService(f, sysIdm, svc, 12, sb)
                    sb.append("blocks: ").append(blocks.size).append('\n')
                    blocks.forEachIndexed { i, blk -> sb.append("  [%02d] ".format(i)).append(blk.hex()).append('\n') }
                    if (svc == Felica.SERVICE_HISTORY && blocks.isNotEmpty()) {
                        sb.append("  decode (bal = bytes 10-11 LE, date = bytes 4-5):\n")
                        blocks.mapNotNull { Felica.decodeHistory(it) }.forEach { r ->
                            sb.append("   Rp").append(r.balance).append("  ").append(r.year).append('-')
                                .append(r.month).append('-').append(r.day).append('\n')
                        }
                    }
                }
            }
        } finally {
            try { f.close() } catch (e: Exception) { }
        }
    }

    private fun dumpIsoDep(tag: Tag, sb: StringBuilder) {
        val iso = IsoDep.get(tag) ?: run { sb.append("IsoDep tidak tersedia\n"); return }
        try {
            iso.connect()
            iso.timeout = ISO_TIMEOUT_MS
            iso.historicalBytes?.let { sb.append("Historical bytes: ").append(it.hex()).append('\n') }
            iso.hiLayerResponse?.let { sb.append("HiLayer: ").append(it.hex()).append('\n') }
            sb.append("\n# APDU\n")
            when (val r = BankCards.read(Apdu { iso.transceive(it) }, sb)) {
                is BankRead.Ok -> sb.append("\n=> ").append(r.type).append(" Rp").append(r.balance)
                    .append(", ").append(r.history.size).append(" transaksi\n")
                is BankRead.Protected -> sb.append("\n=> ").append(r.type).append(": saldo terkunci\n")
                BankRead.NotRecognized -> sb.append("\n=> kartu tidak dikenali\n")
            }
        } finally {
            try { iso.close() } catch (e: Exception) { }
        }
    }

    private companion object {
        const val NFC_F = "android.nfc.tech.NfcF"
        const val ISO_DEP = "android.nfc.tech.IsoDep"
        const val FELICA_TIMEOUT_MS = 1000
        const val ISO_TIMEOUT_MS = 5000
        const val TOTAL_TIMEOUT_MS = 15_000L
        const val DUMP_TIMEOUT_MS = 30_000L
        const val MSG_UNSUPPORTED = "Kartu ini nggak bisa dibaca HP"
        const val MSG_MOVED = "Kartunya kegeser. Tempel lagi, tahan sebentar."
    }
}
