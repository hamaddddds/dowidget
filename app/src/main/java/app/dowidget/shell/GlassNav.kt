package app.dowidget.shell

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dowidget.design.DoTheme
import app.dowidget.design.GlassSupported
import app.dowidget.design.GlassTints
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.liquidGlass
import app.dowidget.design.rememberHaptics
import app.dowidget.design.rememberPressScale
import coil3.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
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

/** Current pager position as a float page index (0..2). Read it only in layout/draw lambdas. */
internal fun PagerState.position(): Float =
    (currentPage + currentPageOffsetFraction).coerceIn(0f, (pageCount - 1).toFloat())

// ---------------------------------------------------------------------------------------------
// Lens state

/**
 * Where the selected-tab lens is, in page units (0 = Widget, 1 = Profil, 2 = Setelan), and who drives it.
 *
 * - Idle: the lens rides the pager ([PagerState.position]), so a page swipe moves it continuously.
 * - Dragging: the lens follows the finger 1:1 (keeping the grab point) and the pager follows the lens.
 * - Settling: a spring (tap, release, back, deep link) moves the lens and the pager follows it.
 *
 * Everything here is snapshot state read only inside offset { } / graphicsLayer { } lambdas, so a drag or
 * a swipe never recomposes the nav. Pointer writes are synchronous, so the lens has no frame of lag.
 */
