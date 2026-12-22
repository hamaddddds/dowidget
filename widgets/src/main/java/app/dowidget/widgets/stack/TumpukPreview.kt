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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import app.dowidget.design.Palette
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.krl.KrlPreview
import app.dowidget.widgets.makan.MakanPreview
import app.dowidget.widgets.ongkos.OngkosPreview
import app.dowidget.widgets.payung.PayungPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CardShape = RoundedCornerShape(22.dp)

/**
 * Compose copy of Tumpuk for the app: the same cards as the home-screen stack (TumpukKind.Default order).
 * Only the FRONT card is a live widget preview; the two cards peeking behind are plain solid plates, so opening
 * this preview costs one widget preview, not three. The front card swipes away sideways, the stack rotates by
 * itself every 5 s (off with reduce motion or after a manual pick), pips on the right edge pick a card.
 */
@Composable
fun TumpukPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val reduce = DoTheme.motion.reduce
    val kinds = TumpukKind.Default
    val card = if (size.widthDp >= 250) WidgetSize.S4x2 else WidgetSize.S2x2
    var page by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(true) }
    // Finger offset while dragging (plain state, read only in graphicsLayer); the Animatable only runs the
    // release: fly out or spring back.
    var finger by remember { mutableFloatStateOf(0f) }
    val settle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val flyPx = remember(card, density) { with(density) { (card.widthDp + 40).dp.toPx() } }
    val swipePx = remember(card, density) { with(density) { card.widthDp.dp.toPx() } / 3f }
    val plate = if (dark) Palette.DarkBox else Palette.LightBox2
    val pipOn = DoTheme.colors.ink
    val pipOff = DoTheme.colors.ink3

    LaunchedEffect(auto, reduce, page) {
        if (auto && !reduce) {
            delay(5_000L)
            page = (page + 1) % kinds.size
        }
    }

    // Root is exactly the size the Widget tab asked for (it scales the stage); the stack sits in it at card size.
    Box(Modifier.size(size.widthDp.dp, size.heightDp.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(card.widthDp.dp, card.heightDp.dp)) {
            // Two plates peeking behind (smaller, lifted, dimmer): solid shapes only, no live content.
            for (depth in 2 downTo 1) {
                val next = kinds[(page + depth) % kinds.size]
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = 1f - 0.06f * depth
                            scaleX = s
                            scaleY = s
                            translationY = -8.dp.toPx() * depth
                            alpha = 1f - 0.3f * depth
                        }
                        .clip(CardShape)
                        .background(if (next == TumpukKind.Krl) Palette.Krl else plate),
                )
            }
            // Front card: follows the finger (graphicsLayer reads the drag in the draw phase, no recomposition),
            // flies out past a third of its width.
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    if (reduce) {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                    } else {
                        (scaleIn(spring(dampingRatio = 0.7f, stiffness = 400f), initialScale = 0.94f) + fadeIn(tween(150))) togetherWith
                            fadeOut(tween(120))
                    }
                },
                modifier = Modifier
                    .graphicsLayer {
                        val x = finger + settle.value
                        translationX = x
                        rotationZ = x / 60f
                    }
                    .pointerInput(page, reduce) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val from = finger
                                scope.launch {
                                    settle.snapTo(from)
                                    finger = 0f
                                    if (abs(from) > swipePx) {
                                        auto = false
                                        val dir = if (from > 0) 1f else -1f
                                        if (!reduce) settle.animateTo(dir * flyPx, tween(160))
                                        page = (page + 1) % kinds.size
                                        settle.snapTo(0f)
                                    } else {
                                        settle.animateTo(0f, if (reduce) tween(150) else spring(dampingRatio = 0.6f, stiffness = 500f))
                                    }
                                }
                            },
                            onDragCancel = {
                                val from = finger
                                scope.launch {
                                    settle.snapTo(from)
                                    finger = 0f
                                    settle.animateTo(0f, tween(150))
                                }
                            },
                            onHorizontalDrag = { change, dx ->
                                change.consume()
                                finger += dx
                            },
                        )
                    },
                label = "tumpuk",
            ) { p -> StackCard(kinds[p % kinds.size], card, snapshot, dark) }

            // Pips: which card is on top; tap to pick (stops auto-rotate).
            Column(
                Modifier.align(Alignment.CenterEnd).offset(x = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                kinds.forEachIndexed { i, kind ->
                    Pip(on = i == page, name = kind.title, reduce = reduce, onColor = pipOn, offColor = pipOff) {
                        auto = false
                        page = i
                    }
                }
            }
        }
    }
}

@Composable
private fun Pip(on: Boolean, name: String, reduce: Boolean, onColor: Color, offColor: Color, onPick: () -> Unit) {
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
                onClick = onPick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(5.dp)
                .height(h)
                .clip(RoundedCornerShape(3.dp))
                .background(if (on) onColor else offColor),
        )
    }
}

@Composable
private fun StackCard(kind: TumpukKind, size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    when (kind) {
        TumpukKind.Krl -> KrlPreview(size, snapshot, dark)
        TumpukKind.Payung -> PayungPreview(size, snapshot, dark)
        TumpukKind.Makan -> MakanPreview(size, snapshot, dark)
        TumpukKind.Ongkos -> OngkosPreview(size, snapshot, dark)
    }
}
