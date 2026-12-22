package app.dowidget.widgets.makan

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.unit.dp
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.design.bounceClick
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.Meals
import app.dowidget.widgets.payung.kit.PCompact
import app.dowidget.widgets.payung.kit.PFrame
import app.dowidget.widgets.payung.kit.PIcon
import app.dowidget.widgets.payung.kit.PLabel
import app.dowidget.widgets.payung.kit.PRoll
import app.dowidget.widgets.payung.kit.PText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.psp
import app.dowidget.widgets.payung.kit.reduceMotion
import app.dowidget.widgets.payung.kit.w5Spring

/**
 * Compose twin of [MakanWidget]. Plates tick locally (spring pop + haptic via bounceClick); nothing is saved,
 * so the preview is a safe toy. Meal times are the default ones (the preview only gets the snapshot).
 */
@Composable
fun MakanPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val fam = MakanLogic.fam
    val ink = W5Colors.ink(dark)
    val ink2 = W5Colors.ink2(dark)
    val times = remember { Settings().mealTimes }
    val done = remember(snapshot.mealsDoneToday) {
        mutableStateListOf<Boolean>().apply { addAll(List(times.size) { snapshot.mealsDoneToday.getOrElse(it) { false } }) }
    }
    val now = remember { System.currentTimeMillis() }
    val s = Meals.state(times, done.toList(), now)
    if (size.isCompact()) {
        PCompact(size, fam.ground(dark), R.drawable.ph_bowl_food, fam.accent, fam.onAccent, MakanLogic.hero(s), MakanLogic.label(s), ink, ink2)
        return
    }
    val wide = size.isWide()
    PFrame(size, fam.ground(dark)) {
        Row(Modifier.fillMaxSize()) {
            Column((if (wide) Modifier.width(112.dp) else Modifier.fillMaxWidth()).fillMaxHeight()) {
                PLabel(R.drawable.ph_bowl_food, fam.accent, MakanLogic.label(s), ink2)
                Spacer(Modifier.height(2.dp))
                PRoll(MakanLogic.hero(s), psp(32f, 1f), if (s.next == null) fam.accentInk(dark) else ink)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val n = minOf(3, s.slots.size)
                    for (k in 0 until n) {
                        PPlate(MakanLogic.plateKind(s, k), dark) {
                            val idx = s.slots[k].index
                            if (idx in done.indices) done[idx] = !done[idx]
                        }
                        if (k < n - 1) Spacer(Modifier.width(7.dp))
                    }
                }
            }
            if (wide) {
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(fam.box(dark)).padding(12.dp),
                ) {
                    Column(Modifier.fillMaxSize()) {
                        PText(Meals.greeting(snapshot.profile.nickname, s), psp(15f), ink, FontWeight.Bold, maxLines = 2)
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val n = minOf(3, s.slots.size)
                            for (k in 0 until n) {
                                val c by animateColorAsState(if (s.done[k]) fam.accent else fam.ground(dark), label = "seg")
                                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
                                if (k < n - 1) Spacer(Modifier.width(4.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            PText("${s.doneCount}/${s.slots.size}", psp(12f), fam.accentInk(dark), FontWeight.Bold, tnum = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PPlate(kind: Int, dark: Boolean, onTap: () -> Unit) {
    val fam = MakanLogic.fam
    val reduce = reduceMotion()
    val bg by animateColorAsState(if (kind == 2) fam.box(dark) else fam.accent, tween(if (reduce) 150 else 250), label = "plate")
    val checkScale by animateFloatAsState(if (kind == 0) 1f else 0f, if (reduce) tween(150) else w5Spring(), label = "check")
    Box(
        Modifier.bounceClick(onClick = onTap).size(28.dp).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (kind == 1) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(fam.ground(dark)), contentAlignment = Alignment.Center) {
                PIcon(R.drawable.ph_fork_knife, 12.dp, fam.accent)
            }
        } else if (kind == 2) {
            PIcon(R.drawable.ph_fork_knife, 13.dp, W5Colors.ink2(dark))
        }
        PIcon(R.drawable.ph_check, 16.dp, fam.onAccent, Modifier.graphicsLayer { scaleX = checkScale; scaleY = checkScale; alpha = checkScale.coerceIn(0f, 1f) })
    }
}
