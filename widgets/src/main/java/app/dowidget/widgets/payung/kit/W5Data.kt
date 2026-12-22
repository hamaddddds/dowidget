package app.dowidget.widgets.payung.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.dowidget.data.CardTrip
import app.dowidget.data.isTopUp
import app.dowidget.widgets.WidgetSize
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Shared kit for Agent 5's small widgets (payung, tj, makan, ongkos, udara, libur, gempa, kartu).
 * Lives under payung/kit only because of file ownership; every small widget imports it.
 * Pure Kotlin: color families and Indonesian formatting, used by both Glance and the Compose previews.
 */

/** One widget's color family: tinted ground, a deeper box, a solid accent for shapes and a readable accent for text. */
class Fam(
    val accent: Color,          // solid shapes (pills, bars, filled circles), both modes
    val groundDay: Color, val groundNight: Color,
    val boxDay: Color, val boxNight: Color,
    val accentInkDay: Color, val accentInkNight: Color, // accent used as text on the ground
    val onAccent: Color = Color.White,
) {
    fun ground(dark: Boolean) = if (dark) groundNight else groundDay
    fun box(dark: Boolean) = if (dark) boxNight else boxDay
    fun accentInk(dark: Boolean) = if (dark) accentInkNight else accentInkDay
}

object W5Colors {
    val InkDay = Color(0xFF000000)
    val InkNight = Color(0xFFFFFFFF)
    val Ink2Day = Color(0x993C3C43)
    val Ink2Night = Color(0x99EBEBF5)
    fun ink(dark: Boolean) = if (dark) InkNight else InkDay
    fun ink2(dark: Boolean) = if (dark) Ink2Night else Ink2Day

    val Payung = Fam(Color(0xFF0A84FF), Color(0xFFE6F0FF), Color(0xFF0B1A2E), Color(0xFFCFE0FA), Color(0xFF17304F),
        Color(0xFF0060DF), Color(0xFF64A8FF))
    val Tj = Fam(Color(0xFFD71920), Color(0xFFFDECEC), Color(0xFF2A0E10), Color(0xFFF6D3D4), Color(0xFF461A1D),
        Color(0xFFB3131A), Color(0xFFFF6B6F))
    val Makan = Fam(Color(0xFFFF9F0A), Color(0xFFFFF2DF), Color(0xFF2B1C06), Color(0xFFFBE0B8), Color(0xFF48310E),
        Color(0xFFB86200), Color(0xFFFFB340), onAccent = Color(0xFF1A1000))
    val Ongkos = Fam(Color(0xFF30D158), Color(0xFFE5F8EA), Color(0xFF0B2413), Color(0xFFC9EED3), Color(0xFF163E22),
        Color(0xFF138A35), Color(0xFF4CDB72), onAccent = Color(0xFF00210B))
    val Udara = Fam(Color(0xFF40C8E0), Color(0xFFE3F6FA), Color(0xFF082329), Color(0xFFC6EAF2), Color(0xFF133D46),
        Color(0xFF00829A), Color(0xFF66D7EA), onAccent = Color(0xFF00242B))
    val Libur = Fam(Color(0xFFFF453A), Color(0xFFFFEBEA), Color(0xFF2D0D0B), Color(0xFFF9D1CE), Color(0xFF4B1914),
        Color(0xFFD7261C), Color(0xFFFF6961))
    val Gempa = Fam(Color(0xFFBF5AF2), Color(0xFFF4E9FC), Color(0xFF1F0E2B), Color(0xFFE6D1F7), Color(0xFF371A4C),
        Color(0xFF8E2FC4), Color(0xFFD38BFA))
    /** Kartu Kamu: card face is the same red in both modes, ink is white. */
    val KmtRed = Color(0xFFE0322F)
    val KmtDeep = Color(0xFFB21F1D)
    val KmtChip = Color(0xFF8F1615)
    val Graphite = Color(0xFF3A3A3C)
    val GraphiteDeep = Color(0xFF2C2C2E)
    val OnCard2 = Color(0xCCFFFFFF)
}

