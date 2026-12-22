package app.dowidget.widgets.makan

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.design.bounceClick
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.Meals
import app.dowidget.widgets.payung.kit.PCol
import app.dowidget.widgets.payung.kit.PFooter
import app.dowidget.widgets.payung.kit.PHeader
import app.dowidget.widgets.payung.kit.PHero
import app.dowidget.widgets.payung.kit.PHeroText
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.PWCompact
import app.dowidget.widgets.payung.kit.PWFrame
import app.dowidget.widgets.payung.kit.PWFrameRow
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.previewSize
import app.dowidget.widgets.payung.kit.psp
import app.dowidget.widgets.payung.kit.reduceMotion
import app.dowidget.widgets.payung.kit.w5Spring

private val BoxShape14 = RoundedCornerShape(14.dp)
private val SegShape = RoundedCornerShape(3.dp)

/**
 * Compose twin of [MakanContent]. Plates tick locally (spring pop + haptic via bounceClick); nothing is saved, so the
 * preview is a safe toy. Meal times are the default ones (the preview only gets the snapshot).
 */
@Composable
fun MakanPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val times = remember { Settings().mealTimes }
    val done = remember(snapshot.mealsDoneToday) {
        mutableStateListOf<Boolean>().apply { addAll(List(times.size) { snapshot.mealsDoneToday.getOrElse(it) { false } }) }
    }
    val now = remember { System.currentTimeMillis() }
    val s = Meals.state(times, done.toList(), now)
    MakanPreviewContent(size, s, snapshot.profile.nickname, dark) { index ->
        if (index in done.indices) done[index] = !done[index]
    }
}

