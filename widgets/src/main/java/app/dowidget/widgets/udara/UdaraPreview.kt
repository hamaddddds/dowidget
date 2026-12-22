package app.dowidget.widgets.udara

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.Aqi
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PEmpty
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.psp
import app.dowidget.widgets.payung.kit.reduceMotion
import app.dowidget.widgets.payung.kit.rememberAppeared
import app.dowidget.widgets.payung.kit.w5Spring

/** Compose twin of [UdaraWidget]: AQI rolls in, level steps rise one after another up to the current band. */
@Composable
fun UdaraPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = UdaraLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val a = snapshot.air
    if (a == null) {
        PEmpty(size, fam, dark, R.drawable.ph_wind, UdaraLogic.EMPTY)
        return
    }
    val band = Aqi.band(a.aqi)
    val bandInk = Aqi.ink(band, dark)
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_wind, band.color, Color.White, "AQI ${a.aqi}", band.label, bandInk, ink2)
        return
    }
    val wide = size.isWide()
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PIcon(R.drawable.ph_wind, 16.dp, band.color)
                    Spacer(Modifier.width(6.dp))
                    PText(band.label, psp(12f), bandInk, FontWeight.Bold)
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    PRoll(a.aqi.toString(), psp(32f, 1f), ink)
                    Spacer(Modifier.width(4.dp))
                    PText("AQI", psp(11f), ink2, FontWeight.Bold, modifier = Modifier.padding(bottom = 7.dp))
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PLevelBar(band.index, dark, Modifier.weight(1f))
                    if (!wide) {
                        Spacer(Modifier.width(6.dp))
                        PText("PM " + UdaraLogic.pm(a), psp(11f), ink2, FontWeight.Bold, tnum = true)
                    }
                }
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(12.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        PIcon(if (band.index >= 2) R.drawable.ph_warning else R.drawable.ph_leaf, 18.dp, band.color)
                        Spacer(Modifier.height(4.dp))
                        PText(band.advice, psp(15f), ink, FontWeight.Bold, maxLines = 2)
                        Spacer(Modifier.weight(1f))
                        PText("PM2.5 " + UdaraLogic.pm(a) + " µg", psp(11f), ink2, FontWeight.Bold, tnum = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PLevelBar(current: Int, dark: Boolean, modifier: Modifier) {
    val reduce = reduceMotion()
    Row(modifier.height(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (b in Aqi.bands) {
            val lit = b.index <= current
            val appeared = rememberAppeared(Unit, delayMs = 60L * b.index)
            val target = if (b.index == current && appeared) 12.dp else 6.dp
            val h by animateDpAsState(target, if (reduce) tween(150) else w5Spring(), label = "level")
            Box(Modifier.weight(1f).padding(horizontal = 1.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(if (b.index == current) 4.dp else 3.dp))
                        .background(if (lit && appeared) b.color else UdaraLogic.fam.box(dark)),
                )
            }
        }
    }
}
