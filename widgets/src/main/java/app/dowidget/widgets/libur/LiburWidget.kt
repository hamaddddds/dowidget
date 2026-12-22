package app.dowidget.widgets.libur

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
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
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import app.dowidget.data.Holiday
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GEmpty
import app.dowidget.widgets.payung.kit.GFrame
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GPill
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.accentInkP
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.snapshotUpdates
import java.time.LocalDate

/** Tanggal Merah: next holiday as a date block (big day + month), H-n countdown, name; cuti bersama marked. */
class LiburWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            LiburGlance(snap)
        }
    }
}

class LiburWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LiburWidget()
}

internal object LiburLogic {
    val fam = W5Colors.Libur
    const val EMPTY = "Libur belum ada"
    /** Card-like tile body on the tinted ground. */
    val TileDay = Color(0xFFFFFFFF)
    val TileNight = Color(0xFF2C2C2E)

    class View(val date: LocalDate, val days: Long, val h: Holiday) {
        val day: String get() = date.dayOfMonth.toString()
        val month: String get() = W5Fmt.month(date.monthValue)
        val weekday: String get() = W5Fmt.dayName(date.dayOfWeek)
        val chip: String get() = W5Fmt.hMinus(days)
        val heroWide: String get() = if (days <= 0) "Hari ini" else days.toString()
        val tag: String get() = if (h.isCutiBersama) "Cuti bersama" else "Libur nasional"
    }

    fun view(h: Holiday?, now: Long): View? {
        h ?: return null
        val d = W5Fmt.parseIso(h.dateIso) ?: return null
        return View(d, W5Fmt.daysUntil(d, now).coerceAtLeast(0), h)
    }
}

@Composable
private fun LiburGlance(snap: WidgetSnapshot) {
    val fam = LiburLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "libur")
    val v = LiburLogic.view(snap.nextHoliday, System.currentTimeMillis())
    if (v == null) {
        GEmpty(bucket, fam, click, R.drawable.ph_calendar_star, LiburLogic.EMPTY)
        return
    }
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, click, R.drawable.ph_calendar_star, fam.accentP, fam.onAccentP,
            "${v.day} ${v.month}", "${v.chip} · ${v.h.name}")
        return
    }
    GFrame(fam.groundP, click) {
        if (bucket.isWide()) {
            Row(modifier = GlanceModifier.fillMaxSize()) {
                // Calendar page: solid red band with the month, big day number below.
                Column(modifier = GlanceModifier.width(92.dp).fillMaxHeight().cornerRadius(14.dp).background(cp(LiburLogic.TileDay, LiburLogic.TileNight))) {
                    Box(modifier = GlanceModifier.fillMaxWidth().height(26.dp).background(fam.accentP), contentAlignment = Alignment.Center) {
                        GText(v.month.uppercase(), gsp(12f, 1f), fam.onAccentP, FontWeight.Bold, align = TextAlign.Center)
                    }
                    Column(
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GText(v.day, gsp(36f, 1f), GInk.ink, FontWeight.Bold, align = TextAlign.Center)
                        GText(v.weekday, gsp(11f), GInk.ink2, FontWeight.Medium, align = TextAlign.Center)
                    }
                }
                Spacer(GlanceModifier.width(14.dp))
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    GText(v.h.name, gsp(15f), GInk.ink, FontWeight.Bold)
                    Spacer(GlanceModifier.height(4.dp))
                    if (v.h.isCutiBersama) GPill(v.tag, fam.boxP, fam.accentInkP, 11f)
                    else GText(v.tag, gsp(12f), GInk.ink2)
                    Spacer(GlanceModifier.defaultWeight())
                    Row(verticalAlignment = Alignment.Bottom) {
                        GText(v.heroWide, gsp(if (v.days <= 0) 24f else 32f, 1f), fam.accentInkP, FontWeight.Bold)
                        if (v.days > 0) {
                            Spacer(GlanceModifier.width(4.dp))
                            GText("hari lagi", gsp(12f), GInk.ink2, modifier = GlanceModifier.padding(bottom = 7.dp))
                        }
                    }
                }
            }
        } else {
            Column(modifier = GlanceModifier.fillMaxSize()) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GIcon(R.drawable.ph_calendar_star, 16.dp, fam.accentP)
                    Spacer(GlanceModifier.defaultWeight())
                    GPill(v.chip, fam.accentP, fam.onAccentP)
                }
                Spacer(GlanceModifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    GText(v.day, gsp(36f, 1f), fam.accentInkP, FontWeight.Bold)
                    Spacer(GlanceModifier.width(6.dp))
                    Column(modifier = GlanceModifier.padding(bottom = 6.dp)) {
                        GText(v.month, gsp(13f), GInk.ink, FontWeight.Bold)
                        GText(v.weekday, gsp(11f), GInk.ink2)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GText(v.h.name, gsp(13f), GInk.ink, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                    if (v.h.isCutiBersama) {
                        Spacer(GlanceModifier.width(4.dp))
                        GPill("cuti", fam.boxP, fam.accentInkP, 10f, 6.dp)
                    }
                }
            }
        }
    }
}
