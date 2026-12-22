package app.dowidget.design

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.State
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Layout grid. Everything aligns to one left edge at [Margin]. */
object DoDimens {
    val Margin = 16.dp          // screen margin
    val CardGap = 12.dp         // between cards
    val CardRadius = 22.dp      // cards
    val BoxRadius = 14.dp       // boxes inside cards
    val CardPadding = 16.dp     // inside a card
    val SheetRadius = 28.dp
    val RowHeight = 52.dp       // settings-style row
    val ButtonHeight = 50.dp
    val ChipHeight = 36.dp
    val IconTile = 40.dp        // colored icon tile in a list row
}

/** Shapes and styles built once, so no component allocates them on every recomposition. */
private val CardShape = RoundedCornerShape(DoDimens.CardRadius)
private val SheetShape = RoundedCornerShape(topStart = DoDimens.SheetRadius, topEnd = DoDimens.SheetRadius)
private val ChipTextStyle: TextStyle = DoType.Default.subhead.copy(fontWeight = FontWeight.SemiBold)
private val SectionLabelStyle: TextStyle = DoType.Default.footnote.copy(fontWeight = FontWeight.SemiBold)

// ---------------------------------------------------------------------------------------------
// Icons

/** Phosphor Fill icon (ph_* drawables in :design). Solid, tinted, square. */
@Composable
fun PhIcon(
    @DrawableRes res: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = DoTheme.colors.ink,
    size: Dp = 22.dp,
) {
    val filter = remember(tint) { ColorFilter.tint(tint) }
    Image(
        painter = painterResource(res),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = filter,
    )
}

// ---------------------------------------------------------------------------------------------
// Press feedback

/**
 * Scale that dips to [pressedScale] while [interactionSource] is pressed and springs back on release.
 * A quick tap still shows a visible dip. Stays at 1 when motion is reduced.
 */
@Composable
fun rememberPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = DoMotion.PressScale,
): State<Float> {
    val reduce = DoTheme.motion.reduce
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, reduce, pressedScale) {
        if (reduce) {
            scale.snapTo(1f)
            return@LaunchedEffect
        }
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> launch {
                    scale.animateTo(pressedScale, spring(dampingRatio = 0.8f, stiffness = 1400f))
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> launch {
                    if (scale.value > pressedScale + 0.005f) scale.animateTo(pressedScale, tween(durationMillis = 70))
                    scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f))
                }
            }
        }
    }
    return scale.asState()
}

/** Tap with a spring press (scale 0.96) and a tick haptic. No ripple. */
fun Modifier.bounceClick(
    enabled: Boolean = true,
    haptic: Boolean = true,
    pressedScale: Float = DoMotion.PressScale,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interaction, pressedScale)
    val haptics = rememberHaptics()
    Modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
        ) {
            if (haptic) haptics.tick()
            onClick()
        }
}

/** Fades and lifts an item in once, [index] x 40 ms after it first appears (max 8). Survives scrolling back. */
fun Modifier.staggerIn(index: Int): Modifier = composed {
    val motion = DoTheme.motion
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown || motion.reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(motion.staggerDelayMillis(index).toLong())
            progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 300f))
        }
        shown = true
    }
    val lift = with(LocalDensity.current) { 16.dp.toPx() }
    Modifier.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * lift
    }
}

// ---------------------------------------------------------------------------------------------
// Surfaces

/** Solid card, radius 22, 16 dp inside. Size changes animate with a calm spring. Tappable if [onClick] is set. */
@Composable
fun DoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = DoTheme.colors.card,
    contentPadding: PaddingValues = PaddingValues(DoDimens.CardPadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = DoTheme.motion
    Column(
        modifier = modifier
            .then(if (onClick != null) Modifier.bounceClick(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .clip(CardShape)
            .background(color)
            .animateContentSize(animationSpec = motion.gentle())
            .padding(contentPadding),
        content = content,
    )
}

// ---------------------------------------------------------------------------------------------
// Controls

/** iOS switch: 51 x 31 track, 27 dp thumb on a spring, green when on. The thumb stretches while pressed. */
@Composable
fun DoToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    // All three animate in the draw phase only: no recomposition while the thumb travels.
    val track = animateColorAsState(if (checked) Palette.Green else colors.box2, motion.fade(), label = "track")
    val thumbWidth = animateDpAsState(if (pressed) 33.dp else 27.dp, motion.snappy(), label = "thumbW")
    val position = animateFloatAsState(if (checked) 1f else 0f, motion.spring(), label = "thumbX")

    Box(
        modifier = modifier
            .size(width = 51.dp, height = 31.dp)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = { on ->
                    if (on) haptics.confirm() else haptics.tick()
                    onCheckedChange(on)
                },
            )
            .drawBehind {
                drawRoundRect(color = track.value, cornerRadius = CornerRadius(size.height / 2f))
                val pad = 2.dp.toPx()
                val thumbH = size.height - pad * 2f
                val thumbW = thumbWidth.value.toPx()
                val travel = size.width - pad * 2f - thumbW
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(pad + travel * position.value, pad),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbH / 2f),
                )
            },
    )
}

