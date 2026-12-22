package app.dowidget.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dowidget.design.DoTheme
import app.dowidget.design.GlassTints
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.liquidGlass
import app.dowidget.design.rememberHaptics
import app.dowidget.design.rememberPressScale
import coil3.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.flow.drop
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class NavTab(val label: String, @param:DrawableRes val icon: Int?)

internal val NavTabs = listOf(
    NavTab("Widget", R.drawable.ph_squares_four),
    NavTab("Profil", null),          // avatar
    NavTab("Setelan", R.drawable.ph_gear),
)

/** Current pager position as a float page index (0..2), read lazily so callers only re-draw. */
internal fun PagerState.position(): Float =
    (currentPage + currentPageOffsetFraction).coerceIn(0f, (pageCount - 1).toFloat())

/**
 * Floating liquid-glass tab bar: 296 x 64 pill, three 96 dp items, a lens that rides the pager offset
 * continuously. Drag anywhere on the bar to scrub the lens (and the pages) and release to spring to the
 * nearest tab. Tap an item to jump.
 */
@Composable
internal fun GlassNav(
    pager: PagerState,
    backdrop: Backdrop,
    avatarUri: String?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val dark = colors.isDark
    val density = LocalDensity.current
    val haptics by rememberUpdatedState(rememberHaptics())
    val select by rememberUpdatedState(onSelect)

    val itemWidthPx = with(density) { NavItemWidth.toPx() }
    var dragging by remember { mutableStateOf(false) }
    val lensScale = animateFloatAsState(if (dragging) 1.14f else 1f, motion.spring(), label = "lensScale")

    Box(
        modifier = modifier
            .size(NavWidth, NavHeight)
            .liquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                surface = GlassTints.surface(dark),
                fallback = GlassTints.fallback(dark),
                blurRadius = 12.dp,
                refractionHeight = 20.dp,
                refractionAmount = 28.dp,
                highlightAlpha = if (dark) 0.35f else 0.8f,
                shadowRadius = 24.dp,
                shadowColor = GlassTints.shadow(dark),
            )
            .pointerInput(pager, itemWidthPx) {
                val flingPx = 400.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var lastIndex = pager.currentPage
                    val scrub: (Float) -> Unit = { dx ->
                        val info = pager.layoutInfo
                        val pagePx = (info.pageSize + info.pageSpacing).toFloat()
                        val ratio = if (pagePx > 0f) pagePx / itemWidthPx else 1f
                        pager.dispatchRawDelta(dx * ratio)
                        val index = pager.position().roundToInt()
                        if (index != lastIndex) {
                            lastIndex = index
                            haptics.tick()
                        }
                    }
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                        change.consume()
                        dragging = true
                        tracker.addPosition(change.uptimeMillis, change.position)
                        scrub(overSlop)
                    }
                    if (slop != null) {
                        dragging = true
                        val ended = horizontalDrag(slop.id) { change ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            scrub(change.positionChange().x)
                        }
                        dragging = false
                        val pos = pager.position()
                        val v = if (ended) tracker.calculateVelocity().x else 0f
                        val target = when {
                            v > flingPx -> ceil(pos)
                            v < -flingPx -> floor(pos)
                            else -> pos.roundToInt().toFloat()
                        }.toInt().coerceIn(0, NavTabs.lastIndex)
                        select(target)
                    }
                }
            }
            .padding(NavPadding),
    ) {
        // The lens: refracts the content under it on Android 13+, frosted on 12, solid below.
        Box(
            Modifier
                .offset { IntOffset((pager.position() * itemWidthPx).roundToInt(), 0) }
                .size(NavItemWidth, NavItemHeight)
                .liquidGlass(
                    backdrop = backdrop,
                    shape = CircleShape,
                    surface = GlassTints.lens(dark),
                    fallback = GlassTints.lens(dark),
                    blurRadius = 4.dp,
                    refractionHeight = 12.dp,
                    refractionAmount = 20.dp,
                    highlightAlpha = if (dark) 0.25f else 0.6f,
                    shadowRadius = 0.dp,
                    layerBlock = {
                        val s = lensScale.value
                        scaleX = s
                        scaleY = 1f + (s - 1f) * 0.5f
                    },
                ),
        )
        Row(Modifier.fillMaxSize()) {
            NavTabs.forEachIndexed { index, tab ->
                NavItem(
                    tab = tab,
                    index = index,
                    pager = pager,
                    avatarUri = avatarUri,
                    onClick = { select(index) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.NavItem(
    tab: NavTab,
    index: Int,
    pager: PagerState,
    avatarUri: String?,
    onClick: () -> Unit,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val haptics = rememberHaptics()

    // 1 when the lens sits on this item, fading to 0 one item away. Follows the drag/swipe continuously.
    val amount = (1f - abs(pager.position() - index)).coerceIn(0f, 1f)
    val tint = lerp(colors.ink2, colors.accent, amount)
    val selected = pager.currentPage == index

    val interaction = remember { MutableInteractionSource() }
    val press by rememberPressScale(interaction, pressedScale = 0.86f)
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(index, motion.reduce) {
        if (motion.reduce) return@LaunchedEffect
        snapshotFlow { pager.currentPage == index }
            .drop(1)
            .collect { now ->
                if (now) {
                    bounce.animateTo(1.2f, spring(dampingRatio = 0.6f, stiffness = 1500f))
                    bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                }
            }
    }

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = {
                    if (!selected) haptics.tick()
                    onClick()
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer {
                    val s = bounce.value * press
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
        ) {
            if (tab.icon != null) {
                PhIcon(tab.icon, contentDescription = null, tint = tint, size = 26.dp)
            } else {
                NavAvatar(uri = avatarUri, tint = tint, ring = colors.accent.copy(alpha = amount))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = DoTheme.type.caption.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

/** Profile photo, or the user-circle icon until one is picked (or if it fails to load). Accent ring when selected. */
@Composable
private fun NavAvatar(uri: String?, tint: Color, ring: Color) {
    Box(contentAlignment = Alignment.Center) {
        PhIcon(R.drawable.ph_user_circle, contentDescription = null, tint = tint, size = 28.dp)
        if (!uri.isNullOrBlank()) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(2.dp, ring, CircleShape),
            )
        }
    }
}
