package app.dowidget.design

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.database.ContentObserver
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowInsetsController
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * v4 colors. [box] sits on [card], [box2] on [box] (or as the "off" toggle track).
 * ink = primary text, ink2 = secondary (labels), ink3 = tertiary (chevrons, placeholders).
 */
@Immutable
data class DoColors(
    val bg: Color,
    val card: Color,
    val box: Color,
    val box2: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val accent: Color,
    val isDark: Boolean,
) {
    companion object {
        fun dark(accent: Color = Palette.Blue) = DoColors(
            bg = Palette.DarkBg, card = Palette.DarkCard, box = Palette.DarkBox, box2 = Palette.DarkBox2,
            ink = Palette.DarkInk, ink2 = Palette.DarkInk2, ink3 = Palette.DarkInk3, accent = accent, isDark = true,
        )

        fun light(accent: Color = Palette.Blue) = DoColors(
            bg = Palette.LightBg, card = Palette.LightCard, box = Palette.LightBox, box2 = Palette.LightBox2,
            ink = Palette.LightInk, ink2 = Palette.LightInk2, ink3 = Palette.LightInk3, accent = accent, isDark = false,
        )
    }
}

val LocalDoColors = compositionLocalOf { DoColors.dark() }
val LocalDoType = staticCompositionLocalOf { DoType.Default }
val LocalDoMotion = staticCompositionLocalOf { DoMotion(reduce = false) }

/**
 * Optimistic theme flips and where the next theme reveal starts.
 *
 * A flip shows on the very next frame: [request] sets an in-memory override that [DoTheme] uses at once,
 * while the caller saves the choice to Settings in the background. The override clears itself as soon as the
 * stored theme catches up (or after a few seconds if the save never lands).
 */
object ThemeReveal {
    /** In-memory theme override; null = follow the `dark` passed to [DoTheme]. */
    var pendingDark: Boolean? by mutableStateOf(null)
        private set

    /** Window coordinates the next reveal circle grows from; Unspecified = middle of the screen. */
    var originInWindow: Offset = Offset.Unspecified

    /** Shows [dark] right away (with the circular reveal from [origin], window coordinates, if given). */
    fun request(dark: Boolean, origin: Offset = Offset.Unspecified) {
        if (origin.isSpecified) originInWindow = origin
        pendingDark = dark
    }

    internal fun clear() {
        pendingDark = null
    }
}

/** How a theme change crosses over: a circle growing from the origin (light/dark) or a short fade (accent). */
private enum class RevealMode { Circle, Fade }

/** Plain holder for layout facts the reveal needs; never read during composition. */
private class RevealGeometry {
    var positionInWindow: Offset = Offset.Zero
    var size: IntSize = IntSize.Zero
}

private const val RevealMillis = 460
private const val AccentFadeMillis = 220
private const val PendingTimeoutMillis = 3_000L
private const val BarsDelayMillis = 90L
private val RevealEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * The app theme.
 *
 * Switching light/dark never animates colors frame by frame (that recomposed the whole app ~30 times and was the
 * lag ham saw). Instead the current screen is captured into a bitmap, the new colors apply in ONE recomposition,
 * and the old picture is drawn on top with a growing circular hole from the switch button (iOS-style reveal).
 * The circle and the fade only touch the draw phase. Accent changes cross-fade the same way.
 * With reduced motion the change is a 150 ms fade. Window background and system bar icons follow in the same frame.
 *
 * Motion is reduced when [reduceMotion] (user "Kurangi gerak") is on OR the system animator scale is 0.
 * A matching MaterialTheme sits inside, so any material3 component picks up our colors and Inter.
 */
