package app.dowidget.design

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/** Tints for the two glass surfaces (nav pill + route chip) and the nav lens. */
object GlassTints {
    fun surface(dark: Boolean): Color =
        if (dark) Color(0xFF1C1C1E).copy(alpha = 0.62f) else Color(0xFFFFFFFF).copy(alpha = 0.66f)

    /** Android 11 and below: no blur, so a nearly solid card. */
    fun fallback(dark: Boolean): Color =
        if (dark) Palette.DarkCard.copy(alpha = 0.92f) else Palette.LightCard.copy(alpha = 0.92f)

    fun lens(dark: Boolean): Color =
        if (dark) Palette.DarkBox2.copy(alpha = 0.72f) else Palette.LightBox.copy(alpha = 0.82f)

    fun shadow(dark: Boolean): Color =
        if (dark) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.12f)
}

/**
 * Liquid glass on Kyant backdrop: refraction lens + blur + vibrancy on Android 13+, blur only on Android 12,
 * a 92% solid card below. [backdrop] is the LayerBackdrop of the content behind (Modifier.layerBackdrop).
 * Press or drag scaling must go through [layerBlock] (not an outer graphicsLayer) so the refraction stays aligned.
 * [shape] must be a CornerBasedShape (RoundedCornerShape / CircleShape): the lens needs corner radii.
 */
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    shape: CornerBasedShape,
    surface: Color,
    fallback: Color,
    blurRadius: Dp = 10.dp,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 24.dp,
    highlightAlpha: Float = 0.6f,
    shadowRadius: Dp = 24.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.18f),
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val highlight: (() -> Highlight?)? =
            if (highlightAlpha > 0f) ({ Highlight(width = 1.dp, alpha = highlightAlpha) }) else null
        val shadow: (() -> Shadow?)? =
            if (shadowRadius > 0.dp) ({ Shadow(radius = shadowRadius, color = shadowColor) }) else null
        return this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(blurRadius.toPx())
                // No-op below Android 13 (no RuntimeShader), so Android 12 gets blur only.
                lens(refractionHeight.toPx(), refractionAmount.toPx())
            },
            highlight = highlight,
            shadow = shadow,
            layerBlock = layerBlock,
            onDrawSurface = { drawRect(surface) },
        )
    }
    val transformed = if (layerBlock != null) this.graphicsLayer(layerBlock) else this
    val shadowed = if (shadowRadius > 0.dp) {
        transformed.shadow(
            elevation = shadowRadius / 3,
            shape = shape,
            clip = false,
            ambientColor = shadowColor,
            spotColor = shadowColor,
        )
    } else {
        transformed
    }
    return shadowed.clip(shape).background(fallback)
}
