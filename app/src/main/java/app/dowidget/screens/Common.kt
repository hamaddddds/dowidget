package app.dowidget.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoTheme
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.WidgetSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Shared helpers for the app screens. Everything here is internal to app.dowidget.screens.
// Grid: 8 dp, screen margin 16 dp, 12 dp between cards, card radius 22, inner boxes 14, pills round.
// ---------------------------------------------------------------------------------------------

internal val ScreenMargin = 16.dp
internal val CardGap = 12.dp
internal val CardShape = RoundedCornerShape(22.dp)
internal val BoxShape = RoundedCornerShape(14.dp)

/** Saves that must outlive the screen (e.g. a debounced text save when the tab is left). */
internal val saveScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * The widget snapshot every preview renders from. One shared upstream for the whole app (the route chip, the
 * Widget tab and Profile used to each run their own, and each rebuilds the snapshot from disk on every change),
 * kept warm 5 s after the last screen stops watching, so switching tabs shows the current data at once instead of
 * the demo sample followed by a jump. Starts with the demo sample so nothing is ever blank.
 */
@Composable
internal fun rememberSnapshot(): State<WidgetSnapshot> {
    val context = LocalContext.current
    val flow = remember(context) { SharedSnapshot.get(context) }
    return flow.collectAsStateWithLifecycle()
}

private object SharedSnapshot {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    private var flow: StateFlow<WidgetSnapshot>? = null

    fun get(context: Context): StateFlow<WidgetSnapshot> = flow ?: synchronized(this) {
        flow ?: DoData.get(context.applicationContext).snapshots.snapshot
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000L), Samples.snapshot(System.currentTimeMillis()))
            .also { flow = it }
    }
}

/**
 * Saves [value] [delayMs] after the last change. A pending save still runs when the composable leaves.
 * The first value (what was loaded) is never saved back.
 */
@Composable
internal fun <T> DebouncedSaver(value: T, delayMs: Long = 400L, save: suspend (T) -> Unit) {
    val holder = remember { SaveHolder(value) }
    val currentSave by rememberUpdatedState(save)
    holder.latest = value
    LaunchedEffect(value) {
        if (value == holder.saved) return@LaunchedEffect
        delay(delayMs)
        holder.saved = value
        val fn = currentSave
        saveScope.launch { fn(value) }
    }
    DisposableEffect(Unit) {
        onDispose {
            val pending = holder.latest
            if (pending != holder.saved) {
                holder.saved = pending
                val fn = currentSave
                saveScope.launch { fn(pending) }
            }
        }
    }
}

private class SaveHolder<T>(initial: T) {
    var saved: T = initial
    var latest: T = initial
}

/** Fade + rise once per key: list items stagger 40 ms apart (max 8), and never replay on scroll. */
@Composable
internal fun Modifier.staggerOnce(index: Int, alreadyShown: Boolean, onShown: () -> Unit): Modifier {
    val motion = DoTheme.motion
    val anim = remember { Animatable(if (alreadyShown || motion.reduce) 1f else 0f) }
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(Unit) {
        if (anim.value < 1f) {
            delay(40L * index.coerceIn(0, 8))
            anim.animateTo(1f, motion.gentle())
        }
        shown()
    }
    return this.graphicsLayer {
        val v = anim.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * 24.dp.toPx()
    }
}

/** Solid tile with a white filled icon (settings rows, widget cards). */
@Composable
internal fun IconTile(
    @DrawableRes icon: Int,
    color: Color,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    radius: Dp = 8.dp,
    tint: Color = Color.White,
) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(radius)).background(color),
        contentAlignment = Alignment.Center,
    ) { PhIcon(icon, null, tint = tint, size = iconSize) }
}

/** Grouped list card (iOS inset grouped). Title sits above, aligned with row text via SectionLabel. */
@Composable
internal fun Group(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            app.dowidget.design.SectionLabel(title) // carries its own 8 dp below
        }
        Column(
            Modifier.fillMaxWidth().clip(CardShape).background(DoTheme.colors.card),
            content = content,
        )
    }
}

/** 1 dp separator, inset past the icon tile (16 + 32 + 16). */
@Composable
internal fun RowDivider(start: Dp = 64.dp) {
    Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(DoTheme.colors.box))
}

