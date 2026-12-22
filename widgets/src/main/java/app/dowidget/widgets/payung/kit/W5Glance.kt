package app.dowidget.widgets.payung.kit

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.dowidget.data.Samples
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.WidgetSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.min

/** Glance building blocks for Agent 5's widgets. Glance cannot load Inter, so: bold system sans, big numbers, solid shapes. */

/** Day/night color for Glance (resolved by the launcher's night mode). */
fun cp(day: Color, night: Color = day): ColorProvider = androidx.glance.color.ColorProvider(day = day, night = night)

val Fam.groundP: ColorProvider get() = cp(groundDay, groundNight)
val Fam.boxP: ColorProvider get() = cp(boxDay, boxNight)
val Fam.accentP: ColorProvider get() = cp(accent, accent)
val Fam.accentInkP: ColorProvider get() = cp(accentInkDay, accentInkNight)
val Fam.onAccentP: ColorProvider get() = cp(onAccent, onAccent)

object GInk {
    val ink: ColorProvider = cp(W5Colors.InkDay, W5Colors.InkNight)
    val ink2: ColorProvider = cp(W5Colors.Ink2Day, W5Colors.Ink2Night)
    val white: ColorProvider = cp(Color.White, Color.White)
    val white2: ColorProvider = cp(W5Colors.OnCard2, W5Colors.OnCard2)
}

/**
 * Text size that grows with the user's font scale only up to [maxScale], so a 130 dp widget never clips.
 * Hero numbers pass maxScale = 1f (fixed, like iOS widgets); labels grow up to 1.15x.
 */
@Composable
fun gsp(base: Float, maxScale: Float = 1.15f): TextUnit {
    val fs = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(0.5f)
    return (base * min(fs, maxScale) / fs).sp
}

/** Safe snapshot read for widgets: never throws, falls back to the demo snapshot. */
suspend fun loadSnapshot(context: Context): WidgetSnapshot =
    try { app.dowidget.data.DoData.get(context).snapshots.current() } catch (e: Exception) { Samples.snapshot(System.currentTimeMillis()) }

/** Live snapshot updates for provideContent (collectAsState). Never throws. */
fun snapshotUpdates(context: Context): Flow<WidgetSnapshot> =
    try { app.dowidget.data.DoData.get(context).snapshots.snapshot.catch { } } catch (e: Exception) { emptyFlow() }

/** Empty state: icon disc + one short line. Compact sizes get the one-line version. */
@Composable
fun GEmpty(bucket: WidgetSize, fam: Fam, onClick: Action?, iconRes: Int, msg: String) {
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, onClick, iconRes, fam.accentP, fam.onAccentP, "–", msg)
        return
    }
    GFrame(fam.groundP, onClick) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GIconDisc(iconRes, 36.dp, 20.dp, fam.accentP, fam.onAccentP)
            Spacer(GlanceModifier.height(8.dp))
            GText(msg, gsp(13f), GInk.ink2, FontWeight.Medium, maxLines = 2, align = TextAlign.Center)
        }
    }
}

/** Opens the app (its launcher activity). Extra "dowidget.open" names the widget for the shell to deep-link. */
fun openAppAction(context: Context, widgetId: String): Action {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    intent.putExtra("dowidget.open", widgetId)
    return actionStartActivity(intent)
}

/** Rounded widget ground. */
@Composable
fun GFrame(
    ground: ColorProvider,
    onClick: Action?,
    padH: Dp = 14.dp,
    padV: Dp = 14.dp,
    content: @Composable () -> Unit,
) {
    var m = GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(ground)
    if (onClick != null) m = m.clickable(onClick)
    Box(modifier = m.padding(horizontal = padH, vertical = padV), contentAlignment = Alignment.TopStart) { content() }
}

@Composable
fun GText(
    text: String,
    size: TextUnit,
    color: ColorProvider,
    weight: FontWeight = FontWeight.Medium,
    modifier: GlanceModifier = GlanceModifier,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontSize = size, fontWeight = weight, textAlign = align, fontFamily = FontFamily.SansSerif),
        maxLines = maxLines,
    )
}

