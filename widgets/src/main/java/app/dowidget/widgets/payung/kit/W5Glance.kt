package app.dowidget.widgets.payung.kit

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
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
import app.dowidget.widgets.bucketFor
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
 * Bottom-aligned bar chart. Glance allows at most 10 children per container: up to 10 bars sit in one row, more are
 * split into two equal halves (12 bars = 6 + 6), so every bar keeps the same width.
 */
@Composable
fun GBars(heights: List<Dp>, colors: List<ColorProvider>, modifier: GlanceModifier, gap: Dp = 4.dp, radius: Dp = 3.dp) {
    val n = minOf(heights.size, colors.size, 20)
    val chunks = if (n <= 10) listOf((0 until n).toList()) else (0 until n).toList().chunked((n + 1) / 2)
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

// ---------------------------------------------------------------------------------------------------------------
// Round 2 layout kit. Every widget uses SizeMode.Exact; LocalSize.current is the real cell. Structure for 2x2 and up:
// WHeader (1 line) / WHero (defaultWeight, takes all leftover height, centred) / WFooter (1 line or chips), or two
// balanced WCol columns. Compact sizes (2x1, 4x1) are one centred row (WCompact). Empty states use WEmpty.
// ---------------------------------------------------------------------------------------------------------------

/** System widget corner radius on Android 12+, 22 dp otherwise (cornerRadius is a no-op before API 31). */
fun GlanceModifier.widgetCorner(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= 31) this.cornerRadius(android.R.dimen.system_app_widget_background_radius)
    else this.cornerRadius(22.dp)

private fun frameModifier(ground: ColorProvider, onClick: Action?, bucket: WidgetSize): GlanceModifier {
    var m = GlanceModifier.fillMaxSize().widgetCorner().background(ground)
    if (onClick != null) m = m.clickable(onClick)
    return m.padding(W5Layout.pad(bucket))
}

/** Widget ground, padded the same on all four sides, content stacked top to bottom. */
@Composable
fun WFrame(ground: ColorProvider, onClick: Action?, bucket: WidgetSize, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = frameModifier(ground, onClick, bucket),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
        content = content,
    )
}

/** Widget ground with a vertically centred row inside (compact sizes, two balanced columns). */
@Composable
fun WFrameRow(ground: ColorProvider, onClick: Action?, bucket: WidgetSize, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = frameModifier(ground, onClick, bucket),
        horizontalAlignment = Alignment.Start,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Header band: filled icon + label (takes the width) + optional trailing bit (pill, count). One line. */
@Composable
fun WHeader(
    iconRes: Int,
    iconTint: ColorProvider,
    label: String,
    labelColor: ColorProvider = GInk.ink2,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GIcon(iconRes, 16.dp, iconTint)
        Spacer(GlanceModifier.width(6.dp))
        GText(label, gsp(W5Layout.SMALL), labelColor, FontWeight.Medium, GlanceModifier.defaultWeight())
        if (trailing != null) {
            Spacer(GlanceModifier.width(6.dp))
            trailing()
        }
    }
}

/** Hero band: takes ALL the height left in the column, content centred in it (or [align]). */
@Composable
fun ColumnScope.WHero(align: Alignment = Alignment.Center, content: @Composable () -> Unit) {
    Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = align) { content() }
}

/** Footer band: one full-width row. */
@Composable
fun WFooter(align: Alignment.Horizontal = Alignment.Start, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = align,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One of two balanced columns: equal width, full height. */
@Composable
fun RowScope.WCol(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
        content = content,
    )
}

/** Bold hero line; [sp] from W5Layout.heroSp, font scale cancelled so it never clips. */
@Composable
fun WHeroText(text: String, sp: Float, color: ColorProvider, align: TextAlign = TextAlign.Center, modifier: GlanceModifier = GlanceModifier) {
    GText(text, gsp(sp, 1f), color, FontWeight.Bold, modifier = modifier, maxLines = 1, align = align)
}