/** A full-width row with a soft press highlight (scale feels wrong on edge-to-edge rows). */
@Composable
internal fun PressRow(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    minHeight: Dp = 56.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg by animateColorAsState(
        if (pressed && onClick != null) DoTheme.colors.box else Color.Transparent,
        animationSpec = DoTheme.motion.fade(),
        label = "rowPress",
    )
    val click = if (onClick != null) Modifier.clickable(interactionSource = source, indication = null, onClick = onClick) else Modifier
    Row(
        modifier.fillMaxWidth().heightIn(min = minHeight).background(bg).then(click).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Icon tile + label + trailing slot, 56 dp. */
@Composable
internal fun SettingRow(
    @DrawableRes icon: Int,
    tile: Color,
    label: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    PressRow(onClick) {
        IconTile(icon, tile)
        Spacer(Modifier.width(16.dp))
        Text(label, style = DoTheme.type.body, color = DoTheme.colors.ink, modifier = Modifier.weight(1f), maxLines = 1)
        trailing()
    }
}

@Composable
internal fun ToggleRow(@DrawableRes icon: Int, tile: Color, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(icon, tile, label, onClick = { onChange(!checked) }) {
        Spacer(Modifier.width(12.dp))
        app.dowidget.design.DoToggle(checked = checked, onCheckedChange = onChange)
    }
}

/** Search box: 40 dp, box color, radius 14, filled magnifier, animated clear button. */
@Composable
internal fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(40.dp).clip(BoxShape).background(colors.box).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The magnifier lights up in the accent while a search is active.
        val glass by animateColorAsState(
            if (value.isNotEmpty()) colors.accent else colors.ink2,
            animationSpec = DoTheme.motion.fade(),
            label = "searchGlass",
        )
        PhIcon(R.drawable.ph_magnifying_glass, null, tint = glass, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, style = DoTheme.type.body, color = colors.ink2, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = DoTheme.type.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(
            visible = value.isNotEmpty(),
            enter = fadeIn(DoTheme.motion.fade()) + scaleIn(DoTheme.motion.spring(), initialScale = 0.6f),
            exit = fadeOut(DoTheme.motion.fade()) + scaleOut(DoTheme.motion.fade(), targetScale = 0.6f),
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(colors.ink3), contentAlignment = Alignment.Center) {
                    PhIcon(R.drawable.ph_x, "Hapus", tint = colors.card, size = 11.dp)
                }
            }
        }
    }
}

