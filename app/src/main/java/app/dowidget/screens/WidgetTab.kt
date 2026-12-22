package app.dowidget.screens

import app.dowidget.shell.OpenTarget
import app.dowidget.shell.ShellNav
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.CardScan
import app.dowidget.data.DoData
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoButton
import app.dowidget.design.DoChip
import app.dowidget.design.DoMotion
import app.dowidget.design.DoTheme
import app.dowidget.design.LargeTitle
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.RollingNumber
import app.dowidget.design.ThemeSwitch
import app.dowidget.design.bounceClick
import app.dowidget.design.rememberHaptics
import app.dowidget.design.rememberPressScale
import app.dowidget.widgets.WidgetCatalog
import app.dowidget.widgets.WidgetCategory
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.WidgetSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Fare used for "trips left" when the route fare is unknown (Kranji–Sudirman). */
internal const val DefaultFare = 3000

/** Tab 1: KMT banner, search, categories, and one expandable card per widget with a live preview. */
@Composable
fun WidgetTab(padding: PaddingValues) {
    val context = LocalContext.current
    val data = remember(context) { DoData.get(context) }
    // Read the snapshot only where it is drawn (open previews), so a data refresh does not recompose every card.
    val snapshot = rememberSnapshot()
    val lastCard by remember(data) { data.stores.lastCard }.collectAsStateWithLifecycle(initialValue = null)
    val toast = rememberToastState()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val motion = DoTheme.motion
    val listState = rememberLazyListState()

    var query by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>("krl") }
    var kmtOpen by rememberSaveable { mutableStateOf(false) }
    val sizes = remember { mutableStateMapOf<String, WidgetSize>() }
    val shown = remember { mutableStateMapOf<String, Boolean>() }

    val categories = remember { WidgetCategory.entries.filter { c -> WidgetCatalog.all.any { it.category == c } } }
    val list = remember(query, categoryName) {
        val q = query.trim()
        WidgetCatalog.all.filter { spec ->
            (categoryName == null || spec.category.name == categoryName) &&
                (q.isEmpty() || spec.title.contains(q, ignoreCase = true) || spec.blurb.contains(q, ignoreCase = true))
        }
    }
    val fare by remember(snapshot) {
        derivedStateOf { snapshot.value.fare?.totalRupiah?.takeIf { it > 0 } ?: DefaultFare }
    }

    // Cards glide to a new place only while the filter changes; a card growing above them simply pushes them,
    // instead of every card below chasing it with its own spring on every frame.
    var reorder by remember { mutableStateOf(false) }
    LaunchedEffect(query, categoryName) {
        reorder = true
        delay(700L)
        reorder = false
    }
    val placement = if (reorder && !motion.reduce) motion.gentle<IntOffset>() else null

    // A widget tap on Home ("widget:makan", or just the widget's id) lands here: clear the filter, open that
    // card and bring it into view. The KMT sheet is opened by MainActivity's overlay, so only cards are handled.
    LaunchedEffect(Unit) {
        ShellNav.widgetTabRequests.collect { target ->
            when (target) {
                is OpenTarget.WidgetCard -> {
                    query = ""
                    categoryName = null
                    openId = target.widgetId
                    ShellNav.consumeWidgetTabRequest(target)
                    val index = WidgetCatalog.all.indexOfFirst { it.id == target.widgetId }
                    // title, KMT banner, search and chips come before the cards.
                    if (index >= 0) {
                        delay(80L) // let the unfiltered list compose first
                        listState.animateScrollToItem(HeaderItems + index)
                    }
                }
                OpenTarget.KmtScan -> {
                    ShellNav.consumeWidgetTabRequest(target)
                    kmtOpen = true
                }
                else -> Unit
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item(key = "title", contentType = "title") {
                LargeTitle("Widget", Modifier.padding(horizontal = ScreenMargin)) { ThemeSwitch() }
            }
            item(key = "kmt", contentType = "kmt") {
                KmtBanner(
                    card = lastCard,
                    fare = fare,
                    onClick = { kmtOpen = true },
                    modifier = Modifier.padding(horizontal = ScreenMargin),
                )
            }
            item(key = "search", contentType = "search") {
                SearchField(query, { query = it }, "Cari widget", Modifier.padding(horizontal = ScreenMargin))
            }
            item(key = "cats", contentType = "cats") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = ScreenMargin),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DoChip("Semua", categoryName == null, { categoryName = null })
                    categories.forEach { c ->
                        DoChip(c.label, categoryName == c.name, { categoryName = if (categoryName == c.name) null else c.name })
                    }
                }
            }
            items(count = list.size, key = { list[it].id }, contentType = { "widget" }) { index ->
                val spec = list[index]
                WidgetCard(
                    spec = spec,
                    expanded = openId == spec.id,
                    size = sizes[spec.id] ?: defaultSize(spec),
                    snapshot = snapshot,
                    onToggle = { openId = if (openId == spec.id) null else spec.id },
                    onSize = { sizes[spec.id] = it },
                    onOpened = { scope.launch { reveal(listState, spec.id, motion) } },
                    onPin = {
                        scope.launch {
                            val ok = requestPin(context, spec)
                            if (ok) {
                                haptics.confirm()
                                toast.show("Pilih tempatnya di Home")
                            } else {
                                haptics.reject()
                                toast.show("Pasang manual: tahan Home, Widget, DoWidget", ok = false)
                            }
                        }
                    },
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = motion.fade(),
                            placementSpec = placement,
                            fadeOutSpec = motion.fade(),
                        )
                        .padding(horizontal = ScreenMargin)
                        .staggerOnce(index, shown[spec.id] == true) { shown[spec.id] = true },
                )
            }
            if (list.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    EmptyNote(
                        R.drawable.ph_magnifying_glass,
                        "Nggak ketemu",
                        Modifier.animateItem(fadeInSpec = motion.fade(), placementSpec = null, fadeOutSpec = motion.fade()),
                    )
                }
            }
        }
        ToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp),
        )
    }

    if (kmtOpen) {
        val route = snapshot.value.route
        KmtSheet(
            onDismiss = { kmtOpen = false },
            fareRupiah = fare,
            routeLabel = route.from.name + "–" + route.to.name,
        )
    }
}

