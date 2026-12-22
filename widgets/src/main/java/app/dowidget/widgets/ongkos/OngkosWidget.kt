package app.dowidget.widgets.ongkos

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.WBars
import app.dowidget.widgets.payung.kit.WChip
import app.dowidget.widgets.payung.kit.WCol
import app.dowidget.widgets.payung.kit.WCompact
import app.dowidget.widgets.payung.kit.WEmpty
import app.dowidget.widgets.payung.kit.WFooter
import app.dowidget.widgets.payung.kit.WFrame
import app.dowidget.widgets.payung.kit.WFrameRow
import app.dowidget.widgets.payung.kit.WHeader
import app.dowidget.widgets.payung.kit.WHero
import app.dowidget.widgets.payung.kit.WHeroText
import app.dowidget.widgets.payung.kit.accentInkP
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.rememberRoom
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** Ongkos: this week's fare total and trips, Monday-Sunday bars from the KMT scan history. SizeMode.Exact. */
class OngkosWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            OngkosContent(OngkosData.from(snap, System.currentTimeMillis()))
        }
    }
}

class OngkosWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OngkosWidget()
}

/** What the Ongkos layouts draw: week total, trips, rupiah per day Monday..Sunday (top-ups excluded), today's index. */
internal data class OngkosData(val total: Int, val trips: Int, val days: List<Int>, val today: Int) {
    val empty: Boolean get() = total <= 0 && trips <= 0 && days.all { it <= 0 }
    val max: Int get() = days.maxOrNull() ?: 0

    companion object {
        fun from(snap: WidgetSnapshot, now: Long) = OngkosData(
            snap.weekFareRupiah, snap.weekTrips,
            W5Fmt.weekBars(snap.card?.history.orEmpty(), now), W5Fmt.todayIndex(now),
        )
    }
}

internal object OngkosLogic {
    val fam = W5Colors.Ongkos
    const val TITLE = "Minggu ini"
    const val EMPTY_WORDS = "Belum ada perjalanan"
    const val EMPTY_CHIP = "Scan KMT"
    val AXIS_H: Dp = 17.dp
    val SPARK_H: Dp = 24.dp

    /** "18.000" when it fits the band at a good size, else "18rb". */
    fun heroText(d: OngkosData, w: Dp, band: Dp): String {
        val full = W5Fmt.rupiah(d.total)
        return if (W5Layout.heroSp(w - 24.dp, band, full.length) >= 26f) full else W5Fmt.rupiahShort(d.total)
    }
    fun heroSp(text: String, w: Dp, band: Dp): Float = W5Layout.heroSp(w - 24.dp, band, text.length)
    fun total(d: OngkosData) = "Rp" + W5Fmt.rupiahShort(d.total)
    fun trips(d: OngkosData) = "${d.trips}× naik"
    fun tripsShort(d: OngkosData) = "${d.trips}×"
    fun avg(d: OngkosData): String? = if (d.trips > 0) "Rp" + W5Fmt.rupiah(d.total / d.trips) + " / naik" else null
    fun fractions(d: OngkosData): List<Float> {
        val m = d.max
        return d.days.map { if (m <= 0) 0f else it.toFloat() / m }
    }

