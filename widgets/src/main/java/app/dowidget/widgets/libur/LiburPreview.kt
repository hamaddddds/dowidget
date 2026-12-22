package app.dowidget.widgets.libur

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import app.dowidget.widgets.kartu.A6PCompact
import app.dowidget.widgets.kartu.A6PEmpty
import app.dowidget.widgets.kartu.A6PFrame
import app.dowidget.widgets.kartu.A6PIcon
import app.dowidget.widgets.kartu.A6PPill
import app.dowidget.widgets.kartu.A6PText
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6Rise
import app.dowidget.widgets.kartu.a6psp

/** Compose twin of [LiburContent] at the catalog bucket size; same structure, cheap to compose (one entrance). */
@Composable
fun LiburPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = LiburLogic.fam
    val ink = A6Colors.ink(dark)
    val ink2 = A6Colors.ink2(dark)
    val accentInk = fam.accentInk(dark)
    val cell = size.dpSize
    val now = remember { System.currentTimeMillis() }
    val v = remember(snapshot.nextHoliday, snapshot.profile.nickname) { LiburLogic.view(snapshot.nextHoliday, now, snapshot.profile.nickname) }
    if (v == null) {
        A6PEmpty(size, cell, fam.ground(dark), R.drawable.ph_calendar_star, fam.accent, fam.onAccent, LiburLogic.EMPTY, LiburLogic.EMPTY_CHIP, ink, chipColorCompact = ink2)
        return
    }
    if (A6Type.compact(size)) {
        A6PCompact(
            size, cell, fam.ground(dark), R.drawable.ph_calendar_star, fam.accent, fam.onAccent,
            "${v.day} ${v.month}", LiburLogic.compactLabel(v, size), accentInk, ink2,
            trailing = { A6PPill(v.chip, fam.accent, fam.onAccent) },
        )
        return
    }
    val pad = A6Type.padDp(size)
    val innerW = cell.width.value - 2 * pad
    val tile = if (dark) A6Colors.TileNight else A6Colors.TileDay
    A6PFrame(cell, fam.ground(dark), pad.dp) {
        when (size) {
            WidgetSize.S4x2 -> Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(tile)) {
                    PMonthBand(v.month.uppercase(), 26)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PDayHero(v.day, A6Type.fit(A6Type.hero(cell.height.value), "31", (innerW - 12f) / 2f), v.weekday, ink, ink2)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        A6PPill(v.chip, fam.accent, fam.onAccent)
                        Spacer(Modifier.weight(1f))
                        if (v.h.isCutiBersama) A6PPill("Cuti", fam.box(dark), accentInk)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Column {
                            A6PText(v.h.name, a6psp(A6Type.BODY), ink, FontWeight.Bold, maxLines = 2)
                            A6PText(v.tag, a6psp(A6Type.LABEL), ink2)
                        }
                    }
                    A6PText(v.countdown, a6psp(A6Type.LABEL), accentInk, FontWeight.Bold)
                }
            }
            WidgetSize.S4x4 -> Column(Modifier.fillMaxSize()) {
                PHeader(v, ink2)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tile)) {
                    PMonthBand(v.month.uppercase(), 32)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PDayHero(v.day, A6Type.hero(cell.height.value), v.weekday, ink, ink2)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    A6PText(v.h.name, a6psp(A6Type.BODY), ink, FontWeight.Bold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    A6PText(v.countdown, a6psp(A6Type.LABEL), accentInk, FontWeight.Bold, align = TextAlign.End)
                }
            }
            else -> Column(Modifier.fillMaxSize()) {
                PHeader(v, ink2)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(Modifier.a6Rise(), horizontalAlignment = Alignment.CenterHorizontally) {
                        A6PText(v.day, a6psp(A6Type.fit(A6Type.hero(cell.height.value), "31", innerW), 1f), accentInk, FontWeight.Bold, align = TextAlign.Center, tnum = true)
                        A6PText(v.monthLine, a6psp(A6Type.BODY), ink, FontWeight.Bold, align = TextAlign.Center)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    A6PText(v.h.name, a6psp(A6Type.LABEL), ink, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (v.h.isCutiBersama) {
                        Spacer(Modifier.width(4.dp))
                        A6PPill("Cuti", fam.box(dark), accentInk)
                    }
                }
            }
        }
    }
}

@Composable
private fun PHeader(v: LiburLogic.View, ink2: Color) {
    val fam = LiburLogic.fam
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6PIcon(R.drawable.ph_calendar_star, 16.dp, fam.accent)
        Spacer(Modifier.width(6.dp))
        A6PText(LiburLogic.HEADER, a6psp(A6Type.LABEL), ink2, FontWeight.Bold, modifier = Modifier.weight(1f))
        A6PPill(v.chip, fam.accent, fam.onAccent)
    }
}

@Composable
private fun PMonthBand(text: String, heightDp: Int) {
    val fam = LiburLogic.fam
    Box(Modifier.fillMaxWidth().height(heightDp.dp).background(fam.accent), contentAlignment = Alignment.Center) {
        A6PText(text, a6psp(A6Type.LABEL, 1f), fam.onAccent, FontWeight.Bold, align = TextAlign.Center)
    }
}

@Composable
private fun PDayHero(day: String, heroSp: Float, weekday: String, ink: Color, ink2: Color) {
    Column(Modifier.a6Rise(), horizontalAlignment = Alignment.CenterHorizontally) {
        A6PText(day, a6psp(heroSp, 1f), ink, FontWeight.Bold, align = TextAlign.Center, tnum = true)
        A6PText(weekday, a6psp(A6Type.LABEL), ink2, align = TextAlign.Center)
    }
}