/** List items above the first widget card: title, KMT banner, search, category chips. */
private const val HeaderItems = 4

/** Scrolls just enough that a freshly opened card ends above the nav, without pushing its top off screen. */
private suspend fun reveal(state: LazyListState, key: Any, motion: DoMotion) {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return
    val visibleEnd = info.viewportEndOffset - info.afterContentPadding
    val over = item.offset + item.size - visibleEnd
    if (over <= 0) return
    val room = item.offset - info.mainAxisItemSpacing
    val by = minOf(over, room)
    if (by > 0) state.animateScrollBy(by.toFloat(), motion.gentle())
}

private fun defaultSize(spec: WidgetSpec): WidgetSize =
    if (WidgetSize.S2x2 in spec.sizes) WidgetSize.S2x2 else spec.sizes.firstOrNull() ?: WidgetSize.S2x2

private suspend fun requestPin(context: android.content.Context, spec: WidgetSpec): Boolean = try {
    @Suppress("UNCHECKED_CAST")
    val receiver = spec.receiver as Class<GlanceAppWidgetReceiver>
    GlanceAppWidgetManager(context).requestPinGlanceAppWidget(receiver)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

/** Solid KMT-red banner: last scanned balance as the hero, trips left on the right. */
@Composable
private fun KmtBanner(card: CardScan?, fare: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val white = Color.White
    Row(
        modifier
            .bounceClick(onClick = onClick)
            .fillMaxWidth()
            .height(96.dp)
            .clip(CardShape)
            .background(Palette.KmtRed)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(BoxShape).background(white.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { PhIcon(R.drawable.ph_contactless_payment, null, tint = white, size = 26.dp) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Saldo KMT",
                style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = white.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(4.dp))
            if (card != null) {
                RollingNumber(Fmt.rp(card.balanceRupiah), style = DoTheme.type.heroSmall, color = white)
            } else {
                Text("Tempel KMT buat cek saldo", style = DoTheme.type.headline, color = white, maxLines = 1)
            }
        }
        if (card != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${card.balanceRupiah.coerceAtLeast(0) / fare.coerceAtLeast(1)}× lagi",
                    style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                    color = white,
                )
                Spacer(Modifier.height(4.dp))
                Text(Fmt.ago(card.atMillis), style = DoTheme.type.caption, color = white.copy(alpha = 0.75f))
            }
        } else {
            PhIcon(R.drawable.ph_caret_right, null, tint = white.copy(alpha = 0.75f), size = 18.dp)
        }
    }
}

/**
 * One widget: header row (tile, name, blurb, chevron) and an expandable body with a swipeable size pager.
 * Smoothness: the body's height animates in the layout phase only (no recomposition per frame), and the live
 * preview is composed only once the expand has settled; until then a cheap silhouette holds its exact place.
 */
