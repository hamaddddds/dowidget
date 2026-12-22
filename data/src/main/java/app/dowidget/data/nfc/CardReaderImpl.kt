/*
 * Read-only NFC card reader for DoWidget. KMT = Sony FeliCa (NfcF, see KmtReader); bank cards = IsoDep APDUs.
 * Bank card reading ported from osp-kue-reader, Copyright 2026 Akmal (@muhakmal) and contributors,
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
            return when (val r = KmtReader.read(FelicaLink { f.transceive(it) }, tag.id, clock())) {
                is KmtOutcome.Ok -> CardReadResult.Ok(r.scan)
                KmtOutcome.Unreadable -> CardReadResult.Failed(MSG_ODD)
                KmtOutcome.NotKmt -> CardReadResult.Unsupported(MSG_NOT_KMT)
            }
        } finally {
            try { f.close() } catch (e: Exception) { }
        }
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
            val link = FelicaLink { f.transceive(it) }
            sb.append("PMm: ").append(f.manufacturer.hex()).append('\n')
            sb.append("System code (poll): ").append(f.systemCode.hex()).append('\n')
            sb.append("Max transceive: ").append(f.maxTransceiveLength).append('\n')

            sb.append("\n# Request System Code\n")
            val systems = try {
                Felica.parseSystemCodes(KmtReader.tx(link, Felica.requestSystemCode(idm), sb))
            } catch (e: IOException) {
                sb.append("(no answer)\n"); emptyList()
            }
            sb.append("Systems: ").append(systems.joinToString { "%04X".format(it) }.ifEmpty { "-" }).append('\n')

            val targets = LinkedHashMap<Int, ByteArray>()
            for (sys in systems) {
                sb.append("\n# Polling %04X\n".format(sys))
                val sysIdm = KmtReader.pollIdm(link, sys, sb)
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
                        Felica.parseSearchService(link.transceive(Felica.searchServiceCode(sysIdm, index)))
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
                val readable = found.filter { Felica.isReadableWithoutKey(it) }
                val kmtFirst = listOf(
                    Felica.SERVICE_KMT_PURSE, Felica.SERVICE_KMT_HISTORY, Felica.SERVICE_KMT_CARD_NO, Felica.SERVICE_KMT_EXTRA,
                ).filter { it in readable }
                val toRead = if (readable.isEmpty()) Felica.GUESS_SERVICES else (kmtFirst + readable).distinct()
                val state = KmtReader.DumpState()
                for (svc in toRead) KmtReader.dumpService(link, sysIdm, svc, sb, state)
                state.purseBalance?.let { sb.append("\n=> KMT saldo Rp").append(it).append('\n') }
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
        const val MSG_NOT_KMT = "Ini bukan KMT, atau isinya belum bisa dibaca HP"
        const val MSG_ODD = "Saldonya kebaca aneh. Tempel lagi, tahan sampai getar."
    }
}