@Composable
fun DoTheme(
    dark: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean = false,
    accent: Color = Palette.Blue,
    content: @Composable () -> Unit,
) {
    val reduce = reduceMotion || rememberSystemReduceMotion()
    val motion = remember(reduce) { DoMotion(reduce) }
    val currentReduce by rememberUpdatedState(reduce)

    // Optimistic override from ThemeSwitch / Setelan; cleared once the stored value agrees.
    val pending = ThemeReveal.pendingDark
    val targetDark = pending ?: dark
    LaunchedEffect(pending, dark) {
        if (pending == null) return@LaunchedEffect
        if (pending == dark) {
            ThemeReveal.clear()
        } else {
            delay(PendingTimeoutMillis)
            if (ThemeReveal.pendingDark == pending) ThemeReveal.clear()
        }
    }

    // What is on screen. Changes only after the old frame has been captured.
    var shownDark by remember { mutableStateOf(targetDark) }
    var shownAccent by remember { mutableStateOf(accent) }
    // System bar icons switch once the reveal has uncovered the top of the screen, not before.
    var barsDark by remember { mutableStateOf(targetDark) }

    val layer = rememberGraphicsLayer()
    val geometry = remember { RevealGeometry() }
    val holePath = remember { Path() }
    val progress = remember { Animatable(1f) }
    var overlay by remember { mutableStateOf<ImageBitmap?>(null) }
    var mode by remember { mutableStateOf(RevealMode.Circle) }
    var originLocal by remember { mutableStateOf(Offset.Zero) }
    var maxRadius by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(targetDark, accent) {
        if (targetDark == shownDark && accent == shownAccent) return@LaunchedEffect
        val darkChanged = targetDark != shownDark
        val size = geometry.size
        val picture: ImageBitmap? = if (size.width > 0 && size.height > 0) {
            try {
                layer.toImageBitmap()
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
        if (picture == null) {
            shownDark = targetDark
            shownAccent = accent
            barsDark = targetDark
            return@LaunchedEffect
        }
        val reduced = currentReduce
        val revealMode = if (darkChanged && !reduced) RevealMode.Circle else RevealMode.Fade
        if (revealMode == RevealMode.Circle) {
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val requested = ThemeReveal.originInWindow
            ThemeReveal.originInWindow = Offset.Unspecified
            val o = if (requested.isSpecified) {
                Offset(
                    (requested.x - geometry.positionInWindow.x).coerceIn(0f, w),
                    (requested.y - geometry.positionInWindow.y).coerceIn(0f, h),
                )
            } else {
                Offset(w / 2f, h / 2f)
            }
            originLocal = o
            val dx = maxOf(o.x, w - o.x)
            val dy = maxOf(o.y, h - o.y)
            maxRadius = sqrt(dx * dx + dy * dy) + 2f
        }
        // One snapshot: the picture goes on top and the new colors apply in the same frame.
        progress.snapTo(0f)
        mode = revealMode
        overlay = picture
        shownDark = targetDark
        shownAccent = accent
        if (revealMode == RevealMode.Circle) {
            launch {
                delay(BarsDelayMillis)
                barsDark = targetDark
            }
        } else {
            barsDark = targetDark
        }
        try {
            val spec: AnimationSpec<Float> = when {
                revealMode == RevealMode.Circle -> tween<Float>(durationMillis = RevealMillis, easing = RevealEasing)
                reduced -> tween<Float>(durationMillis = DoMotion.FadeMillis, easing = LinearEasing)
                else -> tween<Float>(durationMillis = AccentFadeMillis, easing = LinearEasing)
            }
            progress.animateTo(1f, spec)
        } finally {
            overlay = null
            barsDark = targetDark
        }
    }

    val colors = remember(shownDark, shownAccent) {
        if (shownDark) DoColors.dark(shownAccent) else DoColors.light(shownAccent)
    }
    val type = DoType.Default
    val colorScheme = remember(colors) { colors.toMaterial() }
    val selection = remember(colors.accent) {
        TextSelectionColors(handleColor = colors.accent, backgroundColor = colors.accent.copy(alpha = 0.35f))
    }

    // Window background + status/navigation bar icons, applied in the same frame as the new colors.
    val view = LocalView.current
    val bgArgb = colors.bg.toArgb()
    DisposableEffect(view, barsDark, bgArgb) {
        if (!view.isInEditMode) applyWindowTheme(view, barsDark, bgArgb)
        onDispose { }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                geometry.positionInWindow = coords.positionInWindow()
                geometry.size = coords.size
            }
            .drawWithContent {
                // Always keep the latest frame in a layer so a theme change can capture it instantly.
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                val picture = overlay ?: return@drawWithContent
                val p = progress.value
                if (mode == RevealMode.Circle) {
                    holePath.rewind()
                    holePath.addOval(Rect(originLocal, maxRadius * p))
                    clipPath(holePath, clipOp = ClipOp.Difference) { drawImage(picture) }
                } else {
                    drawImage(picture, alpha = (1f - p).coerceIn(0f, 1f))
                }
            },
        propagateMinConstraints = true,
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = MaterialTypography) {
            CompositionLocalProvider(
                LocalDoColors provides colors,
                LocalDoType provides type,
                LocalDoMotion provides motion,
                LocalContentColor provides colors.ink,
                LocalTextStyle provides type.body,
                LocalTextSelectionColors provides selection,
                content = content,
            )
        }
    }
}

