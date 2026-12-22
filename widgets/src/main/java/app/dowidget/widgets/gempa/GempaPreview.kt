package app.dowidget.widgets.gempa

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PEmpty
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.psp
import app.dowidget.widgets.payung.kit.reduceMotion

/** Compose twin of [GempaWidget]: magnitude rolls in; the wave icon gives a small tremor (off with reduced motion). */
@Composable
fun GempaPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = GempaLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val q = snapshot.quake
    if (q == null) {
        PEmpty(size, fam, dark, R.drawable.ph_wave_sine, GempaLogic.EMPTY)
        return
    }
    val now = remember { System.currentTimeMillis() }
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_wave_sine, fam.accent, fam.onAccent, "M" + GempaLogic.mag(q), q.region, ink, ink2)
        return
    }
    val wide = size.isWide()
    val reduce = reduceMotion()
    val shake = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "tremor")
        // a short tremor every 3 s, still in between
        val v by t.animateFloat(
            initialValue = 0f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = 3000
                    0f at 0
                    1.6f at 60
                    -1.6f at 120
                    1.2f at 180
                    -1.2f at 240
                    0.5f at 300
                    0f at 360
                },
                RepeatMode.Restart,
            ),
            label = "tremorX",
        )
        v
    }
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PIcon(R.drawable.ph_wave_sine, 16.dp, fam.accent, Modifier.graphicsLayer { translationX = shake * density })
                    Spacer(Modifier.width(6.dp))
                    PText(GempaLogic.label(q), psp(12f), if (q.felt) fam.accentInk(dark) else ink2, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (!wide) PText(W5Fmt.agoShort(q.atMillis, now), psp(12f), ink2)
                }
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    PText("M", psp(15f, 1f), ink2, FontWeight.Bold, modifier = Modifier.padding(bottom = 7.dp))
                    Spacer(Modifier.width(2.dp))
                    PRoll(GempaLogic.mag(q), psp(32f, 1f), if (GempaLogic.strong(q)) fam.accentInk(dark) else ink)
                    if (!wide) {
                        Spacer(Modifier.weight(1f))
                        Column(Modifier.padding(bottom = 6.dp), horizontalAlignment = Alignment.End) {
                            PText(q.depthKm.toString(), psp(15f, 1f), ink, FontWeight.Bold, tnum = true, align = TextAlign.End)
                            PText("km", psp(11f), ink2, align = TextAlign.End)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                PText(q.region, psp(13f), ink, FontWeight.Bold)
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(10.dp)) {
                    Column(Modifier.fillMaxSize()) {
                        PText("Kedalaman", psp(11f), ink2)
                        PRoll("${q.depthKm} km", psp(17f, 1f), ink)
                        Spacer(Modifier.weight(1f))
                        PText("Jam " + W5Fmt.clock(q.atMillis), psp(11f), ink2, tnum = true)
                        PText(W5Fmt.ago(q.atMillis, now), psp(13f), ink, FontWeight.Bold)
                    }
                }
            }
        }
    }
}