/** Plain text field for grouped rows (right-aligned value, like iOS). */
@Composable
internal fun RowTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = DoTheme.type.body,
    color: Color = DoTheme.colors.ink,
    numeric: Boolean = false,
    align: TextAlign = TextAlign.End,
) {
    val colors = DoTheme.colors
    val focus = LocalFocusManager.current
    Box(modifier, contentAlignment = if (align == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart) {
        if (value.isEmpty()) {
            Text(placeholder, style = style.copy(textAlign = align), color = colors.ink3, maxLines = 1, modifier = Modifier.fillMaxWidth())
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style.copy(color = color, textAlign = align),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Segmented control with a sliding spring thumb. */
@Composable
internal fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    item: (@Composable (index: Int, selected: Boolean) -> Unit)? = null,
) {
    val colors = DoTheme.colors
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height).clip(BoxShape).background(colors.box).padding(3.dp),
    ) {
        val w = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(w * selected, animationSpec = DoTheme.motion.spring(), label = "segThumb")
        Box(
            Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(11.dp))
                .background(if (colors.isDark) colors.box2 else colors.card),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(interactionSource = source, indication = null) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (item != null) item(i, i == selected)
                    else Text(
                        label,
                        style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Live widget previews. The previews themselves belong to the widget owners (XxxPreview in :widgets); these hosts
// keep them cheap: nothing heavy composes while a card is still moving, sizes are pager pages composed lazily, and
// every per-frame value (stage height, page scale/alpha, fade) is read in the layout or draw phase only.
// ---------------------------------------------------------------------------------------------

private val StagePadH = 16.dp
private val StagePadV = 24.dp

private fun stageWall(dark: Boolean): Color = if (dark) Color(0xFF1B2535) else Color(0xFFD8E3F0)

/** One scale per card: fit a 4-wide widget into the stage, so every size keeps its true proportions. */
private fun stageScale(stageWidth: Dp): Float = ((stageWidth - StagePadH * 2) / WidgetSize.S4x4.widthDp.dp).coerceIn(0.5f, 1.2f)

/**
 * The size pager of a widget card. One page per size; swipe or let the chips drive [pagerState]. The stage height
 * glides between the sizes' heights as you swipe (layout phase only), neighbour pages shrink and dim slightly.
 * [pageLive] says which pages may compose their real preview; the rest show a silhouette.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PreviewPager(
    spec: WidgetSpec,
    pagerState: PagerState,
    snapshot: State<WidgetSnapshot>,
    pageLive: (Int) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = DoTheme.colors.isDark
    val sizes = spec.sizes
    val last = (sizes.size - 1).coerceAtLeast(0)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = stageScale(maxWidth)
        val heights = remember(sizes, scale) { sizes.map { (it.heightDp * scale).dp + StagePadV * 2 } }
        val tallest = heights.fold(StagePadV * 2) { a, b -> if (b > a) b else a }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(BoxShape)
                .background(stageWall(dark))
                .layout { measurable, constraints ->
                    val tallPx = tallest.roundToPx()
                    val placeable = measurable.measure(constraints.copy(minHeight = tallPx, maxHeight = tallPx))
                    val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, last.toFloat())
                    val i = pos.toInt().coerceIn(0, last)
                    val j = (i + 1).coerceAtMost(last)
                    val f = pos - i
                    val hi = heights.getOrElse(i) { tallest }.toPx()
                    val hj = heights.getOrElse(j) { tallest }.toPx()
                    val h = (hi + (hj - hi) * f).roundToInt().coerceIn(0, tallPx)
                    layout(placeable.width, h) { placeable.place(0, (h - tallPx) / 2) }
                },
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().height(tallest),
                beyondViewportPageCount = 0,
                key = { page -> sizes[page].name },
            ) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val d = abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                            val k = 1f - 0.1f * d
                            scaleX = k
                            scaleY = k
                            alpha = 1f - 0.55f * d
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    PreviewSlot(spec, sizes[page], scale, snapshot, dark, pageLive(page))
                }
            }
        }
    }
}

/**
 * The "wallpaper" stage for one live widget preview (Profile uses it for the Kartu widget). Switching size
 * crossfades with a spring pop. [live] false shows only the silhouette.
 */
@Composable
internal fun PreviewStage(
    spec: WidgetSpec,
    size: WidgetSize,
    snapshot: WidgetSnapshot,
    modifier: Modifier = Modifier,
    live: Boolean = true,
) {
    val motion = DoTheme.motion
    val dark = DoTheme.colors.isDark
    val snap = rememberUpdatedState(snapshot)
    BoxWithConstraints(
        modifier.fillMaxWidth().clip(BoxShape).background(stageWall(dark)).padding(vertical = StagePadV),
        contentAlignment = Alignment.Center,
    ) {
        val scale = stageScale(maxWidth)
        AnimatedContent(
            targetState = size,
            transitionSpec = {
                if (motion.reduce) fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                else (fadeIn(motion.fade()) + scaleIn(motion.spring(), initialScale = 0.9f)) togetherWith
                    (fadeOut(motion.fade()) + scaleOut(motion.fade(), targetScale = 0.96f))
            },
            contentAlignment = Alignment.Center,
            label = "previewSize",
        ) { s -> PreviewSlot(spec, s, scale, snap, dark, live) }
    }
}

/**
 * One preview at [scale]: a silhouette (accent-tinted rounded rect + the widget's icon) that costs nothing, and
 * the real preview on top once [live], fading in over 150 ms while the silhouette fades out.
 */
@Composable
private fun PreviewSlot(
    spec: WidgetSpec,
    size: WidgetSize,
    scale: Float,
    snapshot: State<WidgetSnapshot>,
    dark: Boolean,
    live: Boolean,
) {
    val motion = DoTheme.motion
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(live) {
        if (live) reveal.animateTo(1f, motion.fade()) else reveal.snapTo(0f)
    }
    Box(Modifier.size((size.widthDp * scale).dp, (size.heightDp * scale).dp), contentAlignment = Alignment.Center) {
        Silhouette(
            spec,
            radius = (22f * scale).dp,
            dark = dark,
            modifier = Modifier.matchParentSize().graphicsLayer { alpha = 1f - reveal.value },
        )
        if (live) {
            Box(
                Modifier.requiredSize(size.widthDp.dp, size.heightDp.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = reveal.value
                },
            ) { spec.preview(size, snapshot.value, dark) }
        }
    }
}

@Composable
private fun Silhouette(spec: WidgetSpec, radius: Dp, dark: Boolean, modifier: Modifier = Modifier) {
    val accent = Color(spec.accent)
    val base = if (dark) Color(0xFF2C2C2E) else Color.White.copy(alpha = 0.75f)
    Box(
        modifier.clip(RoundedCornerShape(radius)).background(base).background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { PhIcon(spec.iconRes, null, tint = accent.copy(alpha = 0.6f), size = 22.dp) }
}

/** Plain centered message with a big filled icon (empty and error states). */
@Composable
internal fun EmptyNote(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PhIcon(icon, null, tint = DoTheme.colors.ink3, size = 32.dp)
        Spacer(Modifier.height(8.dp))
        Text(text, style = DoTheme.type.callout, color = DoTheme.colors.ink2, textAlign = TextAlign.Center)
    }
}

/** Operator color, shown as a small solid rounded square. */
internal fun operatorColor(op: String): Color = when (op.uppercase()) {
    "KCI" -> Color(0xFF0B78BD)
    "MRTJ" -> Color(0xFF00A99D)
    "LRTJ" -> Color(0xFFBF5AF2)
    "LRTJB", "LRT" -> Color(0xFF8E8E93)
    "KAI" -> Color(0xFFFF9F0A)
    "TJ" -> Color(0xFFD71920)
    else -> Color(0xFF8E8E93)
}
