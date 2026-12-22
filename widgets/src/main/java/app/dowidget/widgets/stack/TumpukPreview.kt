package app.dowidget.widgets.stack

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoTheme
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.krl.KrlPreview
import app.dowidget.widgets.makan.MakanPreview
import app.dowidget.widgets.payung.PayungPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CardNames = listOf("KRL", "Bawa Payung?", "Pengingat Makan")

/**
 * Compose copy of Tumpuk for the app: three live widget previews stacked, the front one swipes away
 * sideways, the stack rotates by itself every 5 s (off with reduce motion or after a manual pick),
 * pips on the right edge pick a card.
 */
@Composable
fun TumpukPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val reduce = DoTheme.motion.reduce
    val card = if (size.widthDp >= 250) WidgetSize.S4x2 else WidgetSize.S2x2
    var page by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(true) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val flyPx = with(density) { (card.widthDp + 40).dp.toPx() }
    val swipePx = with(density) { card.widthDp.dp.toPx() } / 3f

    LaunchedEffect(auto, reduce, page) {
        if (auto && !reduce) {
            delay(5_000L)
            page = (page + 1) % CardNames.size
        }
    }

    Box(Modifier.size(card.widthDp.dp, card.heightDp.dp)) {
        // Two cards peeking behind, smaller and dimmer.
        for (depth in 2 downTo 1) {
            val idx = (page + depth) % CardNames.size
            Box(
                Modifier.graphicsLayer {
                    val s = 1f - 0.06f * depth
                    scaleX = s
                    scaleY = s
                    translationY = -8.dp.toPx() * depth
                    alpha = 1f - 0.3f * depth
                },
            ) { StackCard(idx, card, snapshot, dark) }
        }
        // Front card: follows the finger, flies out past a third of its width.
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                if (reduce) fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                else (scaleIn(spring(dampingRatio = 0.7f, stiffness = 400f), initialScale = 0.94f) + fadeIn(tween(150))) togetherWith
                    fadeOut(tween(120))
            },
            modifier = Modifier
                .graphicsLayer {
                    translationX = drag.value
                    rotationZ = drag.value / 60f
                }
                .pointerInput(page) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (abs(drag.value) > swipePx) {
                                    auto = false
                                    val dir = if (drag.value > 0) 1f else -1f
                                    if (!reduce) drag.animateTo(dir * flyPx, tween(160))
                                    page = (page + 1) % CardNames.size
                                    drag.snapTo(0f)
                                } else {
                                    drag.animateTo(0f, if (reduce) tween(150) else spring(dampingRatio = 0.6f, stiffness = 500f))
                                }
                            }
                        },
                        onDragCancel = { scope.launch { drag.animateTo(0f, tween(150)) } },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            scope.launch { drag.snapTo(drag.value + dx) }
                        },
                    )
                },
            label = "tumpuk",
        ) { p -> StackCard(p, card, snapshot, dark) }

        // Pips: which card is on top; tap to pick (stops auto-rotate).
        Column(
            Modifier.align(Alignment.CenterEnd).offset(x = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CardNames.forEachIndexed { i, name ->
                val on = i == page
                val h by animateDpAsState(
                    targetValue = if (on) 14.dp else 5.dp,
                    animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.6f, stiffness = 400f),
                    label = "pip",
                )
                Box(
                    Modifier
                        .size(12.dp, 20.dp)
                        .semantics { contentDescription = name }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) {
                            auto = false
                            page = i
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(5.dp)
                            .height(h)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (on) Color.White else Color.White.copy(alpha = 0.4f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun StackCard(index: Int, size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    when (index) {
        0 -> KrlPreview(size, snapshot, dark)
        1 -> PayungPreview(size, snapshot, dark)
        else -> MakanPreview(size, snapshot, dark)
    }
}