@Composable
fun GIcon(res: Int, size: Dp, tint: ColorProvider, modifier: GlanceModifier = GlanceModifier) {
    Image(
        provider = ImageProvider(res),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Icon in a solid circle (one hero shape per card). */
@Composable
fun GIconDisc(res: Int, disc: Dp, icon: Dp, bg: ColorProvider, tint: ColorProvider) {
    Box(
        modifier = GlanceModifier.size(disc).cornerRadius(disc / 2).background(bg),
        contentAlignment = Alignment.Center,
    ) { GIcon(res, icon, tint) }
}

/** Small top label: filled icon + 12 sp text. */
@Composable
fun GLabel(res: Int, iconTint: ColorProvider, text: String, color: ColorProvider = GInk.ink2, modifier: GlanceModifier = GlanceModifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        GIcon(res, 16.dp, iconTint)
        Spacer(GlanceModifier.width(6.dp))
        GText(text, gsp(12f), color, FontWeight.Medium)
    }
}

/** Fully round pill with bold text. */
@Composable
fun GPill(text: String, bg: ColorProvider, fg: ColorProvider, size: Float = 12f, padH: Dp = 8.dp) {
    Box(
        modifier = GlanceModifier.cornerRadius(11.dp).background(bg).padding(horizontal = padH, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { GText(text, gsp(size, 1f), fg, FontWeight.Bold) }
}

/** Solid rounded bar of a fixed size. */
@Composable
fun GBlock(width: Dp?, height: Dp, color: ColorProvider, radius: Dp = 3.dp, modifier: GlanceModifier = GlanceModifier) {
    var m = modifier
    m = if (width != null) m.width(width) else m.fillMaxWidth()
    Box(modifier = m.height(height).cornerRadius(radius).background(color)) {}
}

/**
 * Bottom-aligned bar chart. Glance allows at most 10 children per container, so bars are grouped in rows of up to 6.
 */
@Composable
fun GBars(heights: List<Dp>, colors: List<ColorProvider>, modifier: GlanceModifier, gap: Dp = 4.dp, radius: Dp = 3.dp) {
    val chunks = heights.indices.toList().chunked(6)
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        for (chunk in chunks) {
            Row(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.Bottom) {
                for (i in chunk) {
                    Box(
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = gap / 2),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(modifier = GlanceModifier.fillMaxWidth().height(heights[i]).cornerRadius(radius).background(colors[i])) {}
                    }
                }
            }
        }
    }
}

/**
 * Compact layout for sizes the widget was not designed for (1x1, 2x1, 4x1): never clipped.
 */
@Composable
fun GCompact(
    bucket: WidgetSize,
    ground: ColorProvider,
    onClick: Action?,
    iconRes: Int,
    discBg: ColorProvider,
    discTint: ColorProvider,
    value: String,
    label: String,
    valueColor: ColorProvider = GInk.ink,
    labelColor: ColorProvider = GInk.ink2,
) {
    if (bucket == WidgetSize.S1x1) {
        GFrame(ground, onClick, padH = 6.dp, padV = 8.dp) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GIcon(iconRes, 16.dp, discBg)
                Spacer(GlanceModifier.height(2.dp))
                GText(value, gsp(15f, 1f), valueColor, FontWeight.Bold, align = TextAlign.Center)
            }
        }
    } else {
        GFrame(ground, onClick, padH = 12.dp, padV = 6.dp) {
            Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                GIconDisc(iconRes, 32.dp, 18.dp, discBg, discTint)
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    GText(value, gsp(20f, 1f), valueColor, FontWeight.Bold)
                    GText(label, gsp(12f), labelColor, FontWeight.Medium)
                }
            }
        }
    }
}

/** True for the sizes that get the full design. */
fun WidgetSize.isCompact(): Boolean = this == WidgetSize.S1x1 || this == WidgetSize.S2x1 || this == WidgetSize.S4x1
fun WidgetSize.isWide(): Boolean = this == WidgetSize.S4x2 || this == WidgetSize.S4x4
