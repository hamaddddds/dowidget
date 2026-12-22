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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * fare pill (32 dp tall) sits evenly inside the curve. The press scale goes through the glass layerBlock so
 * the refraction stays aligned while it shrinks.
 */
@Composable
internal fun RouteChip(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = DoTheme.colors.isDark
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interaction, pressedScale = 0.94f)

    Row(
        modifier = modifier
            .height(ChipHeight)
            .liquidGlass(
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
                    scaleX = scale
                    scaleY = scale
                },
            )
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
