package app.dowidget.widgets.kartu

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlin.math.min

/*
 * Compose twins of the A6 Glance blocks, for the in-app widget previews. Kept cheap on purpose (ham: opening a card
 * preview lagged): plain Text, no AnimatedContent, no per-bar animation; one entrance (fade + rise) per preview.
 */

@Composable
internal fun a6psp(base: Float, maxScale: Float = 1.15f): TextUnit {
    val fs = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    return (base * min(fs, maxScale) / fs).sp
}

/** One cheap entrance for a preview's hero: fade + 8 dp rise with a spring; plain fade with reduced motion. */
@Composable
internal fun Modifier.a6Rise(): Modifier {
    val reduce = DoTheme.motion.reduce
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val t by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "a6rise",
    )
    return this.graphicsLayer {
        alpha = t.coerceIn(0f, 1f)
        translationY = if (reduce) 0f else (1f - t) * 8.dp.toPx()
    }
}

@Composable
internal fun A6PFrame(size: DpSize, ground: Color, pad: Dp, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(22.dp)).background(ground).padding(pad),
        content = content,
    )
}

@Composable
internal fun A6PText(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    tnum: Boolean = false,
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

@Composable
internal fun A6PIcon(res: Int, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
internal fun A6PDisc(res: Int, disc: Dp, icon: Dp, bg: Color, tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(disc).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        A6PIcon(res, icon, tint)
    }
}

@Composable
internal fun A6PPill(text: String, bg: Color, fg: Color, iconRes: Int? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            A6PIcon(iconRes, 13.dp, fg)
            Spacer(Modifier.width(4.dp))
        }
        A6PText(text, a6psp(A6Type.LABEL, 1f), fg, FontWeight.Bold)
    }
}

@Composable
internal fun A6PBar(height: Dp, color: Color, radius: Dp = 3.dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).background(color))
}

@Composable
internal fun A6PHeader(iconRes: Int, iconTint: Color, label: String, labelColor: Color, trailing: String? = null, trailingColor: Color = Color.Gray) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6PIcon(iconRes, 16.dp, iconTint)
        Spacer(Modifier.width(6.dp))
        A6PText(label, a6psp(A6Type.LABEL), labelColor, FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            A6PText(trailing, a6psp(A6Type.LABEL), trailingColor, FontWeight.Medium, align = TextAlign.End, tnum = true)
        }
    }
}

/** Twin of [A6Compact]. */
@Composable
internal fun A6PCompact(
    bucket: WidgetSize,
    size: DpSize,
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
    val pad = A6Type.padDp(bucket).dp
    if (bucket == WidgetSize.S1x1) {
        A6PFrame(size, ground, 8.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                A6PIcon(iconRes, 20.dp, discBg)
                Spacer(Modifier.height(2.dp))
                val v = A6Type.fit(A6Type.hero(size.height.value, 0.22f, 14f, 22f), value, size.width.value - 16f)
                A6PText(value, a6psp(v, 1f), valueColor, FontWeight.Bold, align = TextAlign.Center, tnum = true)
            }
        }
        return
    }
    val low = size.height.value < 72f
    val valueSp = A6Type.hero(size.height.value - 2 * pad.value, 0.42f, 17f, 26f)
    A6PFrame(size, ground, pad) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            A6PDisc(iconRes, if (low) 28.dp else 36.dp, if (low) 16.dp else 20.dp, discBg, discTint)
            Spacer(Modifier.width(10.dp))
            if (low) {
                Row(Modifier.weight(1f).a6Rise(), verticalAlignment = Alignment.CenterVertically) {
                    A6PText(value, a6psp(valueSp, 1f), valueColor, FontWeight.Bold, tnum = true)
                    Spacer(Modifier.width(8.dp))
                    A6PText(label, a6psp(A6Type.LABEL), labelColor, modifier = Modifier.weight(1f))
                }
            } else {
                Column(Modifier.weight(1f).a6Rise()) {
                    A6PText(value, a6psp(valueSp, 1f), valueColor, FontWeight.Bold, tnum = true)
                    A6PText(label, a6psp(A6Type.LABEL), labelColor)
                }
            }
            if (trailing != null && bucket == WidgetSize.S4x1) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
    }
}

/** Twin of [A6Empty]. */
@Composable
internal fun A6PEmpty(
    bucket: WidgetSize,
    size: DpSize,
    ground: Color,
    iconRes: Int,
    discBg: Color,
    discTint: Color,
    title: String,
    chip: String,
    titleColor: Color,
    chipBg: Color = discBg,
    chipFg: Color = discTint,
    chipColorCompact: Color = Color.Gray,
) {
    if (A6Type.compact(bucket)) {
        A6PCompact(bucket, size, ground, iconRes, discBg, discTint, title, chip, titleColor, chipColorCompact)
        return
    }
    val small = size.height.value < 150f
    A6PFrame(size, ground, A6Type.padDp(bucket).dp) {
        Column(Modifier.fillMaxSize().a6Rise(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            A6PDisc(iconRes, if (small) 34.dp else 48.dp, if (small) 18.dp else 26.dp, discBg, discTint)
            Spacer(Modifier.height(if (small) 6.dp else 10.dp))
            A6PText(title, a6psp(A6Type.BODY), titleColor, FontWeight.Bold, align = TextAlign.Center)
            Spacer(Modifier.height(if (small) 6.dp else 10.dp))
            A6PPill(chip, chipBg, chipFg)
        }
    }
}
