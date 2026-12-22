package app.dowidget.widgets.libur

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import app.dowidget.data.Holiday
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.kartu.A6Colors
import app.dowidget.widgets.kartu.A6Compact
import app.dowidget.widgets.kartu.A6Empty
import app.dowidget.widgets.kartu.A6Fmt
import app.dowidget.widgets.kartu.A6Frame
import app.dowidget.widgets.kartu.A6Icon
import app.dowidget.widgets.kartu.A6Ink
import app.dowidget.widgets.kartu.A6Pill
import app.dowidget.widgets.kartu.A6Text
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6LoadSnapshot
import app.dowidget.widgets.kartu.a6OpenApp
import app.dowidget.widgets.kartu.a6Updates
import app.dowidget.widgets.kartu.a6cp
import app.dowidget.widgets.kartu.a6sp
import app.dowidget.widgets.kartu.accentInkP
import app.dowidget.widgets.kartu.accentP
import app.dowidget.widgets.kartu.boxP
import app.dowidget.widgets.kartu.groundP
import app.dowidget.widgets.kartu.onAccentP
import java.time.LocalDate

/** Tanggal Merah: the next holiday as a calendar page (big day number), H-n chip, name; cuti bersama marked. */
class LiburWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = a6LoadSnapshot(context)
        val updates = a6Updates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            LiburContent(snap, System.currentTimeMillis())
        }
    }
}

class LiburWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LiburWidget()
}

internal object LiburLogic {
    val fam = A6Colors.Libur
    const val EMPTY = "Libur belum ada"
    const val EMPTY_CHIP = "Buka app"
    const val HEADER = "Tanggal merah"

    class View(val date: LocalDate, val days: Long, val h: Holiday, val nick: String) {
        val today: Boolean get() = days <= 0
        val day: String get() = date.dayOfMonth.toString()
        val month: String get() = A6Fmt.month(date.monthValue)
        val weekday: String get() = A6Fmt.dayName(date.dayOfWeek)
        val chip: String get() = A6Fmt.hMinus(days)
        val monthLine: String get() = "$month · $weekday"
        val dateLine: String get() = "$weekday, $day $month"
        val tag: String get() = if (h.isCutiBersama) "Cuti bersama" else "Libur nasional"
        /** Footer line of the wide layouts: countdown, or a greeting on the day itself. */
        val countdown: String get() = if (today) "Selamat libur, ${nick.ifBlank { "kamu" }}" else "$days hari lagi"
    }

    /** 4x1 shows the H-n chip at the right, so its label is just the name. */
    fun compactLabel(v: View, bucket: WidgetSize): String = if (bucket == WidgetSize.S4x1) v.h.name else "${v.chip} · ${v.h.name}"

    fun view(h: Holiday?, now: Long, nick: String): View? {
        h ?: return null
        val d = A6Fmt.parseIso(h.dateIso) ?: return null
        return View(d, A6Fmt.daysUntil(d, now).coerceAtLeast(0), h, nick)
    }
}