/**
 * Round 2 layout rules shared by every small widget (Glance and Compose previews): header / hero / footer that fill the
 * cell, hero type sized from the REAL room (SizeMode.Exact), three text sizes at most (SMALL, STAT, hero).
 */
object W5Layout {
    const val SMALL = 13f
    const val STAT = 17f
    val HEADER_H: Dp = 18.dp
    val CHIP_H: Dp = 24.dp
    val GAP: Dp = 8.dp
    /** Rough line height of bold sans text, as a multiple of its size (TextView font padding included). */
    const val LINE = 1.3f

    fun pad(bucket: WidgetSize): Dp =
        if (bucket == WidgetSize.S1x1 || bucket == WidgetSize.S2x1 || bucket == WidgetSize.S4x1) 12.dp else 16.dp

    /** Inner room once the padding is taken off. */
    fun inner(size: DpSize, bucket: WidgetSize): DpSize {
        val p = pad(bucket) * 2
        return DpSize((size.width - p).coerceAtLeast(1.dp), (size.height - p).coerceAtLeast(1.dp))
    }

    /**
     * Hero size in sp (use with font scale cancelled) that fits [chars] characters in [bandW] and one line in [bandH].
     * Height wins over [minSp] so the hero never clips; the result is never below 14.
     */
    fun heroSp(bandW: Dp, bandH: Dp, chars: Int, maxSp: Float = 64f, minSp: Float = 28f): Float {
        val byH = bandH.value / LINE
        val byW = bandW.value / (chars.coerceAtLeast(1) * 0.64f)
        val want = byH.coerceIn(minSp, maxSp)
        return minOf(want, byH, byW).coerceAtLeast(14f)
    }

    /** Rough rendered width of a line of [chars] characters at [sp] (font scale cancelled). */
    fun textW(chars: Int, sp: Float, em: Float = 0.58f): Dp = (chars * sp * em).dp

    /** Compact sizes (2x1, 4x1): true when a value line and a label line fit one above the other. */
    fun stacked(size: DpSize, bucket: WidgetSize): Boolean = inner(size, bucket).height >= 46.dp

    /** Hero size for a compact row. */
    fun compactSp(size: DpSize, bucket: WidgetSize): Float {
        val h = inner(size, bucket).height.value
        return if (stacked(size, bucket)) ((h - SMALL * LINE) / LINE).coerceIn(18f, 30f) else (h / LINE).coerceIn(14f, 22f)
    }
}

/** Formatting and small domain logic, Indonesian copy. */
object W5Fmt {
    private val monthsShort = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
    private val daysLong = mapOf(
        DayOfWeek.MONDAY to "Senin", DayOfWeek.TUESDAY to "Selasa", DayOfWeek.WEDNESDAY to "Rabu", DayOfWeek.THURSDAY to "Kamis",
        DayOfWeek.FRIDAY to "Jumat", DayOfWeek.SATURDAY to "Sabtu", DayOfWeek.SUNDAY to "Minggu",
    )
    val weekLetters = listOf("Sn", "Sl", "Rb", "Km", "Jm", "Sb", "Mg")

    fun month(m: Int): String = monthsShort[(m - 1).coerceIn(0, 11)]
    fun dayName(d: DayOfWeek): String = daysLong[d] ?: ""

