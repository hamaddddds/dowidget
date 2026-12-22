package app.dowidget.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.dowidget.design.DoTheme
import app.dowidget.design.GlassTints
import app.dowidget.design.liquidGlass
import app.dowidget.design.rememberHaptics
import app.dowidget.design.rememberPressScale
import app.dowidget.screens.RouteChipContent
import com.kyant.backdrop.Backdrop

/**
 * The small glass pill above the nav. 44 dp tall, 16 dp in on the left and 6 dp on the right so a trailing
 * fare pill (32 dp tall) sits evenly inside the curve. It floats in after the nav ([enter], 0..1, may
 * overshoot) and drops away with the nav when the keyboard is up ([hidden]). Press and entrance scale go
 * through the glass layerBlock so the refraction stays aligned; translation and alpha sit on an outer layer.
 * The glass modifier is built once per theme, so a press, the entrance or a theme fade never rebuild the blur.
 */
@Composable
internal fun RouteChip(
    backdrop: Backdrop,
    onClick: () -> Unit,
    enter: () -> Float,
    hidden: () -> Float,
    modifier: Modifier = Modifier,
) {
    val dark = DoTheme.colors.isDark
    val reduce = DoTheme.motion.reduce
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.94f)
    val currentEnter by rememberUpdatedState(enter)
    val currentHidden by rememberUpdatedState(hidden)
    val density = LocalDensity.current
    val rise = with(density) { 24.dp.toPx() }
    val drop = with(density) { 160.dp.toPx() }

    val glass = remember(backdrop, dark, reduce) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = CircleShape,
            surface = GlassTints.surface(dark),
            fallback = GlassTints.fallback(dark),
            blurRadius = 10.dp,
            refractionHeight = 12.dp,
            refractionAmount = 18.dp,
            highlightAlpha = if (dark) 0.35f else 0.8f,
            shadowRadius = 16.dp,
            shadowColor = GlassTints.shadow(dark),
            layerBlock = {
                val e = if (reduce) 1f else currentEnter()
                val s = scale.value * (0.9f + 0.1f * e)
                scaleX = s
                scaleY = s
            },
        )
    }

    Row(
        modifier = modifier
            .graphicsLayer {
                val e = currentEnter()
                val h = currentHidden()
                alpha = e.coerceIn(0f, 1f) * (1f - h)
                translationY = (if (reduce) 0f else (1f - e) * rise) + h * drop
            }
            .height(ChipHeight)
            .then(glass)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClickLabel = "Ganti rute",
                role = Role.Button,
            ) {
                haptics.tick()
                onClick()
            }
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RouteChipContent()
    }
}
