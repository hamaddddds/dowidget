package app.dowidget.widgets.ongkos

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.PBars
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PLabel
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.psp
import androidx.compose.ui.text.style.TextAlign

/** Compose twin of [OngkosWidget]: the total rolls in, day bars grow with a stagger. */
@Composable
fun OngkosPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = OngkosLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_coins, fam.accent, fam.onAccent,
            "Rp" + OngkosLogic.total(snapshot), OngkosLogic.trips(snapshot), ink, ink2)
        return
    }
    val wide = size.isWide()
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                PLabel(R.drawable.ph_coins, fam.accent, "Minggu ini", ink2)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    PText("Rp", psp(13f, 1f), ink2, FontWeight.Bold, modifier = Modifier.padding(bottom = 7.dp))
                    Spacer(Modifier.width(2.dp))
                    PRoll(OngkosLogic.total(snapshot), psp(32f, 1f), ink)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.clip(RoundedCornerShape(50)).background(fam.box(dark)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PIcon(R.drawable.ph_ticket, 13.dp, fam.accentInk(dark))
                        Spacer(Modifier.width(4.dp))
                        PText(OngkosLogic.trips(snapshot), psp(12f), ink, FontWeight.Bold, tnum = true)
                    }
                }
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                val now = remember { System.currentTimeMillis() }
                val days = remember(snapshot) { OngkosLogic.days(snapshot, now) }
                val max = days.maxOrNull() ?: 0
                val today = W5Fmt.todayIndex(now)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    PBars(
                        heights = days.map { OngkosLogic.barHeight(it, max) },
                        colors = days.map { if (it > 0) fam.accent else fam.box(dark) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        gap = 4.dp,
                        radius = 4.dp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        for (d in 0 until 7) {
                            PText(
                                W5Fmt.weekLetters[d], psp(10f),
                                if (d == today) ink else ink2,
                                if (d == today) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                align = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