@Stable
internal class NavLensState(
    val pager: PagerState,
    private val scope: CoroutineScope,
) {
    var reduce: Boolean = false
    private val last: Float get() = (pager.pageCount - 1).toFloat()

    var dragging by mutableStateOf(false)
        private set
    var settling by mutableStateOf(false)
        private set

    /** The lens drives the pager (drag or settle). */
    val owned: Boolean get() = dragging || settling

    private var finger by mutableFloatStateOf(0f)
    private var grabBase by mutableFloatStateOf(0f)
    private var grabDecay by mutableFloatStateOf(1f)
    private var settlePos by mutableFloatStateOf(0f)

    /** 0..1 pressed look: bigger, clearer, magnifying. */
    var press by mutableFloatStateOf(0f)
        private set

    /** Smoothed lens speed in pages per second; updated per frame only while something moves. */
    var speed by mutableFloatStateOf(0f)
        private set

    private var settleJob: Job? = null
    private var pressJob: Job? = null
    private var grabJob: Job? = null
    private var syncJob: Job? = null
    private var settleGeneration = 0

    /** Lens position in page units, rubber-banded past the ends. */
    fun position(): Float = when {
        dragging -> rubber(finger - grabBase * grabDecay)
        settling -> settlePos.coerceIn(-0.12f, last + 0.12f)
        else -> pager.position()
    }

    private fun rubber(x: Float): Float = when {
        x < 0f -> (x * 0.28f).coerceAtLeast(-0.22f)
        x > last -> (last + (x - last) * 0.28f).coerceAtMost(last + 0.22f)
        else -> x
    }

    // -- press ---------------------------------------------------------------------------------

    fun pressIn() = animatePress(1f, if (reduce) tween(120) else spring(dampingRatio = 0.62f, stiffness = 700f))

    fun pressOut() = animatePress(0f, if (reduce) tween(120) else spring(dampingRatio = 0.7f, stiffness = 420f))

    private fun animatePress(target: Float, spec: AnimationSpec<Float>) {
        pressJob?.cancel()
        val from = press
        if (from == target) return
        pressJob = scope.launch {
            animate(initialValue = from, targetValue = target, animationSpec = spec) { v, _ -> press = v }
        }
    }

    // -- drag ----------------------------------------------------------------------------------

    /**
     * Start a drag with the finger at [fingerPage]. [keepGrab] (the finger went down on the lens) keeps the
     * grab point like a real object; otherwise the lens glides under the finger first.
     */
    fun beginDrag(fingerPage: Float, keepGrab: Boolean) {
        val current = position()
        settleJob?.cancel()
        settleGeneration++
        settling = false
        finger = fingerPage
        grabBase = fingerPage - current
        grabDecay = 1f
        dragging = true
        grabJob?.cancel()
        if (!keepGrab) {
            grabJob = scope.launch {
                animate(
                    initialValue = 1f,
                    targetValue = 0f,
                    animationSpec = if (reduce) tween(90) else spring(dampingRatio = 0.85f, stiffness = 900f),
                ) { v, _ -> grabDecay = v }
            }
        }
        pressIn()
    }

    fun dragTo(fingerPage: Float) {
        finger = fingerPage
    }

    /** Release with [velocity] in pages/second: spring to the projected neighbour tab. */
    fun endDrag(velocity: Float) {
        if (!dragging) return
        val pos = position()
        val projected = pos + velocity * 0.16f
        val low = (ceil(pos) - 1f).coerceAtLeast(0f)
        val high = (floor(pos) + 1f).coerceAtMost(last)
        val target = projected.roundToInt().toFloat().coerceIn(low, high).coerceIn(0f, last).toInt()
        grabJob?.cancel()
        pressOut()
        settleFrom(pos, target, velocity)
    }

    fun cancelDrag() {
        if (!dragging) return
        val pos = position()
        grabJob?.cancel()
        pressOut()
        settleFrom(pos, pos.roundToInt().coerceIn(0, last.toInt()), 0f)
    }

    // -- settle --------------------------------------------------------------------------------

    /** Spring the lens (and the pager behind it) to [index]. Used by taps, back and deep links. */
    fun animateTo(index: Int) {
        val target = index.coerceIn(0, last.toInt())
        if (!owned && pager.currentPage == target && pager.currentPageOffsetFraction == 0f) return
        settleFrom(position(), target, 0f)
    }

    /** Jump without motion (before the shell has entered). */
    fun snapTo(index: Int) {
        val target = index.coerceIn(0, last.toInt())
        settleJob?.cancel()
        settleGeneration++
        grabJob?.cancel()
        dragging = false
        settling = false
        settleJob = scope.launch { pager.scrollToPage(target) }
    }

    private fun settleFrom(from: Float, target: Int, velocity: Float) {
        settleJob?.cancel()
        val generation = ++settleGeneration
        dragging = false
        settlePos = from
        settling = true
        settleJob = scope.launch {
            try {
                if (reduce) {
                    settlePos = target.toFloat()
                } else {
                    animate(
                        initialValue = from,
                        targetValue = target.toFloat(),
                        initialVelocity = velocity,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = 420f),
                    ) { v, _ -> settlePos = v }
                }
                pager.scrollToPage(target)
            } finally {
                // Never leave the lens stuck in "settling" (e.g. a page drag cancelled the scroll), but a
                // newer settle / drag owns the flag once it has started.
                if (generation == settleGeneration) settling = false
            }
        }
    }

    /** The user grabbed the pages themselves: hand the lens back to the pager. */
    fun yieldToPager() {
        if (!owned) return
        settleJob?.cancel()
        settleGeneration++
        grabJob?.cancel()
        dragging = false
        settling = false
        pressOut()
    }

    // -- long-running helpers, launched by rememberNavLensState / GlassNav ------------------------

    /** Keeps the pager under the lens while the lens drives. Absolute and idempotent (conflated). */
    suspend fun syncPager() {
        snapshotFlow { if (owned) position() else Float.NaN }
            .filter { !it.isNaN() }
            .collect { p ->
                val c = p.coerceIn(0f, last)
                val page = c.roundToInt()
                val fraction = (c - page).coerceIn(-0.5f, 0.5f)
                if (pager.currentPage != page || abs(pager.currentPageOffsetFraction - fraction) > 0.0005f) {
                    // In its own child job: a user drag on the pages cancels the scroll's job (MutatorMutex),
                    // and that must not cancel this long-running collector.
                    syncJob?.cancel()
                    syncJob = scope.launch { pager.scrollToPage(page, fraction) }
                }
            }
    }

    /** Smoothed speed for the stretch. Asks for frames only while something moves, then stops. */
    suspend fun trackSpeed() {
        snapshotFlow { dragging || settling || pager.isScrollInProgress }
            .filter { it }
            .collect {
                var lastPos = position()
                var lastNanos = 0L
                var smoothed = speed
                while (true) {
                    val moving = withFrameNanos { now ->
                        val pos = position()
                        val stillMoving = dragging || settling || pager.isScrollInProgress
                        if (lastNanos != 0L) {
                            val dt = ((now - lastNanos) / 1_000_000_000f).coerceAtLeast(0.001f)
                            val instant = if (stillMoving) (pos - lastPos) / dt else 0f
                            smoothed += (instant - smoothed) * 0.35f
                            if (abs(smoothed) < 0.02f) smoothed = 0f
                            speed = smoothed
                        }
                        lastPos = pos
                        lastNanos = now
                        stillMoving
                    }
                    if (!moving && smoothed == 0f) break
                }
            }
    }
}