    /** Hero band in a column with header + one chip-high footer. */
    fun band(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - W5Layout.CHIP_H - W5Layout.GAP * 2

    /** Bars band of the 4x2 right column (header + axis). */
    fun barsBand(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - W5Layout.GAP - AXIS_H - 4.dp

    /** 4x4: total band and bars band share what is left. */
    fun tallBand(innerH: Dp): Dp =
        (innerH - W5Layout.HEADER_H - AXIS_H - W5Layout.CHIP_H - W5Layout.GAP * 3 - 4.dp) / 2
}

/** Bar colours: today solid accent, other days with rides a lighter accent, days without rides the box tint. */
private fun barColors(d: OngkosData): List<ColorProvider> {
    val fam = OngkosLogic.fam
    val past = cp(fam.accent.copy(alpha = 0.55f))
    return d.days.mapIndexed { i, v -> if (v <= 0) fam.boxP else if (i == d.today) fam.accentP else past }
}

@Composable
internal fun OngkosContent(d: OngkosData) {
    val fam = OngkosLogic.fam
    val context = LocalContext.current
    val room = rememberRoom()
    val bucket = room.bucket
    val inner = room.inner
    val click = openAppAction(context, "ongkos")
    if (d.empty) {
        WEmpty(bucket, room.size, fam, click, R.drawable.ph_coins, OngkosLogic.TITLE, OngkosLogic.EMPTY_WORDS, OngkosLogic.EMPTY_CHIP)
        return
    }
    val colors = barColors(d)
    val fr = OngkosLogic.fractions(d)
    when (bucket) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> WCompact(
            bucket, room.size, fam.groundP, click, R.drawable.ph_coins, fam.accentP, fam.onAccentP,
            OngkosLogic.total(d), OngkosLogic.trips(d),
            trailing = {
                WBars(fr, inner.height, colors, GlanceModifier.defaultWeight().fillMaxHeight(), gap = 3.dp, minBar = 5.dp)
            },
        )
        WidgetSize.S2x2 -> WFrame(fam.groundP, click, bucket) {
            WHeader(R.drawable.ph_coins, fam.accentP, OngkosLogic.TITLE, trailing = { TripsTag(d) })
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { TotalHero(d, inner.width, OngkosLogic.band(inner.height)) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WBars(fr, OngkosLogic.SPARK_H, colors, GlanceModifier.fillMaxWidth().height(OngkosLogic.SPARK_H), gap = 3.dp, minBar = 4.dp)
        }
        WidgetSize.S4x2 -> {
            val colW = (inner.width - 14.dp) / 2
            WFrameRow(fam.groundP, click, bucket) {
                WCol {
                    WHeader(R.drawable.ph_coins, fam.accentP, OngkosLogic.TITLE)
                    Spacer(GlanceModifier.height(W5Layout.GAP))
                    WHero { TotalHero(d, colW, OngkosLogic.band(inner.height)) }
                    Spacer(GlanceModifier.height(W5Layout.GAP))
                    WChip(OngkosLogic.trips(d), fam.boxP, GInk.ink, R.drawable.ph_ticket, fam.accentInkP)
                }
                Spacer(GlanceModifier.width(14.dp))
                WCol { DaysColumn(d, fr, colors, OngkosLogic.barsBand(inner.height)) }
            }
        }
        WidgetSize.S4x4 -> WFrame(fam.groundP, click, bucket) {
            val half = OngkosLogic.tallBand(inner.height)
            WHeader(R.drawable.ph_coins, fam.accentP, OngkosLogic.TITLE, trailing = { TripsTag(d) })
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { TotalHero(d, inner.width, half) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero(Alignment.BottomCenter) {
                WBars(fr, half * 0.96f, colors, GlanceModifier.fillMaxWidth().fillMaxHeight(), gap = 6.dp, radius = 5.dp, minBar = 6.dp)
            }
            Spacer(GlanceModifier.height(4.dp))
            DayLetters(d)
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WFooter {
                WChip(OngkosLogic.trips(d), fam.boxP, GInk.ink, R.drawable.ph_ticket, fam.accentInkP)
                Spacer(GlanceModifier.defaultWeight())
                val avg = OngkosLogic.avg(d)
                if (avg != null) GText(avg, gsp(W5Layout.SMALL), GInk.ink2, FontWeight.Medium)
            }
        }
    }
}

/** Small "Rp" + the total as hero. */
@Composable
private fun TotalHero(d: OngkosData, w: Dp, band: Dp) {
    val text = OngkosLogic.heroText(d, w, band)
    val sp = OngkosLogic.heroSp(text, w, band)
    Row(verticalAlignment = Alignment.Bottom) {
        GText("Rp", gsp(W5Layout.SMALL, 1f), GInk.ink2, FontWeight.Bold, GlanceModifier.padding(bottom = (sp * 0.17f).dp))
        Spacer(GlanceModifier.width(3.dp))
        WHeroText(text, sp, GInk.ink)
    }
}

@Composable
private fun TripsTag(d: OngkosData) {
    GText(OngkosLogic.tripsShort(d), gsp(W5Layout.SMALL), OngkosLogic.fam.accentInkP, FontWeight.Bold)
}

/** Right column of 4x2: header, bars filling the band, day letters. */
@Composable
private fun ColumnScope.DaysColumn(d: OngkosData, fr: List<Float>, colors: List<ColorProvider>, band: Dp) {
    WHeader(R.drawable.ph_calendar_blank, OngkosLogic.fam.accentP, "Per hari")
    Spacer(GlanceModifier.height(W5Layout.GAP))
    WHero(Alignment.BottomCenter) {
        WBars(fr, band * 0.96f, colors, GlanceModifier.fillMaxWidth().fillMaxHeight(), gap = 4.dp, radius = 4.dp, minBar = 5.dp)
    }
    Spacer(GlanceModifier.height(4.dp))
    DayLetters(d)
}

@Composable
private fun DayLetters(d: OngkosData) {
    val small = gsp(W5Layout.SMALL)
    Row(modifier = GlanceModifier.fillMaxWidth().height(OngkosLogic.AXIS_H), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 7) {
            GText(
                W5Fmt.weekLetters[i], small,
                if (i == d.today) GInk.ink else GInk.ink2,
                if (i == d.today) FontWeight.Bold else FontWeight.Medium,
                modifier = GlanceModifier.defaultWeight(),
                align = TextAlign.Center,
            )
        }
    }
}
