package app.dowidget.data.internal

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Jakarta clock helpers. A KRL "service day" runs 03:00 to 03:00, so a train at 00:20 belongs to the day before.
 * Service minutes are minutes since the service date's midnight (00:20 after midnight = 1460).
 */
internal object Jakarta {
    val zone: ZoneId = ZoneId.of("Asia/Jakarta")
    const val SERVICE_DAY_START_MIN = 180   // 03:00
    const val DAY_MIN = 1440

    fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(zone)
    fun date(millis: Long): LocalDate = zoned(millis).toLocalDate()
    fun dateIso(millis: Long): String = date(millis).toString()
    fun hour(millis: Long): Int = zoned(millis).hour

    fun serviceDate(millis: Long): LocalDate = zoned(millis).minusMinutes(SERVICE_DAY_START_MIN.toLong()).toLocalDate()

    fun serviceMinute(millis: Long): Int {
        val z = zoned(millis)
        val sd = serviceDate(millis)
        val dayOffset = (z.toLocalDate().toEpochDay() - sd.toEpochDay()).toInt()
        return dayOffset * DAY_MIN + z.hour * 60 + z.minute
    }

    fun startOfDayMillis(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun millisAt(serviceDate: LocalDate, serviceMinute: Int): Long =
        startOfDayMillis(serviceDate) + serviceMinute * 60_000L

    /** Timetable minutes before 03:00 belong to the end of the service day. */
    fun normalizeTimetableMinute(min: Int): Int = if (min < SERVICE_DAY_START_MIN) min + DAY_MIN else min

    /** "WD", "SAT" or "SUN". National holidays (not cuti bersama) run the SUN timetable. */
    fun dayType(date: LocalDate): String = when {
        Holidays.isNationalHoliday(date) -> "SUN"
        date.dayOfWeek == DayOfWeek.SATURDAY -> "SAT"
        date.dayOfWeek == DayOfWeek.SUNDAY -> "SUN"
        else -> "WD"
    }

    /** Monday 00:00 of this week, Jakarta. */
    fun weekStartMillis(millis: Long): Long =
        startOfDayMillis(date(millis).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))

    /** "07:04:00" or "07:04" -> 424. Hours past 24 are kept (24:10 -> 1450). */
    fun parseClock(text: String): Int? {
        val parts = text.trim().split(':')
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }
}