/** 24 dp pill: optional icon + bold small text. */
@Composable
fun WChip(
    text: String,
    bg: ColorProvider,
    fg: ColorProvider,
    iconRes: Int? = null,
    iconTint: ColorProvider? = null,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(
        modifier = modifier.height(W5Layout.CHIP_H).cornerRadius(12.dp).background(bg).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (iconRes != null) {
                GIcon(iconRes, 14.dp, iconTint ?: fg)
                Spacer(GlanceModifier.width(5.dp))
            }
            GText(text, gsp(W5Layout.SMALL, 1.1f), fg, FontWeight.Bold)
        }
    }
}

/** 24 dp pill with a quiet label and a bold value, e.g. "KRI 20%". Pass defaultWeight in [modifier] to share a row. */
@Composable
fun WPairChip(
    label: String,
    value: String,
    bg: ColorProvider,
    labelColor: ColorProvider,
    valueColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(
        modifier = modifier.height(W5Layout.CHIP_H).cornerRadius(12.dp).background(bg).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GText(label, gsp(W5Layout.SMALL, 1.1f), labelColor, FontWeight.Medium)
            Spacer(GlanceModifier.width(5.dp))
            GText(value, gsp(W5Layout.SMALL, 1.1f), valueColor, FontWeight.Bold)
        }
    }
}

/** Bottom-aligned bars, each [fractions] (0..1) of [barMax] (computed from the real room), at least [minBar]. */
@Composable
fun WBars(
    fractions: List<Float>,
    barMax: Dp,
    colors: List<ColorProvider>,
    modifier: GlanceModifier,
    gap: Dp = 4.dp,
    radius: Dp = 3.dp,
    minBar: Dp = 4.dp,
) {
    val n = minOf(fractions.size, colors.size, 12)
    val heights = List(n) { i -> (barMax * fractions[i].coerceIn(0f, 1f)).coerceAtLeast(minBar).coerceAtMost(barMax.coerceAtLeast(minBar)) }
    GBars(heights, colors.take(n), modifier, gap, radius)
}

/**
 * Compact sizes (2x1, 4x1, and 1x1 as a fallback): one vertically centred row, disc + value (+ label), with an
 * optional [trailing] part that takes the rest of a 4x1. Value and label stack when the cell is tall enough.
 */
@Composable
fun WCompact(
    bucket: WidgetSize,
    size: DpSize,
    ground: ColorProvider,
    onClick: Action?,
    iconRes: Int,
    discBg: ColorProvider,
    discTint: ColorProvider,
    value: String,
    label: String,
    valueColor: ColorProvider = GInk.ink,
    labelColor: ColorProvider = GInk.ink2,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val inner = W5Layout.inner(size, bucket)
    if (bucket == WidgetSize.S1x1) {
        var m = GlanceModifier.fillMaxSize().widgetCorner().background(ground)
        if (onClick != null) m = m.clickable(onClick)
        Column(
            modifier = m.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GIcon(iconRes, 18.dp, discBg)
            Spacer(GlanceModifier.height(2.dp))
            WHeroText(value, W5Layout.heroSp(inner.width, inner.height - 20.dp, value.length, 24f, 14f), valueColor)
        }
        return
    }
    val stacked = W5Layout.stacked(size, bucket)
    val sp = W5Layout.compactSp(size, bucket)
    val disc = if (stacked) 40.dp else minOf(32.dp, inner.height)
    val withTrailing = trailing != null && bucket == WidgetSize.S4x1
    // Room left for text: inline label only when it really fits beside the value.
    val textRoom = inner.width - disc - 10.dp - (if (withTrailing) inner.width * 0.45f else 0.dp)
    val valueW = W5Layout.textW(value.length, sp, 0.64f)
    val showInlineLabel = !stacked && label.isNotEmpty() &&
        valueW + 8.dp + W5Layout.textW(label.length, W5Layout.SMALL) <= textRoom
    val valueSp = if (valueW > textRoom) (sp * textRoom.value / valueW.value).coerceAtLeast(12f) else sp
    WFrameRow(ground, onClick, bucket) {
        GIconDisc(iconRes, disc, disc * 0.55f, discBg, discTint)
        Spacer(GlanceModifier.width(10.dp))
        val textMod = if (withTrailing) GlanceModifier else GlanceModifier.defaultWeight()
        if (stacked) {
            Column(modifier = textMod, verticalAlignment = Alignment.CenterVertically) {
                WHeroText(value, valueSp, valueColor, TextAlign.Start)
                if (label.isNotEmpty()) GText(label, gsp(W5Layout.SMALL), labelColor, FontWeight.Medium)
            }
        } else {
            Row(modifier = textMod, verticalAlignment = Alignment.CenterVertically) {
                WHeroText(value, valueSp, valueColor, TextAlign.Start)
                if (showInlineLabel) {
                    Spacer(GlanceModifier.width(8.dp))
                    GText(label, gsp(W5Layout.SMALL), labelColor, FontWeight.Medium)
                }
            }
        }
        if (withTrailing) {
            Spacer(GlanceModifier.width(12.dp))
            Row(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                trailing!!.invoke(this)
            }
        }
    }
}

