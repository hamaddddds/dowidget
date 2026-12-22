package app.dowidget.widgets.payung.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.unit.DpSize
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

/**
 * Hero number that rolls in (slides up + fades) and rolls again on every change. One Animatable, read only in the
 * draw phase (graphicsLayer), so it costs no recomposition per frame. Reduced motion: shown at once.
 */
@Composable
fun PRoll(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold) {
    val p = rememberTimeline(text, 1f, 420)
    val fontSize = size
    PText(
        text.ifEmpty { " " }, fontSize, color, weight, tnum = true,
        modifier = modifier.graphicsLayer {
            val t = p.value.coerceIn(0f, 1f)
            val e = 1f - (1f - t) * (1f - t) * (1f - t)
            translationY = (1f - e) * fontSize.toPx() * 0.7f
            alpha = e
        },
    )
}

/**
 * Linear timeline 0 -> [end] over [durationMs], restarted when [key] changes. Reduced motion: snaps to [end].
 * Read `.value` inside graphicsLayer / drawBehind lambdas only, so frames don't recompose.
 */
@Composable
fun rememberTimeline(key: Any?, end: Float = 1f, durationMs: Int = 400, delayMs: Int = 0): State<Float> {
    val reduce = reduceMotion()
    val anim = remember(key) { Animatable(if (reduce) end else 0f) }
    LaunchedEffect(key, reduce) {
        if (reduce) anim.snapTo(end) else anim.animateTo(end, tween(durationMs, delayMs, LinearEasing))
    }
    return anim.asState()
}

/** Ease-out with a small overshoot (back-out), t in 0..1. */
fun backOut(t: Float): Float {
    val c1 = 1.4f
    val c3 = c1 + 1f
    val x = t.coerceIn(0f, 1f) - 1f
    return 1f + c3 * x * x * x + c1 * x * x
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

/** Bottom-aligned bars that grow from 0 with a stagger: one shared timeline, scaled in the draw phase. */
@Composable
fun PBars(heights: List<Dp>, colors: List<Color>, modifier: Modifier, gap: Dp = 4.dp, radius: Dp = 3.dp) {
    val n = minOf(heights.size, colors.size)
    val stagger = 0.08f
    val p = rememberTimeline(n, 1f + n * stagger, 480 + n * 30)
    val shape = remember(radius) { RoundedCornerShape(radius) }
    // Same geometry as the Glance GBars: equal cells, gap/2 padding on each side, so axis labels line up.
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        for (i in 0 until n) {
            Box(
                Modifier
                    .weight(1f)
                    .padding(horizontal = gap / 2)
                    .height(heights[i])
                    .graphicsLayer {
                        val s = backOut(((p.value - i * stagger) / 1f).coerceIn(0f, 1f))
                        scaleY = s
                        transformOrigin = BottomOrigin
                    }
                    .clip(shape)
                    .background(colors[i]),
            )
        }
    }
}

private val BottomOrigin = TransformOrigin(0.5f, 1f)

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

/** Staggered pop-in (scale + fade), 40 ms per index; one timeline, draw phase only; none with reduced motion. */
@Composable
fun Modifier.popIn(index: Int): Modifier {
    val p = rememberTimeline(Unit, 1f, 320, delayMs = 40 * index)
    return this.graphicsLayer {
        val t = p.value
        val s = 0.6f + 0.4f * backOut(t)
        scaleX = s
        scaleY = s
        alpha = t.coerceIn(0f, 1f)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Round 2 preview twins of the Glance layout kit (W5Glance.kt). Same structure, same sizes (W5Layout), drawn at the
// bucket size the app's preview stage gives. Keep these cheap: no state but one timeline per animated part.
// ---------------------------------------------------------------------------------------------------------------

private val FrameShape = RoundedCornerShape(22.dp)
private val ChipShape = RoundedCornerShape(12.dp)

/** Real size of a preview cell (the stage draws previews at the bucket size). */
val WidgetSize.previewSize: DpSize get() = DpSize(widthDp.dp, heightDp.dp)

@Composable
fun PWFrame(size: WidgetSize, ground: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.size(size.widthDp.dp, size.heightDp.dp).clip(FrameShape).background(ground).padding(W5Layout.pad(size)),
        content = content,
    )
}

@Composable
fun PWFrameRow(size: WidgetSize, ground: Color, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.size(size.widthDp.dp, size.heightDp.dp).clip(FrameShape).background(ground).padding(W5Layout.pad(size)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun PHeader(iconRes: Int, iconTint: Color, label: String, labelColor: Color, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PIcon(iconRes, 16.dp, iconTint)
        Spacer(Modifier.width(6.dp))
        PText(label, psp(W5Layout.SMALL), labelColor, FontWeight.Medium, Modifier.weight(1f))
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

@Composable
fun ColumnScope.PHero(align: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = align, content = content)
}

@Composable
fun PFooter(arrangement: Arrangement.Horizontal = Arrangement.Start, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
fun RowScope.PCol(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.weight(1f).fillMaxHeight(), content = content)
}

/** Hero line that rolls in; [sp] from W5Layout.heroSp. */
@Composable
fun PHeroText(text: String, sp: Float, color: Color, modifier: Modifier = Modifier) {
    PRoll(text, psp(sp, 1f), color, modifier)
}

@Composable
fun PChip(text: String, bg: Color, fg: Color, iconRes: Int? = null, iconTint: Color? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.height(W5Layout.CHIP_H).clip(ChipShape).background(bg).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            PIcon(iconRes, 14.dp, iconTint ?: fg)
            Spacer(Modifier.width(5.dp))
        }
        PText(text, psp(W5Layout.SMALL, 1.1f), fg, FontWeight.Bold, tnum = true)
    }
}

@Composable
fun PPairChip(label: String, value: String, bg: Color, labelColor: Color, valueColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.height(W5Layout.CHIP_H).clip(ChipShape).background(bg).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PText(label, psp(W5Layout.SMALL, 1.1f), labelColor, FontWeight.Medium)
        Spacer(Modifier.width(5.dp))
        PText(value, psp(W5Layout.SMALL, 1.1f), valueColor, FontWeight.Bold, tnum = true)
    }
}