@Composable
private fun WidgetCard(
    spec: WidgetSpec,
    expanded: Boolean,
    size: WidgetSize,
    snapshot: State<WidgetSnapshot>,
    onToggle: () -> Unit,
    onSize: (WidgetSize) -> Unit,
    onOpened: () -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val haptics = rememberHaptics()
    val chevron by animateFloatAsState(if (expanded) 90f else 0f, animationSpec = motion.spring(), label = "chev")
    val source = remember { MutableInteractionSource() }
    val press by rememberPressScale(source, pressedScale = 0.98f)
    val progress = remember { Animatable(if (expanded) 1f else 0f) }
    var present by remember { mutableStateOf(expanded) }
    var live by remember { mutableStateOf(false) }
    val opened by rememberUpdatedState(onOpened)

    LaunchedEffect(expanded) {
        if (expanded) {
            present = true
            val animated = progress.value < 0.97f
            if (animated) {
                launch { progress.animateTo(1f, motion.gentle()) }
                snapshotFlow { progress.value }.first { it >= 0.97f }
            }
            // Let the settled frame (or the tab's first frame) draw before the heavy preview composes.
            withFrameNanos { }
            live = true
            if (animated) opened()
        } else {
            progress.animateTo(0f, motion.gentle())
            present = false
            live = false
        }
    }

    val accent = Color(spec.accent)
    Column(
        modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clickable(interactionSource = source, indication = null, role = Role.Button) {
                    haptics.tick()
                    onToggle()
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(spec.iconRes, accent, size = 40.dp, iconSize = 22.dp, radius = 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(spec.title, style = DoTheme.type.headline, color = colors.ink, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(spec.blurb, style = DoTheme.type.footnote, color = colors.ink2, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            PhIcon(
                R.drawable.ph_caret_right,
                if (expanded) "Tutup" else "Buka",
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
                tint = colors.ink3,
                size = 18.dp,
            )
        }
        if (present) {
            CardBody(
                spec = spec,
                size = size,
                snapshot = snapshot,
                live = live,
                onSize = onSize,
                onPin = onPin,
                modifier = Modifier.expandReveal { progress.value },
            )
        }
    }
}

/** Height follows [progress] (0..1) in the layout phase; content fades and drops in, clipped to the animated height. */
private fun Modifier.expandReveal(progress: () -> Float): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val h = (placeable.height * progress().coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, h) { placeable.placeRelative(0, 0) }
    }
    .graphicsLayer {
        val v = progress().coerceIn(0f, 1f)
        alpha = v
        translationY = (1f - v) * -12.dp.toPx()
    }

/** Size pager (swipe it, or tap a chip), the size note, and Pasang. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardBody(
    spec: WidgetSpec,
    size: WidgetSize,
    snapshot: State<WidgetSnapshot>,
    live: Boolean,
    onSize: (WidgetSize) -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val sizes = spec.sizes
    val start = remember { sizes.indexOf(size).coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = start) { sizes.size }
    // A chip jump skips the pages in between: only its start and target page stay live while it runs.
    var jumpFrom by remember { mutableIntStateOf(-1) }
    var jumpTo by remember { mutableIntStateOf(-1) }
    val report by rememberUpdatedState(onSize)

    LaunchedEffect(pager) {
        var first = true
        snapshotFlow { pager.settledPage }.collect { p ->
            if (!first && jumpTo < 0) haptics.tick()
            first = false
            sizes.getOrNull(p)?.let { report(it) }
        }
    }

    val current = sizes.getOrElse(pager.currentPage) { size }
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        PreviewPager(
            spec = spec,
            pagerState = pager,
            snapshot = snapshot,
            pageLive = { page -> live && (jumpTo < 0 || page == jumpTo || page == jumpFrom) },
        )
        if (sizes.size > 1) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sizes.forEachIndexed { i, s ->
                    DoChip(s.label, s == current, {
                        if (i != pager.currentPage) {
                            scope.launch {
                                jumpFrom = pager.currentPage
                                jumpTo = i
                                try {
                                    if (motion.reduce) pager.scrollToPage(i)
                                    else pager.animateScrollToPage(i, animationSpec = motion.gentle())
                                } finally {
                                    jumpTo = -1
                                    jumpFrom = -1
                                }
                            }
                        }
                    })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = sizeNote(spec, current),
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    if (motion.reduce) fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                    else (slideInVertically(motion.gentle()) { h -> h / 2 } + fadeIn(motion.fade())) togetherWith
                        (slideOutVertically(motion.gentle()) { h -> -h / 2 } + fadeOut(motion.fade()))
                },
                contentAlignment = Alignment.CenterStart,
                label = "sizeNote",
            ) { note ->
                Text(note, style = DoTheme.type.footnote, color = colors.ink2, maxLines = 2)
            }
            Spacer(Modifier.width(12.dp))
            DoButton("Pasang", onPin, icon = R.drawable.ph_plus)
        }
    }
}

private fun sizeNote(spec: WidgetSpec, size: WidgetSize): String = when (spec.id) {
    "krl" -> when (size) {
        WidgetSize.S1x1, WidgetSize.S2x1 -> "Cuma tujuan"
        WidgetSize.S2x2, WidgetSize.S4x1 -> "Tujuan + menit"
        WidgetSize.S4x2 -> "+ 3 jadwal, gerbong, saldo"
        WidgetSize.S4x4 -> "Semua: rute, tarif, saldo, padat"
    }
    "tumpuk" -> "Geser buat ganti widget"
    "kartu" -> "Nama & foto dari Profil"
    else -> "Bisa ditumpuk bareng KRL"
}
