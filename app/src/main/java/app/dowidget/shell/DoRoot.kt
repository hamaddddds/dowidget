package app.dowidget.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch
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
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DoRoot() {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val stores = remember(context) { DoData.get(context).stores }
    val profile by remember(stores) { stores.profile }.collectAsStateWithLifecycle(initialValue = Profile())

    val pager = rememberPagerState(pageCount = { TabCount })
    val backdrop = rememberLayerBackdrop()
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barsBottom: Dp = navBottom + NavBottomGap
    val tabPadding = PaddingValues(
        top = statusTop,
        bottom = barsBottom + NavHeight + ChipGap + ChipHeight,
    )

    // Floating bars step aside while the keyboard is up (Profil inputs).
    val imeUp = WindowInsets.ime.getBottom(density) > 0
    val hidden by animateFloatAsState(if (imeUp) 1f else 0f, motion.gentle(), label = "barsHidden")

    // First-frame entry: content rises in, then the chip, then the nav (40 ms stagger rhythm, x2).
    val contentIn = remember { Animatable(0f) }
    val chipIn = remember { Animatable(0f) }
    val navIn = remember { Animatable(0f) }
    val reduce = motion.reduce
    LaunchedEffect(Unit) {
        val rise: AnimationSpec<Float> = if (reduce) tween(150) else spring(dampingRatio = 0.86f, stiffness = 260f)
        val pop: AnimationSpec<Float> = if (reduce) tween(150) else spring(dampingRatio = 0.72f, stiffness = 320f)
        launch { contentIn.animateTo(1f, rise) }
        launch {
            if (!reduce) delay(80)
            chipIn.animateTo(1f, pop)
        }
        launch {
            if (!reduce) delay(160)
            navIn.animateTo(1f, pop)
        }
    }
    val move = if (reduce) 0f else 1f

    fun goTo(page: Int) {
        scope.launch {
            if (reduce) pager.scrollToPage(page)
            else pager.animateScrollToPage(page, animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f))
        }
    }

    BackHandler(enabled = pager.currentPage != 0 && !pickerOpen) { goTo(0) }

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        // Everything the glass refracts lives inside this layer.
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(colors.bg),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = contentIn.value
                        alpha = p.coerceIn(0f, 1f)
                        translationY = (1f - p) * 32.dp.toPx() * move
                    },
                beyondViewportPageCount = TabCount - 1,
                key = { it },
            ) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!reduce) {
                                // Pages dim a touch as they slide away, so the incoming tab reads first.
                                val distance = abs((pager.currentPage - page) + pager.currentPageOffsetFraction)
                                alpha = 1f - 0.35f * distance.coerceIn(0f, 1f)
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
                .background(colors.bg),
        )

        RouteChip(
            backdrop = backdrop,
            onClick = { pickerOpen = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = barsBottom + NavHeight + ChipGap)
                .graphicsLayer {
                    val p = chipIn.value
                    alpha = p.coerceIn(0f, 1f) * (1f - hidden)
                    translationY = ((1f - p) * 24.dp.toPx() * move) + hidden * 160.dp.toPx()
                },
        )

        GlassNav(
            pager = pager,
            backdrop = backdrop,
            avatarUri = profile.avatarUri,
            onSelect = ::goTo,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = barsBottom)
                .graphicsLayer {
                    val p = navIn.value
                    alpha = p.coerceIn(0f, 1f) * (1f - hidden)
                    translationY = ((1f - p) * 40.dp.toPx() * move) + hidden * 160.dp.toPx()
                },
        )
    }

    if (pickerOpen) {
        StationPickerSheet(onDismiss = { pickerOpen = false })
    }
}