/** Sets the window background and light/dark system bar icons without recreating anything. */
private fun applyWindowTheme(view: View, dark: Boolean, bgArgb: Int) {
    val window = view.context.findActivityOrNull()?.window ?: return
    try {
        window.setBackgroundDrawable(ColorDrawable(bgArgb))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController
            if (controller != null) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (dark) 0 else mask, mask)
            }
        } else {
            val decor = window.decorView
            val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            @Suppress("DEPRECATION")
            val current = decor.systemUiVisibility
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = if (dark) current and lightFlags.inv() else current or lightFlags
        }
    } catch (e: Exception) {
        // Never let cosmetics crash the app.
    }
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

object DoTheme {
    val colors: DoColors
        @Composable @ReadOnlyComposable get() = LocalDoColors.current
    val type: DoType
        @Composable @ReadOnlyComposable get() = LocalDoType.current
    val motion: DoMotion
        @Composable @ReadOnlyComposable get() = LocalDoMotion.current
}

private fun DoColors.toMaterial(): ColorScheme {
    val onAccent = Color.White
    return if (isDark) {
        darkColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = box, onPrimaryContainer = ink,
            secondary = accent, onSecondary = onAccent, secondaryContainer = box, onSecondaryContainer = ink,
            tertiary = Palette.Orange, onTertiary = Color.Black,
            background = bg, onBackground = ink,
            surface = card, onSurface = ink, surfaceVariant = box, onSurfaceVariant = ink2,
            surfaceTint = Color.Transparent, inverseSurface = Palette.LightCard, inverseOnSurface = Palette.LightInk,
            outline = box2, outlineVariant = box,
            surfaceBright = box, surfaceDim = bg,
            surfaceContainerLowest = bg, surfaceContainerLow = card, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = box,
            error = Palette.Red, onError = Color.White, scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = box, onPrimaryContainer = ink,
            secondary = accent, onSecondary = onAccent, secondaryContainer = box, onSecondaryContainer = ink,
            tertiary = Palette.Orange, onTertiary = Color.Black,
            background = bg, onBackground = ink,
            surface = card, onSurface = ink, surfaceVariant = box, onSurfaceVariant = ink2,
            surfaceTint = Color.Transparent, inverseSurface = Palette.DarkCard, inverseOnSurface = Palette.DarkInk,
            outline = box2, outlineVariant = box,
            surfaceBright = card, surfaceDim = box,
            surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = box,
            error = Palette.Red, onError = Color.White, scrim = Color.Black,
        )
    }
}

/** Built once: the type scale never changes at runtime. */
private val MaterialTypography: Typography by lazy { DoType.Default.toMaterial() }

private fun DoType.toMaterial(): Typography = Typography(
    displayLarge = hero,
    displayMedium = largeTitle,
    displaySmall = title1,
    headlineLarge = title1,
    headlineMedium = title2,
    headlineSmall = title2,
    titleLarge = title2,
    titleMedium = headline,
    titleSmall = subhead,
    bodyLarge = body,
    bodyMedium = subhead,
    bodySmall = footnote,
    labelLarge = subhead,
    labelMedium = footnote,
    labelSmall = caption,
)

/** True while the system animator duration scale is 0 ("Remove animations" / developer option). Live-updating. */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduce by remember(resolver) { mutableStateOf(readAnimatorScale(resolver) == 0f) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduce = readAnimatorScale(resolver) == 0f
            }
        }
        try {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
            )
        } catch (_: Exception) {
            // Some preview / test contexts have no settings provider.
        }
        onDispose {
            try { resolver.unregisterContentObserver(observer) } catch (_: Exception) { }
        }
    }
    return reduce
}

private fun readAnimatorScale(resolver: ContentResolver): Float =
    try {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    } catch (_: Exception) {
        1f
    }