/** Pill chip. Selected = ink fill with bg-colored text (the strongest, most solid state). */
@Composable
fun DoChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    unselectedColor: Color = DoTheme.colors.box,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val bg = animateColorAsState(if (selected) colors.ink else unselectedColor, motion.fade(), label = "chipBg")
    val fg by animateColorAsState(if (selected) colors.bg else colors.ink, motion.fade(), label = "chipFg")
    Box(
        modifier = modifier
            .semantics { this.selected = selected }
            .bounceClick(onClick = onClick)
            .heightIn(min = DoDimens.ChipHeight)
            .clip(CircleShape)
            .drawBehind { drawRect(bg.value) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = ChipTextStyle,
            color = fg,
            maxLines = 1,
        )
    }
}

/** Pill button, 50 dp. Filled = solid [color] with white (or black on light colors) text; else tinted text on box. */
@Composable
fun DoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    color: Color = DoTheme.colors.accent,
    @DrawableRes icon: Int? = null,
) {
    val colors = DoTheme.colors
    val bg = if (filled) color else colors.box
    val fg = if (filled) (if (color.luminance() > 0.6f) Color.Black else Color.White) else color
    Row(
        modifier = modifier
            .bounceClick(onClick = onClick)
            .heightIn(min = DoDimens.ButtonHeight)
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) PhIcon(icon, contentDescription = null, tint = fg, size = 20.dp)
        Text(text = text, style = DoTheme.type.headline, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------------------------------
// Sheet

/** Bottom sheet in card color, radius 28, grabber, swipe down to close. Content gets 16 dp sides. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DoTheme.colors
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = SheetShape,
        containerColor = colors.card,
        contentColor = colors.ink,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = if (colors.isDark) 0.6f else 0.4f),
        dragHandle = { SheetGrabber() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = DoDimens.Margin, end = DoDimens.Margin, bottom = DoDimens.Margin),
            content = content,
        )
    }
}

@Composable
private fun SheetGrabber() {
    Box(
        modifier = Modifier
            .padding(top = 8.dp, bottom = 16.dp)
            .size(width = 36.dp, height = 5.dp)
            .clip(CircleShape)
            .background(DoTheme.colors.ink3),
    )
}

// ---------------------------------------------------------------------------------------------
// Text

/** Screen title, 34 Bold. No side padding: put it inside the screen's 16 dp margin. [trailing] sits at the end. */
@Composable
fun LargeTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = text,
            style = DoTheme.type.largeTitle,
            color = DoTheme.colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        trailing()
    }
}

/** Group label above a card: 13 SemiBold, ink2, 16 dp in from the card edge, 8 dp above it. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = SectionLabelStyle,
        color = DoTheme.colors.ink2,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/**
 * Text whose characters roll like an odometer when they change (up when a digit grows, down when it shrinks).
 * Use with a tabular style (hero, heroSmall) so widths never jump. Cross-fades when motion is reduced.
 */
@Composable
fun RollingNumber(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = DoTheme.type.hero,
    color: Color = DoTheme.colors.ink,
) {
    val motion = DoTheme.motion
    Row(modifier = modifier.semantics(mergeDescendants = true) {}) {
        text.forEachIndexed { index, char ->
            // Key from the right so units stay put when the number gains a digit.
            key(text.length - index) {
                AnimatedContent(
                    targetState = char,
                    modifier = Modifier.clipToBounds(),
                    transitionSpec = {
                        if (motion.reduce) {
                            fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                        } else {
                            val up = targetState > initialState
                            (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { h -> if (up) h else -h } +
                                fadeIn(tween(180))) togetherWith
                                (slideOutVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { h -> if (up) -h else h } +
                                    fadeOut(tween(120))) using SizeTransform(clip = true)
                        }
                    },
                    label = "roll",
                ) { c ->
                    Text(text = c.toString(), style = style, color = color, maxLines = 1)
                }
            }
        }
    }
}
