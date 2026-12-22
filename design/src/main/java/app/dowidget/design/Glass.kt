package app.dowidget.design

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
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

    /** Solid lens, drawn UNDER the icons: Android 11 and below. */
    fun lens(dark: Boolean): Color =
        if (dark) Palette.DarkBox2.copy(alpha = 0.72f) else Palette.LightBox.copy(alpha = 0.82f)

    /**
     * Glass lens on the selected tab (Android 12+). Drawn under the icons on its own blurred sample of the
     * page: a touch lighter than the bar in dark mode, a touch darker in light mode, like iOS 26.
     */
    fun lensGlass(dark: Boolean): Color =
        if (dark) Color(0xFF48484A).copy(alpha = 0.66f) else Color(0xFFDCDCE2).copy(alpha = 0.74f)

    fun shadow(dark: Boolean): Color =
        if (dark) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.12f)
}

/** True when this device draws real glass (RenderEffect blur). Below Android 12 glass is a near-solid card. */
val GlassSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Liquid glass on Kyant backdrop: refraction lens + blur + vibrancy on Android 13+, blur only on Android 12,
 * a 92% solid card below. [backdrop] is the LayerBackdrop of the content behind (Modifier.layerBackdrop).
 *
 * PERFORMANCE (read this): Kyant re-applies the effects (new blur RenderEffect + shader uniforms) whenever
 * the modifier element is updated with new lambdas, and every call of this function makes new lambdas.
 * So build it once: `val glass = remember(keys) { Modifier.liquidGlass(...) }` and `.then(glass)`. Never
 * call it directly in a body that recomposes often (theme fade, drag, pager scroll).
 * Everything that animates goes in as a lambda read in the layer/draw phase (no recomposition, no blur rebuild):
 * - [layerBlock]: scale / translate / alpha. Goes through the glass so the refraction stays aligned.
 * - [surfaceAlpha]: multiplies the surface tint alpha (draw phase only).
 * - [magnify]: scales the sampled backdrop around the centre (draw phase only), a lens "zoom".
 * - [blurProgress]: 0..1 multiplier on the blur radius. This one DOES rebuild the blur on every frame it
 *   changes, so use it only for a short entrance ramp that settles at 1.
 * [blurRadius] 0 skips the blur pass (cheapest), [vibrant] false skips the saturation pass.
 * [exportedBackdrop] records this glass (without its children) into that LayerBackdrop, so a glass drawn on
 * top (the nav lens) can refract this glass instead of blurring the page a second time.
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
    vibrant: Boolean = true,
    surfaceAlpha: (() -> Float)? = null,
    magnify: (() -> Float)? = null,
    blurProgress: (() -> Float)? = null,
    exportedBackdrop: LayerBackdrop? = null,
): Modifier {
    if (GlassSupported) {
        val highlight: (() -> Highlight?)? =
            if (highlightAlpha > 0f) {
                val h = Highlight(width = 1.dp, alpha = highlightAlpha)
                ({ h })
            } else {
                null
            }
        val shadow: (() -> Shadow?)? =
            if (shadowRadius > 0.dp) {
                val s = Shadow(radius = shadowRadius, color = shadowColor)
                ({ s })
            } else {
                null
            }
        val shapeBlock: () -> Shape = { shape }
        val effects: BackdropEffectScope.() -> Unit = {
            if (vibrant) vibrancy()
            val progress = blurProgress?.invoke()?.coerceIn(0f, 1f) ?: 1f
            val radius = blurRadius.toPx() * progress
            if (radius >= 0.5f) blur(radius)
            // No-op below Android 13 (no RuntimeShader), so Android 12 gets blur only.
            lens(refractionHeight.toPx(), refractionAmount.toPx())
        }
        val onDrawSurface: DrawScope.() -> Unit = if (surfaceAlpha == null) {
            { drawRect(surface) }
        } else {
            {
                val a = (surface.alpha * surfaceAlpha()).coerceIn(0f, 1f)
                if (a > 0f) drawRect(surface.copy(alpha = a))
            }
        }
        val onDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = if (magnify == null) {
            { draw -> draw() }
        } else {
            { draw ->
                val m = magnify()
                if (m == 1f) draw() else scale(m, m) { draw() }
            }
        }
        return this.drawBackdrop(
            backdrop = backdrop,
            shape = shapeBlock,
            effects = effects,
            highlight = highlight,
            shadow = shadow,
            layerBlock = layerBlock,
            exportedBackdrop = exportedBackdrop,
            onDrawBackdrop = onDrawBackdrop,
            onDrawSurface = onDrawSurface,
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
    val tinted = if (surfaceAlpha != null) {
        // Fallback still honours a draw-phase alpha (pressed lens), without recomposition.
        shadowed.clip(shape).drawBehindAlpha(fallback, surfaceAlpha)
    } else {
        shadowed.clip(shape).background(fallback)
    }
    return tinted
}

private fun Modifier.drawBehindAlpha(color: Color, alpha: () -> Float): Modifier =
    this.then(
        Modifier.drawBehind {
            val a = (color.alpha * alpha()).coerceIn(0f, 1f)
            if (a > 0f) drawRect(color.copy(alpha = a))
        },
    )
