package app.dowidget.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.dowidget.design.DoTheme
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.bounceClick
import kotlinx.coroutines.delay

internal data class ToastData(val id: Long, val text: String, val ok: Boolean)

/** In-app banner (the mockup's toast): a solid inverted pill above the nav. */
@Stable
internal class ToastState {
    var current by mutableStateOf<ToastData?>(null)
        private set
    private var seq = 0L

    fun show(text: String, ok: Boolean = true) {
        seq += 1
        current = ToastData(seq, text, ok)
    }

    fun dismiss(id: Long) {
        if (current?.id == id) current = null
    }
}

@Composable
internal fun rememberToastState(): ToastState = remember { ToastState() }

@Composable
internal fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val data = state.current
    val motion = DoTheme.motion
    val colors = DoTheme.colors
    LaunchedEffect(data?.id) {
        if (data != null) {
            delay(if (data.ok) 1800L else 3200L)
            state.dismiss(data.id)
        }
    }
    AnimatedContent(
        targetState = data,
        modifier = modifier,
        transitionSpec = {
            val base = if (motion.reduce) {
                fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
            } else {
                (slideInVertically(motion.spring()) { h -> h } + fadeIn(motion.fade()) + scaleIn(motion.spring(), initialScale = 0.9f)) togetherWith
                    (slideOutVertically(motion.gentle()) { h -> h / 2 } + fadeOut(motion.fade()))
            }
            base using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.BottomCenter,
        label = "toast",
    ) { d ->
        if (d == null) {
            Spacer(Modifier.height(0.dp))
        } else {
            Row(
                Modifier.padding(horizontal = 24.dp).widthIn(max = 360.dp)
                    .bounceClick(haptic = false) { state.dismiss(d.id) } // tap to send it away early
                    .clip(CircleShape).background(colors.ink)
                    .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.clip(CircleShape).background(if (d.ok) Palette.Green else Palette.Orange).padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PhIcon(if (d.ok) R.drawable.ph_check else R.drawable.ph_warning, null, tint = colors.bg, size = 12.dp)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    d.text,
                    style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.bg,
                    maxLines = 2,
                )
            }
        }
    }
}
