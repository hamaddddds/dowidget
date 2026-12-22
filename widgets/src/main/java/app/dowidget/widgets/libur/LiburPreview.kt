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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import app.dowidget.widgets.payung.kit.PPill
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.popIn
import app.dowidget.widgets.payung.kit.psp

/** Compose twin of [LiburWidget]: the day number rolls in, the calendar page pops in. */
@Composable
fun LiburPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = LiburLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val now = remember { System.currentTimeMillis() }
    val v = remember(snapshot.nextHoliday) { LiburLogic.view(snapshot.nextHoliday, now) }
    if (v == null) {
        PEmpty(size, fam, dark, R.drawable.ph_calendar_star, LiburLogic.EMPTY)
        return
    }
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_calendar_star, fam.accent, fam.onAccent,
            "${v.day} ${v.month}", "${v.chip} · ${v.h.name}", ink, ink2)
        return
    }
    PFrame(size, fam.ground(dark)) {
        if (size.isWide()) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.popIn(0).width(92.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                        .background(if (dark) LiburLogic.TileNight else LiburLogic.TileDay),
                ) {
                    Box(Modifier.fillMaxWidth().height(26.dp).background(fam.accent), contentAlignment = Alignment.Center) {
                        PText(v.month.uppercase(), psp(12f, 1f), fam.onAccent, FontWeight.Bold)
                    }
                    Column(
                        Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PRoll(v.day, psp(36f, 1f), ink)
                        PText(v.weekday, psp(11f), ink2, align = TextAlign.Center)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    PText(v.h.name, psp(15f), ink, FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    if (v.h.isCutiBersama) PPill(v.tag, fam.box(dark), fam.accentInk(dark), 11f)
                    else PText(v.tag, psp(12f), ink2)
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.Bottom) {
                        PRoll(v.heroWide, psp(if (v.days <= 0) 24f else 32f, 1f), fam.accentInk(dark))
                        if (v.days > 0) {
                            Spacer(Modifier.width(4.dp))
                            PText("hari lagi", psp(12f), ink2, modifier = Modifier.padding(bottom = 7.dp))
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PIcon(R.drawable.ph_calendar_star, 16.dp, fam.accent)
                    Spacer(Modifier.weight(1f))
                    PPill(v.chip, fam.accent, fam.onAccent, modifier = Modifier.popIn(2))
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    PRoll(v.day, psp(36f, 1f), fam.accentInk(dark))
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.padding(bottom = 6.dp)) {
                        PText(v.month, psp(13f), ink, FontWeight.Bold)
                        PText(v.weekday, psp(11f), ink2)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PText(v.h.name, psp(13f), ink, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (v.h.isCutiBersama) {
                        Spacer(Modifier.width(4.dp))
                        PPill("cuti", fam.box(dark), fam.accentInk(dark), 10f, 6.dp)
                    }
                }
            }
        }
    }
}
