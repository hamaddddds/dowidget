package app.dowidget.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Stateless sun/moon button (40 dp circle). The icon swaps with a rotation + scale spring:
 * the old one spins out, the new one spins in. The app's `ThemeSwitch()` wires this to Settings.theme.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun ThemeSwitchButton(
    dark: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    // Center in window coordinates, so the theme reveal circle grows out of this button.
    val center = remember { floatArrayOf(Float.NaN, Float.NaN) }
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                center[0] = pos.x + coords.size.width / 2f
                center[1] = pos.y + coords.size.height / 2f
            }
            .semantics {
                role = Role.Button
                contentDescription = if (dark) "Ganti ke mode terang" else "Ganti ke mode gelap"
            }
            .bounceClick(pressedScale = 0.9f) {
                if (!center[0].isNaN()) ThemeReveal.originInWindow = Offset(center[0], center[1])
                onToggle()
            }
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.card),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = dark,
            transitionSpec = {
                if (motion.reduce) {
                    fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                } else {
                    (fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.55f, stiffness = 420f), initialScale = 0.3f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.3f))
                }
            },
            contentAlignment = Alignment.Center,
            label = "themeIcon",
        ) { isDark ->
            val rotation by transition.animateFloat(
                transitionSpec = {
                    if (motion.reduce) tween(0) else spring(dampingRatio = 0.55f, stiffness = 300f)
                },
                label = "themeRotation",
            ) { state ->
                when (state) {
                    EnterExitState.PreEnter -> -120f
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> 120f
                }
            }
            PhIcon(
                res = if (isDark) R.drawable.ph_moon else R.drawable.ph_sun,
                contentDescription = null,
                tint = if (isDark) colors.ink else Palette.Orange,
                size = 22.dp,
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
    }
}
