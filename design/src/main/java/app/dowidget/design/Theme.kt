package app.dowidget.design

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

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
 * The app theme. Colors cross-fade when [dark] flips (unless motion is reduced).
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
    val target = if (dark) DoColors.dark(accent) else DoColors.light(accent)

    val spec: AnimationSpec<Color> = if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 300f)
    val bg by animateColorAsState(target.bg, spec, label = "bg")
    val card by animateColorAsState(target.card, spec, label = "card")
    val box by animateColorAsState(target.box, spec, label = "box")
    val box2 by animateColorAsState(target.box2, spec, label = "box2")
    val ink by animateColorAsState(target.ink, spec, label = "ink")
    val ink2 by animateColorAsState(target.ink2, spec, label = "ink2")
    val ink3 by animateColorAsState(target.ink3, spec, label = "ink3")
    val accentAnimated by animateColorAsState(target.accent, spec, label = "accent")
    val colors = DoColors(bg, card, box, box2, ink, ink2, ink3, accentAnimated, dark)
    val type = DoType.Default

    MaterialTheme(colorScheme = colors.toMaterial(), typography = type.toMaterial()) {
        CompositionLocalProvider(
            LocalDoColors provides colors,
            LocalDoType provides type,
            LocalDoMotion provides motion,
            LocalContentColor provides colors.ink,
            LocalTextStyle provides type.body,
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = colors.accent,
                backgroundColor = colors.accent.copy(alpha = 0.35f),
            ),
            content = content,
        )
    }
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
