package app.dowidget.data.internal

import app.dowidget.data.Holiday
import java.time.LocalDate

/**
 * Indonesian national holidays and cuti bersama (SKB 3 Menteri) for 2026 and 2027, bundled so it works offline.
 * 2026: SKB 3 Menteri 2026 as listed by kabar24.bisnis.com (17 libur + 8 cuti bersama).
 * 2027: SKB Nomor 1205/3/2 Tahun 2026 as listed by hukumonline.com and katadata.co.id (18 libur + 8 cuti bersama).
 */
internal object Holidays {
    private fun h(date: String, name: String, cuti: Boolean = false) = Holiday(date, name, cuti)

    val all: List<Holiday> = listOf(
        // 2026
        h("2026-01-01", "Tahun Baru Masehi"),
        h("2026-01-16", "Isra Mikraj"),
        h("2026-02-16", "Cuti bersama Imlek", true),
        h("2026-02-17", "Tahun Baru Imlek"),
        h("2026-03-18", "Cuti bersama Nyepi", true),
        h("2026-03-19", "Hari Suci Nyepi"),
        h("2026-03-20", "Cuti bersama Idulfitri", true),
        h("2026-03-21", "Idulfitri"),
        h("2026-03-22", "Idulfitri"),
        h("2026-03-23", "Cuti bersama Idulfitri", true),
        h("2026-03-24", "Cuti bersama Idulfitri", true),
        h("2026-04-03", "Wafat Yesus Kristus"),
        h("2026-04-05", "Paskah"),
        h("2026-05-01", "Hari Buruh"),
        h("2026-05-14", "Kenaikan Yesus Kristus"),
        h("2026-05-15", "Cuti bersama Kenaikan", true),
        h("2026-05-27", "Iduladha"),
        h("2026-05-28", "Cuti bersama Iduladha", true),
        h("2026-05-31", "Waisak"),
        h("2026-06-01", "Hari Lahir Pancasila"),
        h("2026-06-16", "Tahun Baru Islam"),
        h("2026-08-17", "Hari Kemerdekaan"),
        h("2026-08-25", "Maulid Nabi"),
        h("2026-12-24", "Cuti bersama Natal", true),
        h("2026-12-25", "Natal"),
        // 2027
        h("2027-01-01", "Tahun Baru Masehi"),
        h("2027-01-05", "Isra Mikraj"),
        h("2027-02-05", "Cuti bersama Imlek", true),
        h("2027-02-06", "Tahun Baru Imlek"),
        h("2027-03-08", "Hari Suci Nyepi"),
        h("2027-03-09", "Cuti bersama Idulfitri", true),
        h("2027-03-10", "Idulfitri"),
        h("2027-03-11", "Idulfitri"),
        h("2027-03-12", "Cuti bersama Idulfitri", true),
        h("2027-03-15", "Cuti bersama Idulfitri", true),
        h("2027-03-25", "Cuti bersama Wafat Yesus", true),
        h("2027-03-26", "Wafat Yesus Kristus"),
        h("2027-03-28", "Paskah"),
        h("2027-05-01", "Hari Buruh"),
        h("2027-05-06", "Kenaikan Yesus Kristus"),
        h("2027-05-17", "Iduladha"),
        h("2027-05-18", "Cuti bersama Iduladha", true),
        h("2027-05-19", "Cuti bersama Waisak", true),
        h("2027-05-20", "Waisak"),
        h("2027-06-01", "Hari Lahir Pancasila"),
        h("2027-06-06", "Tahun Baru Islam"),
        h("2027-08-15", "Maulid Nabi"),
        h("2027-08-17", "Hari Kemerdekaan"),
        h("2027-12-24", "Cuti bersama Natal", true),
        h("2027-12-25", "Natal"),
        h("2027-12-26", "Isra Mikraj"),
    ).sortedBy { it.dateIso }

    private val nationalDates: Set<String> = all.filter { !it.isCutiBersama }.map { it.dateIso }.toSet()

    fun isNationalHoliday(date: LocalDate): Boolean = date.toString() in nationalDates

    /** First holiday or cuti bersama on or after [fromIso] (yyyy-MM-dd), or null past the bundled range. */
    fun next(fromIso: String): Holiday? = all.firstOrNull { it.dateIso >= fromIso }
}
