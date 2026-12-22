package app.dowidget.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring as springSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable

/**
 * Motion tokens. Springs, never linear. When [reduce] is true (user "Kurangi gerak" or system animator
 * scale 0) every moving spec snaps; [fade] stays a short 150 ms cross-fade so state changes are still readable.
 */
@Immutable
class DoMotion(val reduce: Boolean) {

    /** Bouncy: presses, toggles, selection, the nav lens. dampingRatio 0.7, stiffness 400. */
    fun <T> spring(): FiniteAnimationSpec<T> =
        if (reduce) snap() else springSpec(dampingRatio = 0.7f, stiffness = 400f)

    /** Calm: expanding cards, sheets, layout changes. dampingRatio 0.9, stiffness 300. */
    fun <T> gentle(): FiniteAnimationSpec<T> =
        if (reduce) snap() else springSpec(dampingRatio = 0.9f, stiffness = 300f)

    /** Quick and firm: press-down, small nudges. dampingRatio 0.6, stiffness 800. */
    fun <T> snappy(): FiniteAnimationSpec<T> =
        if (reduce) snap() else springSpec(dampingRatio = 0.6f, stiffness = 800f)

    /** 150 ms cross-fade. Kept even with reduced motion. */
    fun <T> fade(): FiniteAnimationSpec<T> = tween(durationMillis = FadeMillis, easing = FastOutSlowInEasing)

    /** Delay for the n-th item of a list that staggers in (40 ms each, capped at 8 items). 0 when reduced. */
    fun staggerDelayMillis(index: Int): Int =
        if (reduce) 0 else index.coerceIn(0, StaggerMaxItems) * StaggerMillis

    companion object {
        const val FadeMillis = 150
        const val StaggerMillis = 40
        const val StaggerMaxItems = 8
        const val PressScale = 0.96f
    }
}
