package app.dowidget.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import app.dowidget.wear.core.WearColors
import kotlinx.coroutines.delay

/** Compose colors from the lead's WearColors (watch is always dark: black ground, one blue accent). */
internal object WC {
    val Ground = Color(WearColors.Ground)
    val Surface = Color(WearColors.Surface)
    val Surface2 = Color(WearColors.Surface2)
    val Blue = Color(WearColors.KrlBlue)
    val BlueBright = Color(WearColors.KrlBlueBright)
    val Ink = Color(WearColors.Ink)
    val Ink2 = Color(WearColors.Ink2)
    val Ink3 = Color(WearColors.Ink3)
    val Warn = Color(WearColors.Warn)
    val Danger = Color(WearColors.Danger)
    val CardRed = Color(WearColors.Card)
    val Ok = Color(WearColors.Ok)
}

@Composable
fun DoWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}

/** Theme + app scaffold (curved time text) on a black ground: what MainActivity and every render case use. */
@Composable
fun DoWatchApp(content: @Composable () -> Unit) {
    DoWatchTheme {
        AppScaffold {
            Box(Modifier.fillMaxSize().background(WC.Ground)) { content() }
        }
    }
}

/**
 * Entrance: fade + slight scale-up, staggered by [index]. With [animate] false (renders, reduce motion)
 * the item is drawn at its final state from the first frame.
 */
@Composable
internal fun Modifier.entrance(index: Int, animate: Boolean): Modifier {
    val a = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) {
            delay(70L * index.coerceAtMost(6))
            a.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
        } else {
            a.snapTo(1f)
        }
    }
    return this.graphicsLayer {
        val v = a.value
        alpha = v
        val s = 0.9f + 0.1f * v
        scaleX = s
        scaleY = s
    }
}