@Composable
internal fun rememberNavLensState(pager: PagerState): NavLensState {
    val scope = rememberCoroutineScope()
    val reduce = DoTheme.motion.reduce
    val state = remember(pager, scope) { NavLensState(pager, scope) }
    state.reduce = reduce
    LaunchedEffect(state) { state.syncPager() }
    LaunchedEffect(state) {
        pager.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) state.yieldToPager()
        }
    }
    return state
}

// ---------------------------------------------------------------------------------------------
// Nav

/**
 * Floating liquid-glass tab bar: 296 x 64 pill, three 96 dp items and a glass lens on the selected tab.
 * - Press the lens and drag: it follows the finger 1:1, swells out of the bar, stretches in the drag
 *   direction and magnifies what is under it. Release springs it to the nearest tab (velocity-aware fling),
 *   with a haptic tick on every tab it crosses. Press elsewhere on the bar and drag: the lens glides under
 *   the finger first, then follows.
 * - Tap a tab: the lens springs there. Swipe the pages: the lens follows the page offset continuously.
 * [enter] is the entrance progress (0..1, springs may overshoot), [iconIn] the per-icon stagger and
 * [hidden] 0..1 slides the bar away (keyboard up). All are read in the layer phase only.
 */
@Composable
internal fun GlassNav(
    lens: NavLensState,
    backdrop: Backdrop,
    avatarUri: String?,
    enter: () -> Float,
    iconIn: (Int) -> Float,
    hidden: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val reduce = DoTheme.motion.reduce
    val dark = colors.isDark
    val density = LocalDensity.current
    val haptics by rememberUpdatedState(rememberHaptics())

    val itemWidthPx = with(density) { NavItemWidth.toPx() }
    val padPx = with(density) { NavPadding.toPx() }
    val enterLift = with(density) { 40.dp.toPx() }
    val hideDrop = with(density) { 160.dp.toPx() }

    LaunchedEffect(lens) { lens.trackSpeed() }

    val currentEnter by rememberUpdatedState(enter)
    val currentHidden by rememberUpdatedState(hidden)

    // Built once per theme / backdrop: never rebuilt by a drag, a swipe or a theme colour frame.
    // Only the scale goes through the glass (it must, for the refraction); translation and alpha sit on
    // the outer layer, which the backdrop sampling handles.
    val navGlass = remember(backdrop, dark, reduce) {
        Modifier.liquidGlass(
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
            blurProgress = if (reduce) null else ({ currentEnter().coerceIn(0f, 1f) }),
            layerBlock = {
                if (!reduce) {
                    val s = 0.86f + 0.14f * currentEnter()
                    scaleX = s
                    scaleY = s
                }
            },
        )
    }

    val lensGlass = remember(backdrop, dark, reduce, lens) {
        val lensLayer: GraphicsLayerScope.() -> Unit = {
            val p = lens.press
            val stretch = if (reduce) 0f else (abs(lens.speed) * 0.032f).coerceAtMost(0.26f)
            val pop = if (reduce) 1f else 0.6f + 0.4f * currentEnter().coerceIn(0f, 1f)
            scaleX = pop * (1f + 0.16f * p) * (1f + stretch)
            scaleY = pop * (1f + 0.12f * p) * (1f - stretch * 0.42f)
        }
        if (GlassSupported) {
            Modifier.liquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                surface = GlassTints.lensGlass(dark),
                fallback = GlassTints.lens(dark),
                blurRadius = 12.dp,          // a small area: cheap next to the bar's own blur
                refractionHeight = 14.dp,
                refractionAmount = 24.dp,
                highlightAlpha = if (dark) 0.45f else 0.9f,
                shadowRadius = if (reduce) 0.dp else 10.dp,
                shadowColor = GlassTints.shadow(dark),
                surfaceAlpha = { 1f - 0.5f * lens.press },
                magnify = if (reduce) null else ({ 1f + 0.16f * lens.press }),
                layerBlock = lensLayer,
            )
        } else {
            Modifier.liquidGlass(
                backdrop = backdrop,
                shape = CircleShape,
                surface = GlassTints.lens(dark),
                fallback = GlassTints.lens(dark),
                highlightAlpha = 0f,
                shadowRadius = 0.dp,
                surfaceAlpha = { 1f - 0.25f * lens.press },
                layerBlock = lensLayer,
            )
        }
    }

    Box(
        modifier = modifier
            .size(NavWidth, NavHeight)
            .graphicsLayer {
                val e = currentEnter()
                val h = currentHidden()
                alpha = e.coerceIn(0f, 1f) * (1f - h)
                translationY = (if (reduce) 0f else (1f - e) * enterLift) + h * hideDrop
            }
            .pointerInput(lens, itemWidthPx, padPx) {
                // ~300 dp/s at 96 dp per tab.
                val flingPagesPerSecond = 3.2f
                // Finger x (px, in the bar) -> lens position in page units (lens centred under the finger).
                fun toPage(x: Float): Float = (x - padPx - itemWidthPx / 2f) / itemWidthPx
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPage = toPage(down.position.x)
                    val onLens = abs(downPage - lens.position()) <= 0.5f
                    if (onLens) lens.pressIn()
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var lastIndex = lens.position().roundToInt()

                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        lens.beginDrag(toPage(change.position.x), keepGrab = onLens)
                    }
                    if (slop == null) {
                        if (onLens) lens.pressOut()
                        return@awaitEachGesture
                    }
                    if (!lens.dragging) lens.beginDrag(toPage(slop.position.x), keepGrab = onLens)

                    val ended = horizontalDrag(slop.id) { change ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        lens.dragTo(toPage(change.position.x))
                        val index = lens.position().roundToInt()
                        if (index != lastIndex) {
                            lastIndex = index
                            haptics.tick()
                        }
                    }
                    if (ended) {
                        val v = tracker.calculateVelocity().x / itemWidthPx
                        // A slow release just settles to the nearest tab; a flick carries to the next one.
                        lens.endDrag(if (abs(v) < flingPagesPerSecond) v * 0.5f else v)
                    } else {
                        lens.cancelDrag()
                    }
                }
            },
    ) {
        // The bar's glass. The lens is a sibling, not a child, so it can swell out of the bar unclipped.
        Box(Modifier.fillMaxSize().then(navGlass))
        Box(Modifier.fillMaxSize().padding(NavPadding)) {
            Box(
                Modifier
                    .offset { IntOffset((lens.position() * itemWidthPx).roundToInt(), 0) }
                    .size(NavItemWidth, NavItemHeight)
                    .then(lensGlass),
            )
            Row(Modifier.fillMaxSize()) {
                NavTabs.forEachIndexed { index, tab ->
                    NavItem(
                        tab = tab,
                        index = index,
                        lens = lens,
                        avatarUri = avatarUri,
                        iconIn = iconIn,
                        onClick = { lens.animateTo(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.NavItem(
    tab: NavTab,
    index: Int,
    lens: NavLensState,
    avatarUri: String?,
    iconIn: (Int) -> Float,
    onClick: () -> Unit,
) {
    val colors = DoTheme.colors
    val reduce = DoTheme.motion.reduce
    val haptics = rememberHaptics()
    val pager = lens.pager
    val lift = with(LocalDensity.current) { 10.dp.toPx() }

    // Recomposes only when this item's selection flips, never per scroll frame.
    val selected by remember(pager, index) { derivedStateOf { pager.currentPage == index } }

    val interaction = remember { MutableInteractionSource() }
    val press by rememberPressScale(interaction, pressedScale = 0.86f)
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(index, reduce) {
        if (reduce) return@LaunchedEffect
        snapshotFlow { pager.currentPage == index }
            .drop(1)
            .collect { now ->
                if (now) {
                    bounce.animateTo(1.18f, spring(dampingRatio = 0.6f, stiffness = 1500f))
                    bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                }
            }
    }

    // 1 when the lens sits on this item, 0 one item away. Read in the layer phase only.
    val amount: () -> Float = remember(lens, index) {
        { (1f - abs(lens.position() - index)).coerceIn(0f, 1f) }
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
            )
            .graphicsLayer {
                val t = iconIn(index)
                alpha = t.coerceIn(0f, 1f)
                if (!reduce) {
                    translationY = (1f - t) * lift
                    val s = 0.7f + 0.3f * t
                    scaleX = s
                    scaleY = s
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .graphicsLayer {
                    // The icon under the pressed lens swells with it (the lens "magnifies" it).
                    val s = bounce.value * press * (1f + 0.14f * lens.press * amount())
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
        ) {
            // Two stacked tints cross-faded in the layer phase: no recomposition while the lens moves.
            if (tab.icon != null) {
                PhIcon(tab.icon, contentDescription = null, tint = colors.ink2, size = 26.dp)
                PhIcon(
                    tab.icon,
                    contentDescription = null,
                    tint = colors.accent,
                    size = 26.dp,
                    modifier = Modifier.graphicsLayer { alpha = amount() },
                )
            } else {
                NavAvatar(uri = avatarUri, tint = colors.ink2, accent = colors.accent, amount = amount)
            }
        }
        Spacer(Modifier.height(2.dp))
        Box(contentAlignment = Alignment.Center) {
            val labelStyle = DoTheme.type.caption.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            )
            Text(text = tab.label, style = labelStyle, color = colors.ink2, maxLines = 1)
            Text(
                text = tab.label,
                style = labelStyle,
                color = colors.accent,
                maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = amount() },
            )
        }
    }
}

/** Profile photo, or the user-circle icon until one is picked (or if it fails). Accent ring follows the lens. */
@Composable
private fun NavAvatar(uri: String?, tint: Color, accent: Color, amount: () -> Float) {
    Box(contentAlignment = Alignment.Center) {
        PhIcon(R.drawable.ph_user_circle, contentDescription = null, tint = tint, size = 28.dp)
        PhIcon(
            R.drawable.ph_user_circle,
            contentDescription = null,
            tint = accent,
            size = 28.dp,
            modifier = Modifier.graphicsLayer { alpha = amount() },
        )
        if (!uri.isNullOrBlank()) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape),
            )
            Box(
                Modifier
                    .size(28.dp)
                    .graphicsLayer { alpha = amount() }
                    .border(2.dp, accent, CircleShape),
            )
        }
    }
}
