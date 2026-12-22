package app.dowidget.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.Profile
import app.dowidget.design.DoTheme
import app.dowidget.screens.ProfileTab
import app.dowidget.screens.SettingsTab
import app.dowidget.screens.StationPickerSheet
import app.dowidget.screens.WidgetTab
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

// Shell geometry, all on the 8 dp grid (the 4 dp nav padding makes 64 = 4 + 56 + 4).
internal val NavItemWidth = 96.dp
internal val NavItemHeight = 56.dp
internal val NavPadding = 4.dp
internal val NavWidth = NavItemWidth * 3 + NavPadding * 2   // 296
internal val NavHeight = NavItemHeight + NavPadding * 2     // 64
internal val NavBottomGap = 8.dp                            // above the system navigation bar
internal val ChipHeight = 44.dp
internal val ChipGap = 12.dp                                // between chip and nav

internal const val TabCount = 3

/**
 * App root: three swipeable tabs (Widget, Profil, Setelan) under a floating liquid-glass nav and route chip.
 * Each tab gets [PaddingValues] with top = status bar and bottom = everything the floating bars cover, and
 * adds its own 16 dp side margins and extra breathing room.
 *
 * Performance rules kept here: DoRoot itself does not read DoTheme.colors (a theme fade would recompose the
 * whole shell every frame); a tiny probe copies the few colours it needs into state that is read in the draw
 * phase. Pager offsets, entrance progress and the keyboard slide are read only in graphicsLayer lambdas.
 * The selected tab survives rotation and process death (rememberPagerState is saveable).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DoRoot() {
    val motion = DoTheme.motion
    val reduce = motion.reduce
    val context = LocalContext.current
    val density = LocalDensity.current

    val stores = remember(context) { DoData.get(context).stores }
    val profile by remember(stores) { stores.profile }.collectAsStateWithLifecycle(initialValue = Profile())

    val pager = rememberPagerState(pageCount = { TabCount })
    val lens = rememberNavLensState(pager)
    val backdrop = rememberLayerBackdrop()
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    // Theme colours as draw-phase state (see ThemeProbe).
    val themeBg = remember { mutableStateOf(Color.Transparent) }
    val themeDark = remember { mutableStateOf<Boolean?>(null) }
    ThemeProbe(themeBg, themeDark)

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barsBottom: Dp = navBottom + NavBottomGap
    val tabPadding = remember(statusTop, barsBottom) {
        PaddingValues(top = statusTop, bottom = barsBottom + NavHeight + ChipGap + ChipHeight)
    }

    // Floating bars step aside while the keyboard is up (Profil inputs). Recomposes only when it flips.
    val ime = WindowInsets.ime
    val imeUp by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val hidden = animateFloatAsState(if (imeUp) 1f else 0f, motion.gentle(), label = "barsHidden")

    // ---- Entrance: content rises, then the nav springs up (glass blur ramps in), icons stagger, chip last.
    var entered by rememberSaveable { mutableStateOf(false) }
    val start = if (entered) 1f else 0f
    val contentIn = remember { Animatable(start) }
    val navIn = remember { Animatable(start) }
    val chipIn = remember { Animatable(start) }
    val iconsIn = remember { List(TabCount) { Animatable(start) } }
    LaunchedEffect(Unit) {
        if (entered) return@LaunchedEffect
        val fade: AnimationSpec<Float> = tween(150)
        val jobs = listOf(
            launch { contentIn.animateTo(1f, if (reduce) fade else spring(dampingRatio = 0.86f, stiffness = 240f)) },
            launch {
                if (!reduce) delay(70)
                navIn.animateTo(1f, if (reduce) fade else spring(dampingRatio = 0.7f, stiffness = 300f))
            },
            launch {
                if (!reduce) delay(280)
                chipIn.animateTo(1f, if (reduce) fade else spring(dampingRatio = 0.72f, stiffness = 320f))
            },
        ) + iconsIn.mapIndexed { i, icon ->
            launch {
                if (!reduce) delay(170L + i * 45L)
                icon.animateTo(1f, if (reduce) fade else spring(dampingRatio = 0.58f, stiffness = 420f))
            }
        }
        jobs.joinAll()
        entered = true
    }

    // ---- Outside entry points (widget tap, NFC, notification): see ShellNav.
    LaunchedEffect(lens) {
        ShellNav.requests.collect { target ->
            if (target != null) {
                val tab = ShellNav.tabOf(target)
                pickerOpen = false
                if (!entered || navIn.value < 0.5f) lens.snapTo(tab) else lens.animateTo(tab)
                ShellNav.consume(target)
            }
        }
    }

    // ---- Back: Profil / Setelan -> Widget.
    val onHome by remember(pager) { derivedStateOf { pager.currentPage == 0 } }
    BackHandler(enabled = !onHome && !pickerOpen) { lens.animateTo(0) }

    // ---- Theme cross-fade host (ShellCrossfade): snapshot of the whole shell, faded out over the new theme.
    val rootLayer = rememberGraphicsLayer()
    val snapshot = remember { mutableStateOf<ImageBitmap?>(null) }
    val snapshotAlpha = remember { Animatable(0f) }
    val reduceNow by rememberUpdatedState(reduce)
    DisposableEffect(rootLayer) {
        val host = object : ShellCrossfade.Host {
            private var darkAtCapture: Boolean? = null

            override suspend fun capture(): Boolean {
                val bitmap = withTimeoutOrNull(400L) { rootLayer.toImageBitmap() } ?: return false
                darkAtCapture = themeDark.value
                snapshotAlpha.snapTo(1f)
                snapshot.value = bitmap
                withFrameNanos { }   // the snapshot is on screen before the theme flips under it
                return true
            }

            override suspend fun reveal() {
                val before = darkAtCapture
                withTimeoutOrNull(900L) { snapshotFlow { themeDark.value }.first { it != before } }
                withFrameNanos { }   // let the new theme compose and draw under the snapshot
                withFrameNanos { }
                snapshotAlpha.animateTo(
                    0f,
                    tween(durationMillis = if (reduceNow) 150 else 320, easing = FastOutSlowInEasing),
                )
                snapshot.value = null
            }

            override fun clear() {
                snapshot.value = null
            }
        }
        ShellCrossfade.host = host
        onDispose {
            if (ShellCrossfade.host === host) ShellCrossfade.host = null
            snapshot.value = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    rootLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(rootLayer)
                }
                .drawBehind { drawRect(themeBg.value) },
        ) {
            // Everything the glass refracts lives inside this layer.
            Box(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .drawBehind { drawRect(themeBg.value) },
            ) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = contentIn.value
                            alpha = p.coerceIn(0f, 1f)
                            if (!reduce) translationY = (1f - p) * 24.dp.toPx()
                        },
                    beyondViewportPageCount = TabCount - 1,
                    key = { it },
                ) { page ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (!reduce) {
                                    // Pages dim and settle back a touch as they slide away, so the incoming
                                    // tab reads first.
                                    val distance = abs((pager.currentPage - page) + pager.currentPageOffsetFraction)
                                        .coerceIn(0f, 1f)
                                    alpha = 1f - 0.35f * distance
                                    val s = 1f - 0.035f * distance
                                    scaleX = s
                                    scaleY = s
                                }
                            },
                    ) {
                        when (page) {
                            0 -> WidgetTab(tabPadding)
                            1 -> ProfileTab(tabPadding)
                            else -> SettingsTab(tabPadding)
                        }
                    }
                }
            }

            // Solid status-bar strip so scrolled content never runs under the clock.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(statusTop)
                    .drawBehind { drawRect(themeBg.value) },
            )

            RouteChip(
                backdrop = backdrop,
                onClick = { pickerOpen = true },
                enter = { chipIn.value },
                hidden = { hidden.value },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = barsBottom + NavHeight + ChipGap),
            )

            GlassNav(
                lens = lens,
                backdrop = backdrop,
                avatarUri = profile.avatarUri,
                enter = { navIn.value },
                iconIn = { i -> iconsIn[i].value },
                hidden = { hidden.value },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = barsBottom),
            )
        }

        val shot = snapshot.value
        if (shot != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(shot, alpha = snapshotAlpha.value.coerceIn(0f, 1f))
            }
        }
    }

    if (pickerOpen) {
        StationPickerSheet(onDismiss = { pickerOpen = false })
    }
}

/**
 * Reads the theme in its own tiny restart scope and copies what the shell draws into state. During a theme
 * colour fade only this probe recomposes; the shell's backgrounds just redraw.
 */
@Composable
private fun ThemeProbe(bg: MutableState<Color>, dark: MutableState<Boolean?>) {
    val colors = DoTheme.colors
    val newBg = colors.bg
    val newDark = colors.isDark
    SideEffect {
        bg.value = newBg
        dark.value = newDark
    }
}
