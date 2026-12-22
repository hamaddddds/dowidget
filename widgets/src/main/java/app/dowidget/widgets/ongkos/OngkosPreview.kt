package app.dowidget.widgets.ongkos

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PChip
import app.dowidget.widgets.payung.kit.PCol
import app.dowidget.widgets.payung.kit.PFooter
import app.dowidget.widgets.payung.kit.PHeader
import app.dowidget.widgets.payung.kit.PHero
import app.dowidget.widgets.payung.kit.PHeroText
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.PWBars
import app.dowidget.widgets.payung.kit.PWCompact
import app.dowidget.widgets.payung.kit.PWEmpty
import app.dowidget.widgets.payung.kit.PWFrame
import app.dowidget.widgets.payung.kit.PWFrameRow
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.previewSize
import app.dowidget.widgets.payung.kit.psp

/** Compose twin of [OngkosContent]: same layout per size; the total rolls in, day bars grow (draw phase only). */
@Composable
fun OngkosPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val d = remember(snapshot) { OngkosData.from(snapshot, System.currentTimeMillis()) }
    OngkosPreviewContent(size, d, dark)
}

@Composable
internal fun OngkosPreviewContent(size: WidgetSize, d: OngkosData, dark: Boolean) {
    val fam = OngkosLogic.fam
    if (d.empty) {
        PWEmpty(size, fam, dark, R.drawable.ph_coins, OngkosLogic.TITLE, OngkosLogic.EMPTY_WORDS, OngkosLogic.EMPTY_CHIP)
        return
    }
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val inner = W5Layout.inner(size.previewSize, size)
    val fr = remember(d) { OngkosLogic.fractions(d) }
    val colors = remember(d, dark) {
        val past = fam.accent.copy(alpha = 0.55f)
        d.days.mapIndexed { i, v -> if (v <= 0) fam.box(dark) else if (i == d.today) fam.accent else past }
    }
    when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> PWCompact(
            size, fam.ground(dark), R.drawable.ph_coins, fam.accent, fam.onAccent,
            OngkosLogic.total(d), OngkosLogic.trips(d), ink, ink2,
            trailing = { PWBars(fr, inner.height, colors, Modifier.weight(1f).fillMaxHeight(), gap = 3.dp, minBar = 5.dp) },
        )
        WidgetSize.S2x2 -> PWFrame(size, fam.ground(dark)) {
            PHeader(R.drawable.ph_coins, fam.accent, OngkosLogic.TITLE, ink2) { PTripsTag(d, dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PHero { PTotalHero(d, inner.width, OngkosLogic.band(inner.height), dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PWBars(fr, OngkosLogic.SPARK_H, colors, Modifier.fillMaxWidth().height(OngkosLogic.SPARK_H), gap = 3.dp, minBar = 4.dp)
        }
        WidgetSize.S4x2 -> {
            val colW = (inner.width - 14.dp) / 2
            PWFrameRow(size, fam.ground(dark)) {
                PCol {
                    PHeader(R.drawable.ph_coins, fam.accent, OngkosLogic.TITLE, ink2)
                    Spacer(Modifier.height(W5Layout.GAP))
                    PHero { PTotalHero(d, colW, OngkosLogic.band(inner.height), dark) }
                    Spacer(Modifier.height(W5Layout.GAP))
                    PChip(OngkosLogic.trips(d), fam.box(dark), ink, R.drawable.ph_ticket, fam.accentInk(dark))
                }
                Spacer(Modifier.width(14.dp))
                PCol { PDaysColumn(d, fr, colors, OngkosLogic.barsBand(inner.height), dark) }
            }
        }
        WidgetSize.S4x4 -> PWFrame(size, fam.ground(dark)) {
            val half = OngkosLogic.tallBand(inner.height)
            PHeader(R.drawable.ph_coins, fam.accent, OngkosLogic.TITLE, ink2) { PTripsTag(d, dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PHero { PTotalHero(d, inner.width, half, dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PHero(Alignment.BottomCenter) {
                PWBars(fr, half * 0.96f, colors, Modifier.fillMaxSize(), gap = 6.dp, radius = 5.dp, minBar = 6.dp)
            }
            Spacer(Modifier.height(4.dp))
            PDayLetters(d, dark)
            Spacer(Modifier.height(W5Layout.GAP))
            PFooter {
                PChip(OngkosLogic.trips(d), fam.box(dark), ink, R.drawable.ph_ticket, fam.accentInk(dark))
                Spacer(Modifier.weight(1f))
                val avg = OngkosLogic.avg(d)
                if (avg != null) PText(avg, psp(W5Layout.SMALL), ink2, tnum = true)
            }
        }
    }
}

@Composable
private fun PTotalHero(d: OngkosData, w: Dp, band: Dp, dark: Boolean) {
    val text = OngkosLogic.heroText(d, w, band)
    val sp = OngkosLogic.heroSp(text, w, band)
    Row(verticalAlignment = Alignment.Bottom) {
        PText("Rp", psp(W5Layout.SMALL, 1f), W5Colors.ink2(dark), FontWeight.Bold, Modifier.padding(bottom = (sp * 0.17f).dp))
        Spacer(Modifier.width(3.dp))
        PHeroText(text, sp, W5Colors.ink(dark))
    }
}

@Composable
private fun PTripsTag(d: OngkosData, dark: Boolean) {
    PText(OngkosLogic.tripsShort(d), psp(W5Layout.SMALL), OngkosLogic.fam.accentInk(dark), FontWeight.Bold, tnum = true)
}

@Composable
private fun ColumnScope.PDaysColumn(d: OngkosData, fr: List<Float>, colors: List<Color>, band: Dp, dark: Boolean) {
    PHeader(R.drawable.ph_calendar_blank, OngkosLogic.fam.accent, "Per hari", W5Colors.ink2(dark))
    Spacer(Modifier.height(W5Layout.GAP))
    PHero(Alignment.BottomCenter) {
        PWBars(fr, band * 0.96f, colors, Modifier.fillMaxSize(), gap = 4.dp, radius = 4.dp, minBar = 5.dp)
    }
    Spacer(Modifier.height(4.dp))
    PDayLetters(d, dark)
}

@Composable
private fun PDayLetters(d: OngkosData, dark: Boolean) {
    val small = psp(W5Layout.SMALL)
    Row(Modifier.fillMaxWidth().height(OngkosLogic.AXIS_H), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 7) {
            PText(
                W5Fmt.weekLetters[i], small,
                if (i == d.today) W5Colors.ink(dark) else W5Colors.ink2(dark),
                if (i == d.today) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f),
                align = TextAlign.Center,
            )
        }
    }
}
