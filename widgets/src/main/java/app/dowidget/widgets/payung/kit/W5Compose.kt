package app.dowidget.widgets.payung.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dowidget.design.DoTheme
import app.dowidget.design.InterFamily
import app.dowidget.widgets.WidgetSize
import kotlinx.coroutines.delay
import kotlin.math.min

/** Compose twins of the Glance blocks, for the live previews in the app (Inter, rolling numbers, growing bars). */

/** Same font-scale clamp as [gsp], so a preview never clips either. */
@Composable
fun psp(base: Float, maxScale: Float = 1.15f): TextUnit {
    val fs = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    return (base * min(fs, maxScale) / fs).sp
}

@Composable
fun reduceMotion(): Boolean = DoTheme.motion.reduce

fun <T> w5Spring() = spring<T>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)

/** Flips to true one frame after first composition (or at once with reduced motion), to start enter animations. */
@Composable
fun rememberAppeared(key: Any? = Unit, delayMs: Long = 0L): Boolean {
    val reduce = reduceMotion()
    var shown by remember(key) { mutableStateOf(reduce) }
    LaunchedEffect(key, reduce) {
        if (!reduce) { if (delayMs > 0) delay(delayMs) }
        shown = true
    }
    return shown
}

@Composable
fun PFrame(size: WidgetSize, ground: Color, padH: Dp = 14.dp, padV: Dp = 14.dp, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .size(size.widthDp.dp, size.heightDp.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ground)
            .padding(horizontal = padH, vertical = padV),
        content = content,
    )
}

@Composable
fun PText(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    tnum: Boolean = false,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        style = TextStyle(
            fontFamily = InterFamily,
            fontWeight = weight,
            fontSize = size,
            letterSpacing = if (size.value >= 24f) (-0.5).sp else 0.sp,
            fontFeatureSettings = if (tnum) "tnum" else null,
        ),
    )
}

/** Hero number that rolls in (slides up) and rolls again on every change; fades with reduced motion. */
@Composable
fun PRoll(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold) {
    val reduce = reduceMotion()
    var shown by remember { mutableStateOf(if (reduce) text else "") }
    LaunchedEffect(text) { shown = text }
    AnimatedContent(
        targetState = shown,
        modifier = modifier,
        transitionSpec = {
            if (reduce) {
                fadeIn(tween(150)) togetherWith fadeOut(tween(150))
            } else {
                (slideInVertically(w5Spring()) { it } + fadeIn(tween(180))) togetherWith
                    (slideOutVertically(w5Spring()) { -it } + fadeOut(tween(120))) using SizeTransform(clip = true)
            }
        },
        label = "roll",
    ) { t -> PText(if (t.isEmpty()) " " else t, size, color, weight, tnum = true) }
}

@Composable
fun PIcon(res: Int, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun PIconDisc(res: Int, disc: Dp, icon: Dp, bg: Color, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(disc).clip(RoundedCornerShape(disc / 2)).background(bg), contentAlignment = Alignment.Center) {
        PIcon(res, icon, tint)
    }
}

@Composable
fun PLabel(res: Int, iconTint: Color, text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PIcon(res, 16.dp, iconTint)
        Spacer(Modifier.width(6.dp))
        PText(text, psp(12f), color, FontWeight.Medium)
    }
}

@Composable
fun PPill(text: String, bg: Color, fg: Color, size: Float = 12f, padH: Dp = 8.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = padH, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { PText(text, psp(size, 1f), fg, FontWeight.Bold) }
}

/** Bottom-aligned bars that grow from 0 with a stagger. */
@Composable
fun PBars(heights: List<Dp>, colors: List<Color>, modifier: Modifier, gap: Dp = 4.dp, radius: Dp = 3.dp) {
    val appeared = rememberAppeared(heights)
    val reduce = reduceMotion()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
        heights.forEachIndexed { i, h ->
            val ah by animateDpAsState(
                targetValue = if (appeared) h else 0.dp,
                animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.7f, stiffness = 300f - (i * 8f).coerceAtMost(150f)),
                label = "bar",
            )
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().height(ah).clip(RoundedCornerShape(radius)).background(colors[i]))
            }
        }
    }
}

/** Compact preview twin of [GCompact]. */
@Composable
fun PCompact(size: WidgetSize, ground: Color, iconRes: Int, discBg: Color, discTint: Color, value: String, label: String, ink: Color, ink2: Color) {
    if (size == WidgetSize.S1x1) {
        PFrame(size, ground, padH = 6.dp, padV = 8.dp) {
            androidx.compose.foundation.layout.Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PIcon(iconRes, 16.dp, discBg)
                Spacer(Modifier.height(2.dp))
                PRoll(value, psp(15f, 1f), ink)
            }
        }
    } else {
        PFrame(size, ground, padH = 12.dp, padV = 6.dp) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                PIconDisc(iconRes, 32.dp, 18.dp, discBg, discTint)
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.layout.Column {
                    PRoll(value, psp(20f, 1f), ink)
                    PText(label, psp(12f), ink2)
                }
            }
        }
    }
}

/** Empty-state twin of [GEmpty]. */
@Composable
fun PEmpty(size: WidgetSize, fam: Fam, dark: Boolean, iconRes: Int, msg: String) {
    if (size == WidgetSize.S1x1 || size == WidgetSize.S2x1 || size == WidgetSize.S4x1) {
        PCompact(size, fam.ground(dark), iconRes, fam.accent, fam.onAccent, "–", msg, W5Colors.ink(dark), W5Colors.ink2(dark))
        return
    }
    PFrame(size, fam.ground(dark)) {
        androidx.compose.foundation.layout.Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            PIconDisc(iconRes, 36.dp, 20.dp, fam.accent, fam.onAccent)
            Spacer(Modifier.height(8.dp))
            PText(msg, psp(13f), W5Colors.ink2(dark), maxLines = 2, align = TextAlign.Center)
        }
    }
}

/** Staggered pop-in (scale + fade), 40 ms per index; a plain short fade with reduced motion. */
@Composable
fun Modifier.popIn(index: Int): Modifier {
    val reduce = reduceMotion()
    val appeared = rememberAppeared(Unit, delayMs = 40L * index)
    val s by animateFloatAsState(if (appeared || reduce) 1f else 0.6f, if (reduce) tween(150) else w5Spring(), label = "popScale")
    val a by animateFloatAsState(if (appeared) 1f else 0f, tween(if (reduce) 150 else 220), label = "popAlpha")
    return this.graphicsLayer { scaleX = s; scaleY = s; alpha = a }
}