    /** 27500 -> "27.500" */
    fun rupiah(n: Int): String {
        val s = abs(n).toString()
        val sb = StringBuilder()
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append('.')
            sb.append(s[i])
        }
        return (if (n < 0) "-" else "") + sb.toString()
    }

    /** 42000 -> "42rb", 42500 -> "42,5rb", 1250000 -> "1,2jt", 800 -> "800" */
    fun rupiahShort(n: Int): String {
        val a = abs(n)
        val sign = if (n < 0) "-" else ""
        return when {
            a < 1000 -> sign + a.toString()
            a < 1_000_000 -> sign + oneDecimal(a / 1000.0) + "rb"
            else -> sign + oneDecimal(a / 1_000_000.0) + "jt"
        }
    }

    /** 4.8 -> "4,8" ; 42.0 -> "42" */
    fun oneDecimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        return if (tenths % 10 == 0) (tenths / 10).toString() else "${tenths / 10},${abs(tenths % 10)}"
    }

    /** Clock time "07.10" (Indonesian dot style), device time zone. */
    fun clock(millis: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(Locale.US, "%02d.%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    fun hourOf(millis: Long): Int = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.HOUR_OF_DAY)

    /** "baru aja", "12 mnt lalu", "2 jam lalu", "3 hari lalu" */
    fun ago(millis: Long, now: Long): String {
        val m = ((now - millis) / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> "baru aja"
            m < 60 -> "$m mnt lalu"
            m < 60 * 24 -> "${m / 60} jam lalu"
            else -> "${m / (60 * 24)} hari lalu"
        }
    }

    /** "baru", "12 mnt", "2 jam", "3 hr" (no "lalu", for tight rows) */
    fun agoShort(millis: Long, now: Long): String {
        val m = ((now - millis) / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> "baru"
            m < 60 -> "$m mnt"
            m < 60 * 24 -> "${m / 60} jam"
            else -> "${m / (60 * 24)} hr"
        }
    }

    fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    fun parseIso(iso: String): LocalDate? = try { LocalDate.parse(iso) } catch (e: DateTimeParseException) { null }

    fun daysUntil(date: LocalDate, now: Long): Long = ChronoUnit.DAYS.between(localDate(now), date)

    /** "H-3" countdown chip text (Indonesian idiom); today -> "Hari ini". */
    fun hMinus(days: Long): String = if (days <= 0) "Hari ini" else "H-$days"

    /** "07:00" or "07.00" -> minutes of day, null if malformed. */
    fun minutesOf(hm: String): Int? {
        val p = hm.trim().split(':', '.')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun hm(minutes: Int): String = String.format(Locale.US, "%02d.%02d", minutes / 60, minutes % 60)

    fun minutesNow(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** Rupiah spent per day Monday..Sunday of this week, from card history. Top-ups are not spending: skipped. */
    fun weekBars(history: List<CardTrip>, now: Long): List<Int> {
        val today = localDate(now)
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val out = IntArray(7)
        for (t in history) {
            if (t.isTopUp) continue
            val d = localDate(t.atMillis)
            val idx = ChronoUnit.DAYS.between(monday, d)
            if (idx in 0L..6L) out[idx.toInt()] += abs(t.amountRupiah)
        }
        return out.toList()
    }

    fun todayIndex(now: Long): Int = localDate(now).dayOfWeek.value - 1  // Monday = 0
}

/** Meal logic shared by the widget, the preview and the reminder notifications. */
object Meals {
    fun name(minutes: Int): String = when {
        minutes < 10 * 60 + 30 -> "Sarapan"
        minutes < 16 * 60 -> "Makan siang"
        else -> "Makan malam"
    }

    data class Slot(val index: Int, val minutes: Int, val name: String)

    fun slots(times: List<String>): List<Slot> {
        val parsed = times.mapIndexedNotNull { i, t -> W5Fmt.minutesOf(t)?.let { Slot(i, it, name(it)) } }
        return parsed.ifEmpty { listOf(Slot(0, 7 * 60, "Sarapan"), Slot(1, 12 * 60, "Makan siang"), Slot(2, 19 * 60, "Makan malam")) }
    }

    /** What the widget shows right now. */
    data class State(
        val slots: List<Slot>,
        val done: List<Boolean>,
        val next: Slot?,          // the meal to show (null = every meal ticked)
        val due: Boolean,         // its time has come
        val tomorrow: Boolean,    // today's meals are over (some missed), showing tomorrow's first
    ) {
        val doneCount: Int get() = done.count { it }
    }

    fun state(times: List<String>, doneToday: List<Boolean>, now: Long): State {
        val slots = slots(times)
        val done = slots.map { doneToday.getOrElse(it.index) { false } }
        val nowMin = W5Fmt.minutesNow(now)
        if (done.all { it }) return State(slots, done, null, due = false, tomorrow = false)
        for ((k, s) in slots.withIndex()) {
            if (done[k]) continue
            val end = slots.getOrNull(k + 1)?.minutes ?: (24 * 60)
            if (nowMin < end) return State(slots, done, s, due = nowMin >= s.minutes, tomorrow = false)
        }
        return State(slots, done, slots.first(), due = false, tomorrow = true)
    }

    fun greeting(nick: String, s: State): String {
        val n = nick.ifBlank { "kamu" }
        val next = s.next ?: return "Kenyang, $n"
        val word = next.name.lowercase()
        return when {
            s.tomorrow -> "Besok $word, $n"
            s.due -> "$n, $word dulu"
            else -> "$n, nanti $word"
        }
    }
}

/** Air quality bands (US AQI scale, the one the data source reports), Indonesian labels. */
object Aqi {
    class Band(val label: String, val advice: String, val color: Color, val index: Int)
    val bands = listOf(
        Band("Baik", "Aman di luar", Color(0xFF30D158), 0),
        Band("Sedang", "Masih oke", Color(0xFFFFD60A), 1),
        Band("Kurang sehat", "Bawa masker", Color(0xFFFF9F0A), 2),
        Band("Tidak sehat", "Pakai masker", Color(0xFFFF453A), 3),
        Band("Sangat buruk", "Kurangi di luar", Color(0xFFBF5AF2), 4),
        Band("Berbahaya", "Di dalam aja", Color(0xFFA2273C), 5),
    )
    fun band(aqi: Int): Band = when {
        aqi <= 50 -> bands[0]
        aqi <= 100 -> bands[1]
        aqi <= 150 -> bands[2]
        aqi <= 200 -> bands[3]
        aqi <= 300 -> bands[4]
        else -> bands[5]
    }
    /** Text color for the band on a light ground (yellow and green need darkening to read). */
    fun inkDay(b: Band): Color = when (b.index) {
        0 -> Color(0xFF138A35); 1 -> Color(0xFF8A6D00); 2 -> Color(0xFFB86200); 3 -> Color(0xFFD7261C)
        4 -> Color(0xFF8E2FC4); else -> Color(0xFF8A1C30)
    }
    fun ink(b: Band, dark: Boolean): Color = if (dark) (if (b.index == 5) Color(0xFFFF6B81) else b.color) else inkDay(b)
}

/** TransJakarta corridor colors (approximate), by leading corridor number. */
object TjColors {
    private val map = mapOf(
        1 to Color(0xFFD71920), 2 to Color(0xFF1E4C9A), 3 to Color(0xFFF2B705), 4 to Color(0xFF6A2C91),
        5 to Color(0xFFB85C1E), 6 to Color(0xFF2E9C48), 7 to Color(0xFFE4205F), 8 to Color(0xFFC2187D),
        9 to Color(0xFF13A89E), 10 to Color(0xFF8C1C13), 11 to Color(0xFF1B3E7A), 12 to Color(0xFF00A3AD),
        13 to Color(0xFF7A3F98), 14 to Color(0xFFF08A24),
    )
    private fun number(route: String): Int? = route.trim().takeWhile { it.isDigit() }.toIntOrNull()
    fun bg(route: String): Color = number(route)?.let { map[it] } ?: Color(0xFF636366)
    fun fg(route: String): Color = if (number(route) == 3) Color(0xFF1A1400) else Color.White
}
