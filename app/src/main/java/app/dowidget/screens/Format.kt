package app.dowidget.screens

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** id-ID formatting: Rp27.500, 07.04, "Sel 07.04", "5 mnt lalu". Main-thread use only. */
internal object Fmt {
    val id: Locale = Locale.forLanguageTag("id-ID")
    private val number = DecimalFormat("#,##0", DecimalFormatSymbols(id))
    private val clockFmt = DateTimeFormatter.ofPattern("HH.mm", id)
    private val dayClockFmt = DateTimeFormatter.ofPattern("EEE HH.mm", id)
    private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", id)

    /** 27500 -> "27.500" */
    fun num(v: Int): String = number.format(v.toLong())

    /** 27500 -> "Rp27.500", -3000 -> "−Rp3.000" */
    fun rp(v: Int): String = if (v < 0) "\u2212Rp" + num(-v) else "Rp" + num(v)

    fun clock(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(clockFmt)

    fun dayClock(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dayClockFmt)

    /** "07:00" -> "07.00" (Indonesian clock). */
    fun hhmm(stored: String): String = stored.replace(':', '.')

    fun date(iso: String?): String? = try {
        if (iso.isNullOrBlank()) null else LocalDate.parse(iso).format(dateFmt)
    } catch (e: Exception) {
        null
    }

    fun ago(millis: Long, now: Long = System.currentTimeMillis()): String {
        val min = (now - millis) / 60_000L
        return when {
            min < 1 -> "baru aja"
            min < 60 -> "$min mnt lalu"
            min < 24 * 60 -> "dibaca " + clock(millis)
            min < 48 * 60 -> "kemarin"
            else -> "${min / (24 * 60)} hari lalu"
        }
    }

    fun greeting(hour: Int): String = when (hour) {
        in 4..10 -> "Pagi"
        in 11..14 -> "Siang"
        in 15..17 -> "Sore"
        else -> "Malam"
    }

    /** "07:00" -> (7, 0); bad input -> (7, 0). */
    fun parseTime(s: String): Pair<Int, Int> {
        val parts = s.split(':', '.')
        val h = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val m = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return h to m
    }

    fun storeTime(h: Int, m: Int): String = String.format(Locale.US, "%02d:%02d", h, m)
}