/** Twin of [WBars]. */
@Composable
fun PWBars(
    fractions: List<Float>,
    barMax: Dp,
    colors: List<Color>,
    modifier: Modifier,
    gap: Dp = 4.dp,
    radius: Dp = 3.dp,
    minBar: Dp = 4.dp,
) {
    val n = minOf(fractions.size, colors.size, 12)
    val heights = remember(fractions, barMax, minBar) {
        List(n) { i -> (barMax * fractions[i].coerceIn(0f, 1f)).coerceAtLeast(minBar).coerceAtMost(barMax.coerceAtLeast(minBar)) }
    }
    PBars(heights, colors, modifier, gap, radius)
}

/** Twin of [WCompact]. */
@Composable
fun PWCompact(
    size: WidgetSize,
    ground: Color,
    iconRes: Int,
    discBg: Color,
    discTint: Color,
    value: String,
    label: String,
    valueColor: Color,
    labelColor: Color,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val room = size.previewSize
    val inner = W5Layout.inner(room, size)
    if (size == WidgetSize.S1x1) {
        PFrame(size, ground, padH = 8.dp, padV = 8.dp) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                PIcon(iconRes, 18.dp, discBg)
                Spacer(Modifier.height(2.dp))
                PHeroText(value, W5Layout.heroSp(inner.width, inner.height - 20.dp, value.length, 24f, 14f), valueColor)
            }
        }
        return
    }
    val stacked = W5Layout.stacked(room, size)
    val sp = W5Layout.compactSp(room, size)
    val disc = if (stacked) 40.dp else minOf(32.dp, inner.height)
    val withTrailing = trailing != null && size == WidgetSize.S4x1
    val textRoom = inner.width - disc - 10.dp - (if (withTrailing) inner.width * 0.45f else 0.dp)
    val valueW = W5Layout.textW(value.length, sp, 0.64f)
    val showInlineLabel = !stacked && label.isNotEmpty() &&
        valueW + 8.dp + W5Layout.textW(label.length, W5Layout.SMALL) <= textRoom
    val valueSp = if (valueW > textRoom) (sp * textRoom.value / valueW.value).coerceAtLeast(12f) else sp
    PWFrameRow(size, ground) {
        PIconDisc(iconRes, disc, disc * 0.55f, discBg, discTint)
        Spacer(Modifier.width(10.dp))
        val textMod = if (withTrailing) Modifier else Modifier.weight(1f)
        if (stacked) {
            Column(textMod) {
                PHeroText(value, valueSp, valueColor)
                if (label.isNotEmpty()) PText(label, psp(W5Layout.SMALL), labelColor)
            }
        } else {
            Row(textMod, verticalAlignment = Alignment.CenterVertically) {
                PHeroText(value, valueSp, valueColor)
                if (showInlineLabel) {
                    Spacer(Modifier.width(8.dp))
                    PText(label, psp(W5Layout.SMALL), labelColor)
                }
            }
        }
        if (withTrailing) {
            Spacer(Modifier.width(12.dp))
            Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) { trailing!!.invoke(this) }
        }
    }
}

/** Twin of [WEmpty]. */
@Composable
fun PWEmpty(size: WidgetSize, fam: Fam, dark: Boolean, iconRes: Int, title: String, words: String, chip: String) {
    val ink = W5Colors.ink(dark)
    if (size.isCompact()) {
        PWCompact(
            size, fam.ground(dark), iconRes, fam.accent, fam.onAccent, words, title, ink, W5Colors.ink2(dark),
            trailing = if (size == WidgetSize.S4x1) { { Spacer(Modifier.weight(1f)); PChip(chip, fam.accent, fam.onAccent) } } else null,
        )
        return
    }
    val inner = W5Layout.inner(size.previewSize, size)
    val band = inner.height - W5Layout.HEADER_H - W5Layout.CHIP_H - W5Layout.GAP * 2
    val wideRow = inner.width >= 220.dp
    PWFrame(size, fam.ground(dark)) {
        PHeader(iconRes, fam.accent, title, W5Colors.ink2(dark))
        Spacer(Modifier.height(W5Layout.GAP))
        PHero {
            if (wideRow) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (band >= 36.dp) {
                        PIconDisc(iconRes, 36.dp, 20.dp, fam.box(dark), fam.accentInk(dark), Modifier.popIn(0))
                        Spacer(Modifier.width(10.dp))
                    }
                    PText(words, psp(W5Layout.STAT), ink, FontWeight.Bold, maxLines = 2)
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (band >= 76.dp) {
                        PIconDisc(iconRes, 40.dp, 22.dp, fam.box(dark), fam.accentInk(dark), Modifier.popIn(0))
                        Spacer(Modifier.height(8.dp))
                    }
                    PText(words, psp(W5Layout.STAT), ink, FontWeight.Bold, maxLines = 2, align = TextAlign.Center)
                }
            }
        }
        Spacer(Modifier.height(W5Layout.GAP))
        PFooter(Arrangement.Center) { PChip(chip, fam.accent, fam.onAccent) }
    }
}
