package app.dowidget.widgets.payung

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
import app.dowidget.data.RainOutlook
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.WBars
import app.dowidget.widgets.payung.kit.WCol
import app.dowidget.widgets.payung.kit.WCompact
import app.dowidget.widgets.payung.kit.WEmpty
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
import java.util.Locale

/**
 * Bawa Payung? Big yes/no verdict with a weather icon, rain chance at the origin now and at the destination later,
 * and 12 hourly bars on 4x1 / 4x2 / 4x4. SizeMode.Exact: every layout fills the real cell.
 */
class PayungWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            PayungContent(PayungData.from(snap, System.currentTimeMillis()))
        }
    }
}

class PayungWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PayungWidget()
}

/** Everything the Payung layouts draw; built from the snapshot (widget, preview) or by a render case. */
internal data class PayungData(
    val rain: RainOutlook?,
    val fromCode: String,
    val toCode: String,
    val startHour: Int,     // hour of day of the first hourly bar
) {
    companion object {
        fun from(snap: WidgetSnapshot, now: Long) =
            PayungData(snap.rain, snap.route.from.code, snap.route.to.code, W5Fmt.hourOf(now))
    }
}

/** Shared by the Glance widget and its Compose preview. */
internal object PayungLogic {
    val fam = W5Colors.Payung
    val Sun = Color(0xFFFF9F0A)
    const val RAINY = 50
    const val TITLE = "Bawa payung?"
    const val EMPTY_WORDS = "Cuaca belum ada"
    const val EMPTY_CHIP = "Buka app"
    val AXIS_H: Dp = 17.dp

    fun verdict(r: RainOutlook) = if (r.bringUmbrella) "Bawa" else "Aman"
    fun verdictIcon(r: RainOutlook) = if (r.bringUmbrella) R.drawable.ph_cloud_rain else R.drawable.ph_sun
    fun discIcon(r: RainOutlook) = if (r.bringUmbrella) R.drawable.ph_umbrella else R.drawable.ph_sun
    fun maxChance(r: RainOutlook) = maxOf(r.chanceNowPct, r.chanceLaterPct)
    fun hours(r: RainOutlook): List<Int> = r.hourlyPct.take(12).map { it.coerceIn(0, 100) }
    fun fractions(hs: List<Int>): List<Float> = hs.map { it / 100f }
    fun peakOffset(hs: List<Int>): Int = hs.withIndex().maxByOrNull { it.value }?.index ?: 0
    fun hourLabel(startHour: Int, plus: Int): String = String.format(Locale.US, "%02d", (startHour + plus) % 24)
    fun peakLabel(startHour: Int, hs: List<Int>): String = hourLabel(startHour, peakOffset(hs)) + ".00"

    /** Width the chance chip needs with station codes; without them it reads "20% -> 60%". */
    fun chanceChipWidth(from: String, to: String): Dp {
        val pct = W5Layout.textW(8, W5Layout.SMALL, 0.62f)
        val codes = W5Layout.textW(from.length + to.length, W5Layout.SMALL, 0.66f) + 10.dp
        return pct + codes + 24.dp + 20.dp
    }