/** The real widget content, data in (no DoData, no clock, no network here). */
@Composable
internal fun LiburContent(snap: WidgetSnapshot, now: Long) {
    val fam = LiburLogic.fam
    val size = LocalSize.current
    val bucket = bucketFor(size)
    val click = a6OpenApp(LocalContext.current, "libur")
    val v = LiburLogic.view(snap.nextHoliday, now, snap.profile.nickname)
    if (v == null) {
        A6Empty(bucket, size, fam.groundP, click, R.drawable.ph_calendar_star, fam.accentP, fam.onAccentP, LiburLogic.EMPTY, LiburLogic.EMPTY_CHIP)
        return
    }
    if (A6Type.compact(bucket)) {
        A6Compact(
            bucket, size, fam.groundP, click, R.drawable.ph_calendar_star, fam.accentP, fam.onAccentP,
            "${v.day} ${v.month}", LiburLogic.compactLabel(v, bucket), fam.accentInkP, A6Ink.ink2,
            trailing = { A6Pill(v.chip, fam.accentP, fam.onAccentP) },
        )
        return
    }
    val pad = A6Type.padDp(bucket)
    val innerW = size.width.value - 2 * pad
    val tile = a6cp(A6Colors.TileDay, A6Colors.TileNight)
    A6Frame(fam.groundP, click, pad.dp) {
        when (bucket) {
            WidgetSize.S4x2 -> {
                // Two balanced columns: calendar page | chip, name and date, countdown.
                Row(modifier = GlanceModifier.fillMaxSize()) {
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(tile)) {
                        MonthBand(v.month.uppercase(), 26)
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                            DayHero(v.day, A6Type.fit(A6Type.hero(size.height.value), "31", (innerW - 12f) / 2f), v.weekday)
                        }
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            A6Pill(v.chip, fam.accentP, fam.onAccentP)
                            Spacer(GlanceModifier.defaultWeight())
                            if (v.h.isCutiBersama) A6Pill("Cuti", fam.boxP, fam.accentInkP)
                        }
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            Column {
                                A6Text(v.h.name, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, maxLines = 2)
                                A6Text(v.tag, a6sp(A6Type.LABEL), A6Ink.ink2)
                            }
                        }
                        A6Text(v.countdown, a6sp(A6Type.LABEL), fam.accentInkP, FontWeight.Bold)
                    }
                }
            }
            WidgetSize.S4x4 -> {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Header(v)
                    Spacer(GlanceModifier.height(12.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxWidth().cornerRadius(14.dp).background(tile)) {
                        MonthBand(v.month.uppercase(), 32)
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                            DayHero(v.day, A6Type.hero(size.height.value), v.weekday)
                        }
                    }
                    Spacer(GlanceModifier.height(12.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        A6Text(v.h.name, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(8.dp))
                        A6Text(v.countdown, a6sp(A6Type.LABEL), fam.accentInkP, FontWeight.Bold, align = TextAlign.End)
                    }
                }
            }
            else -> {
                // 2x2: header with the H-n chip, centred day number + month line, holiday name footer.
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Header(v)
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            A6Text(v.day, a6sp(A6Type.fit(A6Type.hero(size.height.value), "31", innerW), 1f), fam.accentInkP, FontWeight.Bold, align = TextAlign.Center)
                            A6Text(v.monthLine, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, align = TextAlign.Center)
                        }
                    }
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        A6Text(v.h.name, a6sp(A6Type.LABEL), A6Ink.ink, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                        if (v.h.isCutiBersama) {
                            Spacer(GlanceModifier.width(4.dp))
                            A6Pill("Cuti", fam.boxP, fam.accentInkP)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(v: LiburLogic.View) {
    val fam = LiburLogic.fam
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6Icon(R.drawable.ph_calendar_star, 16.dp, fam.accentP)
        Spacer(GlanceModifier.width(6.dp))
        A6Text(LiburLogic.HEADER, a6sp(A6Type.LABEL), A6Ink.ink2, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
        A6Pill(v.chip, fam.accentP, fam.onAccentP)
    }
}

/** Solid red band at the top of the calendar page with the month. */
@Composable
private fun MonthBand(text: String, heightDp: Int) {
    val fam = LiburLogic.fam
    Box(modifier = GlanceModifier.fillMaxWidth().height(heightDp.dp).background(fam.accentP), contentAlignment = Alignment.Center) {
        A6Text(text, a6sp(A6Type.LABEL, 1f), fam.onAccentP, FontWeight.Bold, align = TextAlign.Center)
    }
}

@Composable
private fun DayHero(day: String, heroSp: Float, weekday: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        A6Text(day, a6sp(heroSp, 1f), A6Ink.ink, FontWeight.Bold, align = TextAlign.Center)
        A6Text(weekday, a6sp(A6Type.LABEL), A6Ink.ink2, align = TextAlign.Center)
    }
}
