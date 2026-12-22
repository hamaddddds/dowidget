package app.dowidget.widgets.kartu

import androidx.compose.ui.graphics.Color
import app.dowidget.widgets.WidgetSize
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Agent 6's private kit for the Udara, Libur, Gempa and Kartu widgets (round 2).
 * A copy of what these four need from payung/kit (A5 owns that one and is reworking it), so this set never
 * breaks when the other kit changes. Pure Kotlin: colors, Indonesian formatting, size math. Shared by Glance and previews.
 */

/** One widget's color family: tinted ground, a deeper box, a solid accent for shapes and a readable accent for text. */
internal class A6Fam(
    val accent: Color,
    val groundDay: Color, val groundNight: Color,
    val boxDay: Color, val boxNight: Color,
    val accentInkDay: Color, val accentInkNight: Color,
    val onAccent: Color = Color.White,
) {
    fun ground(dark: Boolean) = if (dark) groundNight else groundDay
    fun box(dark: Boolean) = if (dark) boxNight else boxDay
    fun accentInk(dark: Boolean) = if (dark) accentInkNight else accentInkDay
}

internal object A6Colors {
    val InkDay = Color(0xFF000000)
    val InkNight = Color(0xFFFFFFFF)
    val Ink2Day = Color(0x993C3C43)
    val Ink2Night = Color(0x99EBEBF5)
    fun ink(dark: Boolean) = if (dark) InkNight else InkDay
    fun ink2(dark: Boolean) = if (dark) Ink2Night else Ink2Day

    val Udara = A6Fam(Color(0xFF40C8E0), Color(0xFFE3F6FA), Color(0xFF082329), Color(0xFFC6EAF2), Color(0xFF133D46),
        Color(0xFF00829A), Color(0xFF66D7EA), onAccent = Color(0xFF00242B))
    val Libur = A6Fam(Color(0xFFFF453A), Color(0xFFFFEBEA), Color(0xFF2D0D0B), Color(0xFFF9D1CE), Color(0xFF4B1914),
        Color(0xFFD7261C), Color(0xFFFF6961))
    val Gempa = A6Fam(Color(0xFFBF5AF2), Color(0xFFF4E9FC), Color(0xFF1F0E2B), Color(0xFFE6D1F7), Color(0xFF371A4C),
        Color(0xFF8E2FC4), Color(0xFFD38BFA))

    /** Calendar page body on the Libur ground. */
    val TileDay = Color(0xFFFFFFFF)
    val TileNight = Color(0xFF2C2C2E)

    /** Kartu Kamu: the card face is the same in both modes, ink is white. */
    val KmtRed = Color(0xFFD42B28)
    val KmtChip = Color(0x33000000)      // darker glass on the red face
    val KmtBox = Color(0x24000000)
    val Graphite = Color(0xFF3A3A3C)
    val OnCard = Color(0xFFFFFFFF)
    val OnCard2 = Color(0xCCFFFFFF)
    val OnCard3 = Color(0x40FFFFFF)
    val Warn = Color(0xFFFFD60A)
}

/** Formatting, Indonesian copy, Jakarta time (the app is a Jakarta commute app; also keeps CI renders stable). */
internal object A6Fmt {
    val zone: ZoneId = ZoneId.of("Asia/Jakarta")
    private val monthsShort = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
    private val daysLong = mapOf(
        DayOfWeek.MONDAY to "Senin", DayOfWeek.TUESDAY to "Selasa", DayOfWeek.WEDNESDAY to "Rabu", DayOfWeek.THURSDAY to "Kamis",
        DayOfWeek.FRIDAY to "Jumat", DayOfWeek.SATURDAY to "Sabtu", DayOfWeek.SUNDAY to "Minggu",
    )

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

    /** 42000 -> "42rb", 42500 -> "42,5rb", 1250000 -> "1,3jt", 800 -> "800" */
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

    /** Always one decimal: 5.0 -> "5,0" (magnitudes). */
    fun fixedOne(v: Double): String {
        val tenths = (v * 10).roundToInt()
        return "${tenths / 10},${abs(tenths % 10)}"
    }

    /** "07.10" (Indonesian dot style). */
    fun clock(millis: Long): String {
        val z = Instant.ofEpochMilli(millis).atZone(zone)
        return String.format(Locale.US, "%02d.%02d", z.hour, z.minute)
    }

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

    /** "baru", "12 mnt", "2 jam", "3 hr" */
    fun agoShort(millis: Long, now: Long): String {
        val m = ((now - millis) / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> "baru"
            m < 60 -> "$m mnt"
            m < 60 * 24 -> "${m / 60} jam"
            else -> "${m / (60 * 24)} hr"
        }
    }

    fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    fun parseIso(iso: String): LocalDate? = try { LocalDate.parse(iso) } catch (e: DateTimeParseException) { null }
    fun daysUntil(date: LocalDate, now: Long): Long = ChronoUnit.DAYS.between(localDate(now), date)
    fun hMinus(days: Long): String = if (days <= 0) "Hari ini" else "H-$days"

    /** "Scan 10.20" today, "Scan kemarin", else "Scan 17 Des". */
    fun scanText(at: Long, now: Long): String {
        val d = localDate(at)
        val today = localDate(now)
        return when {
            d == today -> "Scan " + clock(at)
            d == today.minusDays(1) -> "Scan kemarin"
            else -> "Scan ${d.dayOfMonth} ${month(d.monthValue)}"
        }
    }
}

/** Air quality bands (US AQI scale, the one the data source reports), Indonesian labels. */
internal object A6Aqi {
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
    /** Band color as text on a light ground (yellow and green are darkened to read). */
    fun inkDay(b: Band): Color = when (b.index) {
        0 -> Color(0xFF138A35); 1 -> Color(0xFF8A6D00); 2 -> Color(0xFFB86200); 3 -> Color(0xFFD7261C)
        4 -> Color(0xFF8E2FC4); else -> Color(0xFF8A1C30)
    }
    fun inkNight(b: Band): Color = if (b.index == 5) Color(0xFFFF6B81) else b.color
    fun ink(b: Band, dark: Boolean): Color = if (dark) inkNight(b) else inkDay(b)
    /** Readable ink on a solid band-colored disc. */
    fun onBand(b: Band): Color = if (b.index <= 2) Color(0xFF1A1400) else Color.White
}

/**
 * Size math shared by Glance and the Compose previews (round 2 layout rules):
 * three text sizes per widget: hero (scaled with the real height), [BODY], [LABEL].
 */
internal object A6Type {
    const val BODY = 15f
    const val LABEL = 12f

    fun compact(b: WidgetSize): Boolean = b == WidgetSize.S1x1 || b == WidgetSize.S2x1 || b == WidgetSize.S4x1
    fun wide(b: WidgetSize): Boolean = b == WidgetSize.S4x2 || b == WidgetSize.S4x4

    /** 16 dp at 2x2 and up, 12 dp at 1x1 / 2x1 / 4x1. */
    fun padDp(b: WidgetSize): Float = if (compact(b)) 12f else 16f

    /** clamp(height * factor, min, max): the hero grows with the real cell. */
    fun hero(heightDp: Float, factor: Float = 0.28f, minSp: Float = 28f, maxSp: Float = 64f): Float =
        (heightDp * factor).coerceIn(minSp, maxSp)

    /** Shrinks [base] so [text] in bold system sans (about [em] of the size per glyph) fits [widthDp]. Never clips. */
    fun fit(base: Float, text: String, widthDp: Float, em: Float = 0.6f): Float {
        val n = text.length.coerceAtLeast(1)
        return min(base, widthDp / (n * em)).coerceAtLeast(10f)
    }
}
