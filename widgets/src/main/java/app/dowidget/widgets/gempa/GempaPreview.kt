package app.dowidget.widgets.gempa

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.dpSize
import app.dowidget.widgets.kartu.A6Colors
import app.dowidget.widgets.kartu.A6Fmt
import app.dowidget.widgets.kartu.A6PCompact
import app.dowidget.widgets.kartu.A6PEmpty
import app.dowidget.widgets.kartu.A6PFrame
import app.dowidget.widgets.kartu.A6PHeader
import app.dowidget.widgets.kartu.A6PText
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6Rise
import app.dowidget.widgets.kartu.a6psp

/** Compose twin of [GempaContent] at the catalog bucket size; same structure, cheap to compose (one entrance). */
@Composable
fun GempaPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = GempaLogic.fam
    val ink = A6Colors.ink(dark)
    val ink2 = A6Colors.ink2(dark)
    val cell = size.dpSize
    val now = remember { System.currentTimeMillis() }
    val q = snapshot.quake
    if (q == null) {
        A6PEmpty(size, cell, fam.ground(dark), R.drawable.ph_wave_sine, fam.accent, fam.onAccent, GempaLogic.EMPTY, GempaLogic.EMPTY_CHIP, ink, chipColorCompact = ink2)
        return
    }
    val magInk = if (GempaLogic.strong(q)) fam.accentInk(dark) else ink
    val labelInk = if (q.felt) fam.accentInk(dark) else ink2
    if (A6Type.compact(size)) {
        A6PCompact(
            size, cell, fam.ground(dark), R.drawable.ph_wave_sine, fam.accent, fam.onAccent,
            "M" + GempaLogic.mag(q), q.region, magInk, ink2,
            trailing = { A6PText(A6Fmt.agoShort(q.atMillis, now), a6psp(A6Type.LABEL), ink2, FontWeight.Bold, align = TextAlign.End) },
        )
        return
    }
    val pad = A6Type.padDp(size)
    val innerW = cell.width.value - 2 * pad
    val innerH = cell.height.value - 2 * pad
    A6PFrame(cell, fam.ground(dark), pad.dp) {
        when (size) {
            WidgetSize.S4x2 -> Column(Modifier.fillMaxSize()) {
                A6PHeader(R.drawable.ph_wave_sine, fam.accent, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now), ink2)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        PMagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(cell.height.value), "M4,8", (innerW - 12f) / 2f), magInk, ink2)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(fam.box(dark))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        val rows = GempaLogic.stats(q, now).take(if (innerH >= 120f) 3 else 2)
                        rows.forEachIndexed { i, (label, value) ->
                            if (i > 0) Spacer(Modifier.weight(1f))
                            PStatRow(label, value, ink, ink2)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                A6PText(q.region, a6psp(A6Type.LABEL), ink, FontWeight.Bold)
            }
            WidgetSize.S4x4 -> Column(Modifier.fillMaxSize()) {
                A6PHeader(R.drawable.ph_wave_sine, fam.accent, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now), ink2)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PMagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(cell.height.value), "M4,8", innerW), magInk, ink2)
                        A6PText(q.region, a6psp(A6Type.BODY), ink, FontWeight.Bold, maxLines = 2, align = TextAlign.Center)
                    }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(12.dp)) {
                    GempaLogic.stats(q, now).forEachIndexed { i, (label, value) ->
                        if (i > 0) Spacer(Modifier.height(8.dp))
                        PStatRow(label, value, ink, ink2)
                    }
                }
            }
            else -> Column(Modifier.fillMaxSize()) {
                A6PHeader(R.drawable.ph_wave_sine, fam.accent, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now), ink2)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PMagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(cell.height.value), "M4,8", innerW), magInk, ink2)
                        A6PText("Dalam " + GempaLogic.depth(q), a6psp(A6Type.LABEL), ink2, align = TextAlign.Center)
                    }
                }
                A6PText(q.region, a6psp(A6Type.LABEL), ink, FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PMagHero(mag: String, heroSp: Float, color: Color, ink2: Color) {
    Row(Modifier.a6Rise(), verticalAlignment = Alignment.Bottom) {
        A6PText("M", a6psp(A6Type.BODY, 1f), ink2, FontWeight.Bold, modifier = Modifier.padding(bottom = (heroSp * 0.14f).dp))
        Spacer(Modifier.width(2.dp))
        A6PText(mag, a6psp(heroSp, 1f), color, FontWeight.Bold, tnum = true)
    }
}

@Composable
private fun PStatRow(label: String, value: String, ink: Color, ink2: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6PText(label, a6psp(A6Type.LABEL), ink2, modifier = Modifier.weight(1f))
        A6PText(value, a6psp(A6Type.LABEL), ink, FontWeight.Bold, align = TextAlign.End, tnum = true)
    }
}