@Composable
internal fun MakanPreviewContent(size: WidgetSize, s: Meals.State, nickname: String, dark: Boolean, onToggle: (Int) -> Unit) {
    val fam = MakanLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val inner = W5Layout.inner(size.previewSize, size)
    when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> PWCompact(
            size, fam.ground(dark), R.drawable.ph_bowl_food, fam.accent, fam.onAccent,
            MakanLogic.hero(s), MakanLogic.label(s), if (MakanLogic.allDone(s)) fam.accentInk(dark) else ink, ink2,
            trailing = {
                Spacer(Modifier.weight(1f))
                for (k in 0 until MakanLogic.shown(s)) {
                    if (k > 0) Spacer(Modifier.width(8.dp))
                    PPlate(MakanLogic.plateKind(s, k), MakanLogic.PLATE, dark) { onToggle(s.slots[k].index) }
                }
            },
        )
        WidgetSize.S2x2 -> PWFrame(size, fam.ground(dark)) { PTimeColumn(s, inner.width, inner.height, dark, onToggle) }
        WidgetSize.S4x2 -> PWFrameRow(size, fam.ground(dark)) {
            PCol { PTimeColumn(s, (inner.width - 14.dp) / 2, inner.height, dark, onToggle) }
            Spacer(Modifier.width(14.dp))
            PCol { PGreetingBox(s, nickname, dark) }
        }
        WidgetSize.S4x4 -> PWFrame(size, fam.ground(dark)) {
            PHeader(R.drawable.ph_bowl_food, fam.accent, MakanLogic.label(s), ink2) { PCount(s, dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PHero { PTimeHero(s, inner.width, MakanLogic.tallBand(inner.height), dark) }
            Spacer(Modifier.height(W5Layout.GAP))
            PHero { PText(Meals.greeting(nickname, s), psp(W5Layout.STAT), ink, FontWeight.Bold, maxLines = 2, align = TextAlign.Center) }
            Spacer(Modifier.height(W5Layout.GAP))
            PFooter {
                for (k in 0 until MakanLogic.shown(s)) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        PPlate(MakanLogic.plateKind(s, k), MakanLogic.PLATE_BIG, dark) { onToggle(s.slots[k].index) }
                        Spacer(Modifier.height(4.dp))
                        PText(W5Fmt.hm(s.slots[k].minutes), psp(W5Layout.SMALL), ink2, tnum = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PTimeColumn(s: Meals.State, w: Dp, innerH: Dp, dark: Boolean, onToggle: (Int) -> Unit) {
    PHeader(R.drawable.ph_bowl_food, MakanLogic.fam.accent, MakanLogic.label(s), W5Colors.ink2(dark)) { PCount(s, dark) }
    Spacer(Modifier.height(W5Layout.GAP))
    PHero { PTimeHero(s, w, MakanLogic.band(innerH), dark) }
    Spacer(Modifier.height(W5Layout.GAP))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (k in 0 until MakanLogic.shown(s)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PPlate(MakanLogic.plateKind(s, k), MakanLogic.PLATE, dark) { onToggle(s.slots[k].index) }
            }
        }
    }
}

@Composable
private fun PTimeHero(s: Meals.State, w: Dp, band: Dp, dark: Boolean) {
    val fam = MakanLogic.fam
    val sp = MakanLogic.heroSp(s, w, band)
    if (MakanLogic.allDone(s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PIcon(R.drawable.ph_check_circle, (sp * 0.9f).dp.coerceIn(18.dp, 52.dp), fam.accent)
            Spacer(Modifier.width(8.dp))
            PHeroText(MakanLogic.hero(s), sp, fam.accentInk(dark))
        }
    } else {
        PHeroText(MakanLogic.hero(s), sp, if (s.due) fam.accentInk(dark) else W5Colors.ink(dark))
    }
}

@Composable
private fun PCount(s: Meals.State, dark: Boolean) {
    PText(MakanLogic.count(s), psp(W5Layout.SMALL), MakanLogic.fam.accentInk(dark), FontWeight.Bold, tnum = true)
}

@Composable
private fun PGreetingBox(s: Meals.State, nickname: String, dark: Boolean) {
    val fam = MakanLogic.fam
    Column(Modifier.fillMaxSize().clip(BoxShape14).background(fam.box(dark)).padding(12.dp)) {
        PHero(Alignment.CenterStart) {
            PText(Meals.greeting(nickname, s), psp(W5Layout.STAT), W5Colors.ink(dark), FontWeight.Bold, maxLines = 3)
        }
        Spacer(Modifier.height(W5Layout.GAP))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            for (k in 0 until MakanLogic.shown(s)) {
                val c by animateColorAsState(if (s.done[k]) fam.accent else fam.ground(dark), label = "seg")
                Box(Modifier.weight(1f).height(6.dp).clip(SegShape).background(c))
            }
            Spacer(Modifier.width(4.dp))
            PCount(s, dark)
        }
    }
}

@Composable
private fun PPlate(kind: Int, size: Dp, dark: Boolean, onTap: () -> Unit) {
    val fam = MakanLogic.fam
    val reduce = reduceMotion()
    val bg by animateColorAsState(if (kind == 2) fam.box(dark) else fam.accent, tween(if (reduce) 150 else 250), label = "plate")
    val checkScale by animateFloatAsState(if (kind == 0) 1f else 0f, if (reduce) tween(150) else w5Spring(), label = "check")
    Box(
        Modifier.bounceClick(onClick = onTap).size(size).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (kind == 1) {
            Box(Modifier.size(size - 6.dp).clip(CircleShape).background(fam.ground(dark)), contentAlignment = Alignment.Center) {
                PIcon(R.drawable.ph_fork_knife, size * 0.43f, fam.accent)
            }
        } else if (kind == 2) {
            PIcon(R.drawable.ph_fork_knife, size * 0.46f, W5Colors.ink2(dark))
        }
        PIcon(
            R.drawable.ph_check, size * 0.57f, fam.onAccent,
            Modifier.graphicsLayer { scaleX = checkScale; scaleY = checkScale; alpha = checkScale.coerceIn(0f, 1f) },
        )
    }
}