/**
 * Designed empty / not-yet state with the same structure as the real widget: header (widget name), centred icon +
 * 2-4 words in the hero band, one action chip in the footer. Compact sizes: one centred row (chip on 4x1).
 */
@Composable
fun WEmpty(
    bucket: WidgetSize,
    size: DpSize,
    fam: Fam,
    onClick: Action?,
    iconRes: Int,
    title: String,
    words: String,
    chip: String,
) {
    val inner = W5Layout.inner(size, bucket)
    if (bucket.isCompact()) {
        val chipFits = bucket == WidgetSize.S4x1
        WCompact(
            bucket, size, fam.groundP, onClick, iconRes, fam.accentP, fam.onAccentP, words, title,
            valueColor = GInk.ink,
            trailing = if (chipFits) { { Spacer(GlanceModifier.defaultWeight()); WChip(chip, fam.accentP, fam.onAccentP) } } else null,
        )
        return
    }
    val band = inner.height - W5Layout.HEADER_H - W5Layout.CHIP_H - W5Layout.GAP * 2
    val wideRow = inner.width >= 220.dp
    val wordsSp = W5Layout.STAT
    WFrame(fam.groundP, onClick, bucket) {
        WHeader(iconRes, fam.accentP, title)
        Spacer(GlanceModifier.height(W5Layout.GAP))
        WHero {
            if (wideRow) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (band >= 36.dp) {
                        GIconDisc(iconRes, 36.dp, 20.dp, fam.boxP, fam.accentInkP)
                        Spacer(GlanceModifier.width(10.dp))
                    }
                    GText(words, gsp(wordsSp), GInk.ink, FontWeight.Bold, maxLines = 2)
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                    if (band >= 76.dp) {
                        GIconDisc(iconRes, 40.dp, 22.dp, fam.boxP, fam.accentInkP)
                        Spacer(GlanceModifier.height(8.dp))
                    }
                    GText(words, gsp(wordsSp), GInk.ink, FontWeight.Bold, maxLines = 2, align = TextAlign.Center)
                }
            }
        }
        Spacer(GlanceModifier.height(W5Layout.GAP))
        WFooter(align = Alignment.CenterHorizontally) { WChip(chip, fam.accentP, fam.onAccentP) }
    }
}

/** Real cell size and its bucket, read once per composition. */
class WRoom(val size: DpSize, val bucket: WidgetSize) {
    val inner: DpSize get() = W5Layout.inner(size, bucket)
}

@Composable
fun rememberRoom(): WRoom {
    val s = androidx.glance.LocalSize.current
    return WRoom(s, bucketFor(s))
}
