package app.dowidget.widgets.payung

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PBars
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PEmpty
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PLabel
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.psp

/** Compose twin of [PayungWidget] for the app's live preview: verdict and chances roll in, hourly bars grow. */
@Composable
fun PayungPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = PayungLogic.fam
    val r = snapshot.rain
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    if (r == null) {
        PEmpty(size, fam, dark, R.drawable.ph_umbrella, PayungLogic.EMPTY)
        return
    }
    if (size.isCompact()) {
        PCompact(
            size, fam.ground(dark), R.drawable.ph_umbrella, fam.accent, fam.onAccent, PayungLogic.verdict(r),
            "Hujan ${PayungLogic.maxChance(r)}%", if (r.bringUmbrella) fam.accentInk(dark) else ink, ink2,
        )
        return
    }
    val wide = size.isWide()
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                PLabel(R.drawable.ph_umbrella, fam.accent, "Bawa payung?", ink2)
                Spacer(Modifier.height(2.dp))
                PRoll(PayungLogic.verdict(r), psp(32f, 1f), if (r.bringUmbrella) fam.accentInk(dark) else ink)
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PChance(snapshot.route.from.code, r.chanceNowPct, dark, Modifier.weight(1f))
                    PIcon(R.drawable.ph_arrow_right, 12.dp, ink2)
                    Spacer(Modifier.width(8.dp))
                    PChance(snapshot.route.to.code, r.chanceLaterPct, dark, Modifier.weight(1f))
                }
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val hs = remember(r) { PayungLogic.hours(r) }
                    val now = remember { System.currentTimeMillis() }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PText("Per jam", psp(12f), ink2, modifier = Modifier.weight(1f))
                        PIcon(R.drawable.ph_drop, 12.dp, fam.accent)
                        Spacer(Modifier.width(3.dp))
                        PText(PayungLogic.hourLabel(now, PayungLogic.peakOffset(r)) + ".00", psp(12f), fam.accentInk(dark), FontWeight.Bold, tnum = true)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (hs.isEmpty()) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        PBars(
                            heights = hs.map { PayungLogic.barHeight(it, PayungLogic.BAR_MAX) },
                            colors = hs.map { if (it >= PayungLogic.RAINY) fam.accent else fam.box(dark) },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            gap = 3.dp,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PText(PayungLogic.hourLabel(now, 0), psp(10f), ink2, tnum = true)
                        PText(PayungLogic.hourLabel(now, 6), psp(10f), ink2, tnum = true)
                        PText(PayungLogic.hourLabel(now, 11), psp(10f), ink2, tnum = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PChance(code: String, pct: Int, dark: Boolean, modifier: Modifier) {
    val fam = PayungLogic.fam
    Column(modifier) {
        PRoll("$pct%", psp(17f, 1f), if (pct >= PayungLogic.RAINY) fam.accentInk(dark) else W5Colors.ink(dark))
        PText(code, psp(11f), W5Colors.ink2(dark))
    }
}
