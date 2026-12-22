package app.dowidget.widgets.payung

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dowidget.data.RainOutlook
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PCol
import app.dowidget.widgets.payung.kit.PHeader
import app.dowidget.widgets.payung.kit.PHero
import app.dowidget.widgets.payung.kit.PHeroText
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.PWBars
import app.dowidget.widgets.payung.kit.PWCompact
import app.dowidget.widgets.payung.kit.PWEmpty
import app.dowidget.widgets.payung.kit.PWFrame
import app.dowidget.widgets.payung.kit.PWFrameRow
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.previewSize
import app.dowidget.widgets.payung.kit.psp

private val ChipShape = RoundedCornerShape(12.dp)

/**
 * Compose twin of [PayungContent] for the app's live preview, same layout per size. The verdict rolls in and the
 * hourly bars grow, both in the draw phase only (no recomposition per frame).
 */
@Composable
fun PayungPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val d = remember(snapshot) { PayungData.from(snapshot, System.currentTimeMillis()) }
    PayungPreviewContent(size, d, dark)
}

@Composable
internal fun PayungPreviewContent(size: WidgetSize, d: PayungData, dark: Boolean) {
    val fam = PayungLogic.fam
    val r = d.rain
    if (r == null) {
        PWEmpty(size, fam, dark, R.drawable.ph_umbrella, PayungLogic.TITLE, PayungLogic.EMPTY_WORDS, PayungLogic.EMPTY_CHIP)
        return
    }
    val inner = W5Layout.inner(size.previewSize, size)
    val hs = remember(r) { PayungLogic.hours(r) }
    val fractions = remember(hs) { PayungLogic.fractions(hs) }
    val box = fam.box(dark)
    val colors = remember(hs, dark) { hs.map { if (it >= PayungLogic.RAINY) fam.accent else box } }
    when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> PWCompact(
            size, fam.ground(dark), PayungLogic.discIcon(r),
            if (r.bringUmbrella) fam.accent else box,
            if (r.bringUmbrella) fam.onAccent else PayungLogic.Sun,
            PayungLogic.verdict(r), "Hujan ${PayungLogic.maxChance(r)}%",
            verdictColor(r, dark), W5Colors.ink2(dark),
            trailing = if (hs.isEmpty()) null else {
                { PWBars(fractions, inner.height, colors, Modifier.weight(1f).fillMaxHeight(), gap = 2.dp) }
            },
        )
        WidgetSize.S2x2 -> PWFrame(size, fam.ground(dark)) { PVerdictColumn(d, r, inner.width, inner.height, dark) }
        WidgetSize.S4x2 -> if (hs.isEmpty()) {
            PWFrame(size, fam.ground(dark)) { PVerdictColumn(d, r, inner.width, inner.height, dark) }
        } else {
            val colW = (inner.width - 14.dp) / 2
            PWFrameRow(size, fam.ground(dark)) {
                PCol { PVerdictColumn(d, r, colW, inner.height, dark) }
                Spacer(Modifier.width(14.dp))
                PCol {
                    PHeader(R.drawable.ph_drop, fam.accent, "Per jam", W5Colors.ink2(dark)) { PPeakTag(d, hs, dark) }
                    Spacer(Modifier.height(W5Layout.GAP))
                    PHero(Alignment.BottomCenter) {
                        PWBars(fractions, PayungLogic.barsBand(inner.height) * 0.96f, colors, Modifier.fillMaxSize(), gap = 3.dp)
                    }
                    Spacer(Modifier.height(4.dp))
                    PAxis(d, dark)
                }
            }
        }
        WidgetSize.S4x4 -> PWFrame(size, fam.ground(dark)) {
            val half = PayungLogic.tallBand(inner.height)
            PHeader(
                R.drawable.ph_umbrella, fam.accent, PayungLogic.TITLE, W5Colors.ink2(dark),
                trailing = if (hs.isEmpty()) null else { { PPeakTag(d, hs, dark) } },
            )
            Spacer(Modifier.height(W5Layout.GAP))
            PHero { PVerdictHero(r, inner.width, half, dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PChanceChip(d, r, inner.width, dark)
            Spacer(Modifier.height(W5Layout.GAP))
            PHero(Alignment.BottomCenter) {
                if (hs.isNotEmpty()) PWBars(fractions, half * 0.96f, colors, Modifier.fillMaxSize(), gap = 4.dp, radius = 4.dp)
            }
            Spacer(Modifier.height(W5Layout.GAP))
            PAxis(d, dark)
        }
    }
}

private fun verdictColor(r: RainOutlook, dark: Boolean): Color =
    if (r.bringUmbrella) PayungLogic.fam.accentInk(dark) else W5Colors.ink(dark)

private fun pctColor(pct: Int, dark: Boolean): Color =
    if (pct >= PayungLogic.RAINY) PayungLogic.fam.accentInk(dark) else W5Colors.ink(dark)

@Composable
private fun ColumnScope.PVerdictColumn(d: PayungData, r: RainOutlook, w: Dp, innerH: Dp, dark: Boolean) {
    PHeader(R.drawable.ph_umbrella, PayungLogic.fam.accent, PayungLogic.TITLE, W5Colors.ink2(dark))
    Spacer(Modifier.height(W5Layout.GAP))
    PHero { PVerdictHero(r, w, PayungLogic.band(innerH), dark) }
    Spacer(Modifier.height(W5Layout.GAP))
    PChanceChip(d, r, w, dark)
}

@Composable
private fun PVerdictHero(r: RainOutlook, w: Dp, band: Dp, dark: Boolean) {
    val sp = PayungLogic.heroSp(r, w, band)
    val icon = (sp * 0.85f).dp.coerceIn(18.dp, 52.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        PIcon(PayungLogic.verdictIcon(r), icon, if (r.bringUmbrella) PayungLogic.fam.accent else PayungLogic.Sun)
        Spacer(Modifier.width(8.dp))
        PHeroText(PayungLogic.verdict(r), sp, verdictColor(r, dark))
    }
}

@Composable
private fun PChanceChip(d: PayungData, r: RainOutlook, w: Dp, dark: Boolean) {
    val codes = PayungLogic.chanceChipWidth(d.fromCode, d.toCode) <= w
    val small = psp(W5Layout.SMALL, 1.1f)
    val ink2 = W5Colors.ink2(dark)
    Row(
        Modifier.fillMaxWidth().height(W5Layout.CHIP_H).clip(ChipShape).background(PayungLogic.fam.box(dark)).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (codes) {
            PText(d.fromCode, small, ink2, FontWeight.Medium)
            Spacer(Modifier.width(5.dp))
        }
        PText("${r.chanceNowPct}%", small, pctColor(r.chanceNowPct, dark), FontWeight.Bold, tnum = true)
        Spacer(Modifier.width(6.dp))
        PIcon(R.drawable.ph_arrow_right, 12.dp, ink2)
        Spacer(Modifier.width(6.dp))
        if (codes) {
            PText(d.toCode, small, ink2, FontWeight.Medium)
            Spacer(Modifier.width(5.dp))
        }
        PText("${r.chanceLaterPct}%", small, pctColor(r.chanceLaterPct, dark), FontWeight.Bold, tnum = true)
    }
}

@Composable
private fun PPeakTag(d: PayungData, hs: List<Int>, dark: Boolean) {
    PText(PayungLogic.peakLabel(d.startHour, hs), psp(W5Layout.SMALL), PayungLogic.fam.accentInk(dark), FontWeight.Bold, tnum = true)
}

@Composable
private fun PAxis(d: PayungData, dark: Boolean) {
    val small = psp(W5Layout.SMALL)
    val ink2 = W5Colors.ink2(dark)
    Row(Modifier.fillMaxWidth().height(PayungLogic.AXIS_H), verticalAlignment = Alignment.CenterVertically) {
        PText(PayungLogic.hourLabel(d.startHour, 0), small, ink2, modifier = Modifier.weight(1f), tnum = true)
        PText(PayungLogic.hourLabel(d.startHour, 6), small, ink2, modifier = Modifier.weight(1f), tnum = true, align = TextAlign.Center)
        PText(PayungLogic.hourLabel(d.startHour, 11), small, ink2, modifier = Modifier.weight(1f), tnum = true, align = TextAlign.End)
    }
}
