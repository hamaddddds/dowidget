package app.dowidget.widgets.tj

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PEmpty
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PPill
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.TjColors
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.popIn
import app.dowidget.widgets.payung.kit.psp

/** Compose twin of [TjWidget]: badges pop in one by one, the headway rolls in. */
@Composable
fun TjPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = TjLogic.fam
    val t = snapshot.tj
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    if (t == null) {
        PEmpty(size, fam, dark, R.drawable.ph_bus, TjLogic.EMPTY)
        return
    }
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_bus, fam.accent, fam.onAccent,
            t.headwayMinutes?.let { "~$it mnt" } ?: t.halteName, t.halteName, ink, ink2)
        return
    }
    val wide = size.isWide()
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PIcon(R.drawable.ph_bus, 16.dp, fam.accent)
                    Spacer(Modifier.width(6.dp))
                    PText(t.halteName, psp(13f), ink, FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                PBadgeRow(TjLogic.badges(t.routes, if (wide) 2 else 3, if (wide) 5 else 6), dark, 0)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    PText("tiap ~", psp(12f), ink2, modifier = Modifier.padding(bottom = 6.dp))
                    PRoll(TjLogic.headway(t), psp(32f, 1f), ink)
                    Spacer(Modifier.width(3.dp))
                    PText("mnt", psp(12f), ink2, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    PText("Rute di sini", psp(12f), ink2)
                    Spacer(Modifier.height(6.dp))
                    val all = TjLogic.badges(t.routes, 6, 14)
                    PBadgeRow(all.take(3), dark, 3)
                    if (all.size > 3) {
                        Spacer(Modifier.height(4.dp))
                        PBadgeRow(all.drop(3), dark, 6)
                    }
                    Spacer(Modifier.weight(1f))
                    val n = TjLogic.busesIn30(t)
                    if (n > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            repeat(n) { i -> PIcon(R.drawable.ph_bus, 14.dp, fam.accent, Modifier.popIn(8 + i)) }
                            Spacer(Modifier.width(5.dp))
                            PText("/30 mnt", psp(11f), ink2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PBadgeRow(badges: List<String>, dark: Boolean, startIndex: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        badges.forEachIndexed { i, b ->
            val m = Modifier.popIn(startIndex + i)
            if (TjLogic.isOverflow(b)) {
                PPill(b, TjLogic.fam.box(dark), W5Colors.ink(dark), 12f, 7.dp, m)
            } else {
                PPill(b, TjColors.bg(b), TjColors.fg(b), 12f, 7.dp, m)
            }
            if (i < badges.size - 1) Spacer(Modifier.width(4.dp))
        }
    }
}