    /** Hero band of a column with header + chip footer. */
    fun band(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - W5Layout.CHIP_H - W5Layout.GAP * 2

    /** Bars band of the "Per jam" column (header + axis row). */
    fun barsBand(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - W5Layout.GAP - AXIS_H - 4.dp

    /** 4x4: verdict band and bars band share what is left equally. */
    fun tallBand(innerH: Dp): Dp = (innerH - W5Layout.HEADER_H - W5Layout.CHIP_H - AXIS_H - W5Layout.GAP * 4) / 2

    fun heroSp(r: RainOutlook, w: Dp, band: Dp): Float = W5Layout.heroSp(w * 0.66f, band, verdict(r).length)
}

@Composable
internal fun PayungContent(d: PayungData) {
    val fam = PayungLogic.fam
    val context = LocalContext.current
    val room = rememberRoom()
    val bucket = room.bucket
    val inner = room.inner
    val click = openAppAction(context, "payung")
    val r = d.rain
    if (r == null) {
        WEmpty(bucket, room.size, fam, click, R.drawable.ph_umbrella, PayungLogic.TITLE, PayungLogic.EMPTY_WORDS, PayungLogic.EMPTY_CHIP)
        return
    }
    val hs = PayungLogic.hours(r)
    when (bucket) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> WCompact(
            bucket, room.size, fam.groundP, click, PayungLogic.discIcon(r),
            if (r.bringUmbrella) fam.accentP else fam.boxP,
            if (r.bringUmbrella) fam.onAccentP else cp(PayungLogic.Sun),
            PayungLogic.verdict(r), "Hujan ${PayungLogic.maxChance(r)}%",
            valueColor = verdictColor(r),
            trailing = if (hs.isEmpty()) null else {
                {
                    WBars(
                        PayungLogic.fractions(hs), inner.height, hs.map { barColor(it) },
                        GlanceModifier.defaultWeight().fillMaxHeight(), gap = 2.dp,
                    )
                }
            },
        )
        WidgetSize.S2x2 -> WFrame(fam.groundP, click, bucket) { VerdictColumn(d, r, inner.width, inner.height) }
        WidgetSize.S4x2 -> if (hs.isEmpty()) {
            WFrame(fam.groundP, click, bucket) { VerdictColumn(d, r, inner.width, inner.height) }
        } else {
            val colW = (inner.width - 14.dp) / 2
            WFrameRow(fam.groundP, click, bucket) {
                WCol { VerdictColumn(d, r, colW, inner.height) }
                Spacer(GlanceModifier.width(14.dp))
                WCol { HourlyColumn(d, hs, inner.height) }
            }
        }
        WidgetSize.S4x4 -> WFrame(fam.groundP, click, bucket) {
            val half = PayungLogic.tallBand(inner.height)
            WHeader(
                R.drawable.ph_umbrella, fam.accentP, PayungLogic.TITLE,
                trailing = if (hs.isEmpty()) null else { { PeakTag(d, hs) } },
            )
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { VerdictHero(r, inner.width, half) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            ChanceChip(d, r, inner.width)
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero(Alignment.BottomCenter) {
                if (hs.isNotEmpty()) {
                    WBars(
                        PayungLogic.fractions(hs), half * 0.96f, hs.map { barColor(it) },
                        GlanceModifier.fillMaxWidth().fillMaxHeight(), gap = 4.dp, radius = 4.dp,
                    )
                }
            }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            Axis(d)
        }
    }
}

private fun verdictColor(r: RainOutlook): ColorProvider = if (r.bringUmbrella) PayungLogic.fam.accentInkP else GInk.ink

private fun barColor(pct: Int): ColorProvider =
    if (pct >= PayungLogic.RAINY) PayungLogic.fam.accentP else PayungLogic.fam.boxP

private fun pctColor(pct: Int): ColorProvider = if (pct >= PayungLogic.RAINY) PayungLogic.fam.accentInkP else GInk.ink

/** Header / verdict hero / chance chip: the whole 2x2, or the left column of 4x2. */
@Composable
private fun ColumnScope.VerdictColumn(d: PayungData, r: RainOutlook, w: Dp, innerH: Dp) {
    WHeader(R.drawable.ph_umbrella, PayungLogic.fam.accentP, PayungLogic.TITLE)
    Spacer(GlanceModifier.height(W5Layout.GAP))
    WHero { VerdictHero(r, w, PayungLogic.band(innerH)) }
    Spacer(GlanceModifier.height(W5Layout.GAP))
    ChanceChip(d, r, w)
}

/** Weather icon + "Bawa"/"Aman", sized from the real band. */
@Composable
private fun VerdictHero(r: RainOutlook, w: Dp, band: Dp) {
    val sp = PayungLogic.heroSp(r, w, band)
    val icon = (sp * 0.85f).dp.coerceIn(18.dp, 52.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        GIcon(PayungLogic.verdictIcon(r), icon, if (r.bringUmbrella) PayungLogic.fam.accentP else cp(PayungLogic.Sun))
        Spacer(GlanceModifier.width(8.dp))
        WHeroText(PayungLogic.verdict(r), sp, verdictColor(r))
    }
}

/** One full-width chip: "KRI 20% -> SUD 60%" (codes dropped when the column is narrow). */
@Composable
private fun ChanceChip(d: PayungData, r: RainOutlook, w: Dp) {
    val codes = PayungLogic.chanceChipWidth(d.fromCode, d.toCode) <= w
    val small = gsp(W5Layout.SMALL, 1.1f)
    Box(
        modifier = GlanceModifier.fillMaxWidth().height(W5Layout.CHIP_H).cornerRadius(12.dp)
            .background(PayungLogic.fam.boxP).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (codes) {
                GText(d.fromCode, small, GInk.ink2, FontWeight.Medium)
                Spacer(GlanceModifier.width(5.dp))
            }
            GText("${r.chanceNowPct}%", small, pctColor(r.chanceNowPct), FontWeight.Bold)
            Spacer(GlanceModifier.width(6.dp))
            GIcon(R.drawable.ph_arrow_right, 12.dp, GInk.ink2)
            Spacer(GlanceModifier.width(6.dp))
            if (codes) {
                GText(d.toCode, small, GInk.ink2, FontWeight.Medium)
                Spacer(GlanceModifier.width(5.dp))
            }
            GText("${r.chanceLaterPct}%", small, pctColor(r.chanceLaterPct), FontWeight.Bold)
        }
    }
}

/** Right column of 4x2: "Per jam" header with the peak hour, bars filling the band, hour axis. */
@Composable
private fun ColumnScope.HourlyColumn(d: PayungData, hs: List<Int>, innerH: Dp) {
    WHeader(R.drawable.ph_drop, PayungLogic.fam.accentP, "Per jam", trailing = { PeakTag(d, hs) })
    Spacer(GlanceModifier.height(W5Layout.GAP))
    WHero(Alignment.BottomCenter) {
        WBars(
            PayungLogic.fractions(hs), PayungLogic.barsBand(innerH) * 0.96f, hs.map { barColor(it) },
            GlanceModifier.fillMaxWidth().fillMaxHeight(), gap = 3.dp,
        )
    }
    Spacer(GlanceModifier.height(4.dp))
    Axis(d)
}

@Composable
private fun PeakTag(d: PayungData, hs: List<Int>) {
    GText(PayungLogic.peakLabel(d.startHour, hs), gsp(W5Layout.SMALL), PayungLogic.fam.accentInkP, FontWeight.Bold)
}

@Composable
private fun Axis(d: PayungData) {
    val small = gsp(W5Layout.SMALL)
    Row(modifier = GlanceModifier.fillMaxWidth().height(PayungLogic.AXIS_H), verticalAlignment = Alignment.CenterVertically) {
        GText(PayungLogic.hourLabel(d.startHour, 0), small, GInk.ink2, modifier = GlanceModifier.defaultWeight())
        GText(PayungLogic.hourLabel(d.startHour, 6), small, GInk.ink2, modifier = GlanceModifier.defaultWeight(), align = TextAlign.Center)
        GText(PayungLogic.hourLabel(d.startHour, 11), small, GInk.ink2, modifier = GlanceModifier.defaultWeight(), align = TextAlign.End)
    }
}
