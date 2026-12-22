package app.dowidget.widgets.udara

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
import app.dowidget.widgets.kartu.A6Aqi
import app.dowidget.widgets.kartu.A6Colors
import app.dowidget.widgets.kartu.A6PBar
import app.dowidget.widgets.kartu.A6PCompact
import app.dowidget.widgets.kartu.A6PDisc
import app.dowidget.widgets.kartu.A6PEmpty
import app.dowidget.widgets.kartu.A6PFrame
import app.dowidget.widgets.kartu.A6PHeader
import app.dowidget.widgets.kartu.A6PIcon
import app.dowidget.widgets.kartu.A6PText
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6Rise
import app.dowidget.widgets.kartu.a6psp

/** Compose twin of [UdaraContent] at the catalog bucket size; same structure, cheap to compose (one entrance). */
@Composable
fun UdaraPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = UdaraLogic.fam
    val ink = A6Colors.ink(dark)
    val ink2 = A6Colors.ink2(dark)
    val cell = size.dpSize
    val a = snapshot.air
    if (a == null) {
        A6PEmpty(size, cell, fam.ground(dark), R.drawable.ph_wind, fam.accent, fam.onAccent, UdaraLogic.EMPTY, UdaraLogic.EMPTY_CHIP, ink, chipColorCompact = ink2)
        return
    }
    val band = A6Aqi.band(a.aqi)
    val bandInk = A6Aqi.ink(band, dark)
    val onBand = A6Aqi.onBand(band)
    if (A6Type.compact(size)) {
        A6PCompact(
            size, cell, fam.ground(dark), R.drawable.ph_wind, band.color, onBand,
            a.aqi.toString(), "AQI · " + band.label, bandInk, ink2,
            trailing = { Box(Modifier.weight(1f)) { PLevelBar(band.index, fam.box(dark)) } },
        )
        return
    }
    val pad = A6Type.padDp(size)
    val innerW = cell.width.value - 2 * pad
    val innerH = cell.height.value - 2 * pad
    A6PFrame(cell, fam.ground(dark), pad.dp) {
        when (size) {
            WidgetSize.S4x2 -> Row(Modifier.fillMaxSize()) {
                val colW = (innerW - 12f) / 2f
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    A6PHeader(R.drawable.ph_wind, band.color, band.label, bandInk)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PAqiHero(a.aqi, A6Type.fit(A6Type.hero(cell.height.value), "999", colW), "AQI", ink, ink2)
                    }
                    PLevelBar(band.index, fam.box(dark))
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(12.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        A6PIcon(UdaraLogic.icon(band), 18.dp, band.color)
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            A6PText(band.advice, a6psp(A6Type.BODY), ink, FontWeight.Bold, maxLines = 2)
                        }
                        A6PText("PM2.5 " + UdaraLogic.pm(a) + " µg/m³", a6psp(A6Type.LABEL), ink2, tnum = true)
                    }
                }
            }
            WidgetSize.S4x4 -> Column(Modifier.fillMaxSize()) {
                A6PHeader(R.drawable.ph_wind, band.color, band.label, bandInk, "PM2.5 " + UdaraLogic.pm(a), ink2)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PAqiHero(a.aqi, A6Type.fit(A6Type.hero(cell.height.value), "999", innerW), "AQI", ink, ink2)
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    A6PDisc(UdaraLogic.icon(band), 32.dp, 18.dp, band.color, onBand)
                    Spacer(Modifier.width(10.dp))
                    A6PText(band.advice, a6psp(A6Type.BODY), ink, FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                PLevelBar(band.index, fam.box(dark))
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    A6PText(A6Aqi.bands.first().label, a6psp(A6Type.LABEL), ink2, modifier = Modifier.weight(1f))
                    A6PText(A6Aqi.bands.last().label, a6psp(A6Type.LABEL), ink2, align = TextAlign.End)
                }
            }
            else -> Column(Modifier.fillMaxSize()) {
                A6PHeader(R.drawable.ph_wind, band.color, band.label, bandInk)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PAqiHero(a.aqi, A6Type.fit(A6Type.hero(cell.height.value), "999", innerW), "AQI · PM " + UdaraLogic.pm(a), ink, ink2)
                        if (innerH >= 200f) {
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(fam.box(dark)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                                A6PText(band.advice, a6psp(A6Type.LABEL), ink, FontWeight.Bold)
                            }
                        }
                    }
                }
                PLevelBar(band.index, fam.box(dark))
            }
        }
    }
}

@Composable
private fun PAqiHero(aqi: Int, heroSp: Float, caption: String, ink: Color, ink2: Color) {
    Column(Modifier.a6Rise(), horizontalAlignment = Alignment.CenterHorizontally) {
        A6PText(aqi.toString(), a6psp(heroSp, 1f), ink, FontWeight.Bold, align = TextAlign.Center, tnum = true)
        A6PText(caption, a6psp(A6Type.LABEL), ink2, align = TextAlign.Center, tnum = true)
    }
}

@Composable
private fun PLevelBar(current: Int, off: Color) {
    Row(Modifier.fillMaxWidth().height(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (b in A6Aqi.bands) {
            val on = b.index == current
            Box(Modifier.weight(1f).padding(horizontal = 1.5.dp), contentAlignment = Alignment.Center) {
                A6PBar(if (on) 12.dp else 6.dp, if (b.index <= current) b.color else off, if (on) 4.dp else 3.dp)
            }
        }
    }
}
