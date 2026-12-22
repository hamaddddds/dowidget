package app.dowidget.widgets.tj

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dowidget.data.TjInfo
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PCol
import app.dowidget.widgets.payung.kit.PFooter
import app.dowidget.widgets.payung.kit.PHeader
import app.dowidget.widgets.payung.kit.PHero
import app.dowidget.widgets.payung.kit.PHeroText
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.PWCompact
import app.dowidget.widgets.payung.kit.PWEmpty
import app.dowidget.widgets.payung.kit.PWFrame
import app.dowidget.widgets.payung.kit.PWFrameRow
import app.dowidget.widgets.payung.kit.TjColors
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.popIn
import app.dowidget.widgets.payung.kit.previewSize
import app.dowidget.widgets.payung.kit.psp

private val BadgeShape = RoundedCornerShape(12.dp)

/** Compose twin of [TjContent]: same layout per size, badges pop in, the headway rolls in. */
@Composable
fun TjPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    TjPreviewContent(size, snapshot.tj, dark)
}

@Composable
internal fun TjPreviewContent(size: WidgetSize, t: TjInfo?, dark: Boolean) {
    val fam = TjLogic.fam
    if (t == null) {
        PWEmpty(size, fam, dark, R.drawable.ph_bus, TjLogic.TITLE, TjLogic.EMPTY, TjLogic.EMPTY_CHIP)
        return
    }
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val inner = W5Layout.inner(size.previewSize, size)
    when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> {
            val row = remember(t, size) { TjLogic.badgesFor(t.routes, inner.width * 0.4f, 3) }
            PWCompact(
                size, fam.ground(dark), R.drawable.ph_bus, fam.accent, fam.onAccent,
                TjLogic.compactValue(t), t.halteName, ink, ink2,
                trailing = {
                    Spacer(Modifier.weight(1f))
                    PBadgeRow(row, dark, 0)
                },
            )
        }
        WidgetSize.S2x2 -> {
            val row = remember(t) { TjLogic.badgesFor(t.routes, inner.width) }
            PWFrame(size, fam.ground(dark)) {
                PHeader(R.drawable.ph_bus, fam.accent, t.halteName, ink)
                Spacer(Modifier.height(W5Layout.GAP))
                PHero { PHeadwayHero(t, inner.width, TjLogic.band(inner.height), dark) }
                Spacer(Modifier.height(W5Layout.GAP))
                PFooter(Arrangement.Center) { PBadgeRow(row, dark, 1) }
            }
        }
        WidgetSize.S4x2 -> {
            val colW = (inner.width - 14.dp) / 2
            val rows = remember(t) { TjLogic.badgeRows(t.routes, colW) }
            PWFrameRow(size, fam.ground(dark)) {
                PCol {
                    PHeader(R.drawable.ph_bus, fam.accent, t.halteName, ink)
                    Spacer(Modifier.height(W5Layout.GAP))
                    PHero { PHeadwayHero(t, colW, TjLogic.band(inner.height), dark) }
                    Spacer(Modifier.height(W5Layout.GAP))
                    PBusesRow(t, dark)
                }
                Spacer(Modifier.width(14.dp))
                PCol {
                    PHeader(R.drawable.ph_path, fam.accent, "Rute di sini", ink2)
                    Spacer(Modifier.height(W5Layout.GAP))
                    PHero { PBadgeGrid(rows, dark) }
                }
            }
        }
        WidgetSize.S4x4 -> {
            val rows = remember(t) { TjLogic.badgeRows(t.routes, inner.width) }
            PWFrame(size, fam.ground(dark)) {
                PHeader(R.drawable.ph_bus, fam.accent, t.halteName, ink)
                Spacer(Modifier.height(W5Layout.GAP))
                PHero { PHeadwayHero(t, inner.width, TjLogic.tallBand(inner.height), dark) }
                Spacer(Modifier.height(W5Layout.GAP))
                PHero { PBadgeGrid(rows, dark) }
                Spacer(Modifier.height(W5Layout.GAP))
                PBusesRow(t, dark)
            }
        }
    }
}

@Composable
private fun PHeadwayHero(t: TjInfo, w: Dp, band: Dp, dark: Boolean) {
    val sp = TjLogic.heroSp(t, w, band)
    val drop = (sp * 0.16f).dp
    val small = psp(W5Layout.SMALL)
    val ink2 = W5Colors.ink2(dark)
    Row(verticalAlignment = Alignment.Bottom) {
        if (TjLogic.showPrefix(w)) {
            PText("tiap ~", small, ink2, modifier = Modifier.padding(bottom = drop))
            Spacer(Modifier.width(4.dp))
        }
        PHeroText(TjLogic.headway(t), sp, W5Colors.ink(dark))
        Spacer(Modifier.width(4.dp))
        PText("mnt", small, ink2, modifier = Modifier.padding(bottom = drop))
    }
}

@Composable
private fun PBadgeGrid(rows: List<List<String>>, dark: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        var start = 0
        for ((i, row) in rows.withIndex()) {
            if (i > 0) Spacer(Modifier.height(6.dp))
            PBadgeRow(row, dark, start)
            start += row.size
        }
    }
}

@Composable
private fun PBadgeRow(badges: List<String>, dark: Boolean, startIndex: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        badges.take(5).forEachIndexed { i, b ->
            if (i > 0) Spacer(Modifier.width(4.dp))
            val over = TjLogic.isOverflow(b)
            Box(
                Modifier.popIn(startIndex + i).height(TjLogic.BADGE_H).clip(BadgeShape)
                    .background(if (over) TjLogic.fam.box(dark) else TjColors.bg(b)).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                PText(b, psp(W5Layout.SMALL, 1.1f), if (over) W5Colors.ink(dark) else TjColors.fg(b), FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PBusesRow(t: TjInfo, dark: Boolean) {
    val n = TjLogic.busesIn30(t)
    val ink2 = W5Colors.ink2(dark)
    Row(Modifier.height(TjLogic.BADGE_H), verticalAlignment = Alignment.CenterVertically) {
        if (n == 0) {
            PText("Jadwal belum ada", psp(W5Layout.SMALL), ink2)
        } else {
            for (i in 0 until n) PIcon(R.drawable.ph_bus, 16.dp, TjLogic.fam.accent, Modifier.popIn(4 + i))
            Spacer(Modifier.width(6.dp))
            PText("/30 mnt", psp(W5Layout.SMALL), ink2)
        }
    }
}
