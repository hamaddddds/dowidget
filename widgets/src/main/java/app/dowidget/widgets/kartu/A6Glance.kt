package app.dowidget.widgets.kartu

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
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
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

/* Agent 6's Glance blocks (round 2) for Udara, Libur, Gempa, Kartu. Bold system sans, solid shapes, cells filled by weights. */

/** Day/night color, resolved by the launcher's night mode. */
internal fun a6cp(day: Color, night: Color = day): ColorProvider = androidx.glance.color.ColorProvider(day = day, night = night)

internal object A6Ink {
    val ink: ColorProvider = a6cp(A6Colors.InkDay, A6Colors.InkNight)
    val ink2: ColorProvider = a6cp(A6Colors.Ink2Day, A6Colors.Ink2Night)
    val white: ColorProvider = a6cp(A6Colors.OnCard)
    val white2: ColorProvider = a6cp(A6Colors.OnCard2)
}

internal val A6Fam.groundP: ColorProvider get() = a6cp(groundDay, groundNight)
internal val A6Fam.boxP: ColorProvider get() = a6cp(boxDay, boxNight)
internal val A6Fam.accentP: ColorProvider get() = a6cp(accent)
internal val A6Fam.accentInkP: ColorProvider get() = a6cp(accentInkDay, accentInkNight)
internal val A6Fam.onAccentP: ColorProvider get() = a6cp(onAccent)

/** Text size that follows the user's font scale only up to [maxScale] (hero numbers pass 1f: fixed like iOS widgets). */
@Composable
internal fun a6sp(base: Float, maxScale: Float = 1.15f): TextUnit {
    val fs = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(0.5f)
    return (base * min(fs, maxScale) / fs).sp
}

/** System widget corner radius on Android 12+, 22 dp elsewhere (Glance draws no rounding before 12 anyway). */
internal fun GlanceModifier.a6Corner(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) cornerRadius(android.R.dimen.system_app_widget_background_radius)
    else cornerRadius(22.dp)

/** Opens the app; extra "dowidget.open" names the widget so the shell can deep-link (A1: "kartu" opens the KMT sheet). */
internal fun a6OpenApp(context: Context, widgetId: String): Action {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    intent.putExtra("dowidget.open", widgetId)
    return actionStartActivity(intent)
}

/** Safe snapshot read for provideGlance: never throws, falls back to the demo snapshot. */
internal suspend fun a6LoadSnapshot(context: Context): WidgetSnapshot =
    try { app.dowidget.data.DoData.get(context).snapshots.current() } catch (e: Exception) { Samples.snapshot(System.currentTimeMillis()) }

/** Live snapshot updates for provideContent. Never throws. */
internal fun a6Updates(context: Context): Flow<WidgetSnapshot> =
    try { app.dowidget.data.DoData.get(context).snapshots.snapshot.catch { } } catch (e: Exception) { emptyFlow() }

/** Rounded widget ground filling the whole cell, same padding on all four sides. */
@Composable
internal fun A6Frame(ground: ColorProvider, onClick: Action?, pad: Dp, content: @Composable () -> Unit) {
    var m = GlanceModifier.fillMaxSize().a6Corner().background(ground)
    if (onClick != null) m = m.clickable(onClick)
    Box(modifier = m.padding(pad), contentAlignment = Alignment.TopStart) { content() }
}

@Composable
internal fun A6Text(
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
internal fun A6Icon(res: Int, size: Dp, tint: ColorProvider, modifier: GlanceModifier = GlanceModifier) {
    Image(
        provider = ImageProvider(res),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

/** Icon in a solid circle. */
@Composable
internal fun A6Disc(res: Int, disc: Dp, icon: Dp, bg: ColorProvider, tint: ColorProvider) {
    Box(modifier = GlanceModifier.size(disc).cornerRadius(disc / 2).background(bg), contentAlignment = Alignment.Center) {
        A6Icon(res, icon, tint)
    }
}

/** Fully round chip: optional icon + bold label. */
@Composable
internal fun A6Pill(text: String, bg: ColorProvider, fg: ColorProvider, iconRes: Int? = null) {
    Box(
        modifier = GlanceModifier.cornerRadius(12.dp).background(bg).padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (iconRes != null) {
                A6Icon(iconRes, 13.dp, fg)
                Spacer(GlanceModifier.width(4.dp))
            }
            A6Text(text, a6sp(A6Type.LABEL, 1f), fg, FontWeight.Bold)
        }
    }
}

/** Solid rounded bar spanning its parent's width. */
@Composable
internal fun A6Bar(height: Dp, color: ColorProvider, radius: Dp = 3.dp, modifier: GlanceModifier = GlanceModifier) {
    Box(modifier = modifier.fillMaxWidth().height(height).cornerRadius(radius).background(color)) {}
}

/** Header band: filled icon + one-line label, optional trailing text right-aligned. */
@Composable
internal fun A6Header(iconRes: Int, iconTint: ColorProvider, label: String, labelColor: ColorProvider, trailing: String? = null, trailingColor: ColorProvider = A6Ink.ink2) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6Icon(iconRes, 16.dp, iconTint)
        Spacer(GlanceModifier.width(6.dp))
        A6Text(label, a6sp(A6Type.LABEL), labelColor, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
        if (trailing != null) {
            Spacer(GlanceModifier.width(6.dp))
            A6Text(trailing, a6sp(A6Type.LABEL), trailingColor, FontWeight.Medium, align = TextAlign.End)
        }
    }
}

/**
 * 1x1, 2x1, 4x1: one vertically centred row (disc, value + label), the row spans the cell; 4x1 adds [trailing]
 * (right-aligned) so the right half is never a void. Low cells (< 72 dp) put value and label on one line.
 */
@Composable
internal fun A6Compact(
    bucket: WidgetSize,
    size: DpSize,
    ground: ColorProvider,
    onClick: Action?,
    iconRes: Int,
    discBg: ColorProvider,
    discTint: ColorProvider,
    value: String,
    label: String,
    valueColor: ColorProvider = A6Ink.ink,
    labelColor: ColorProvider = A6Ink.ink2,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val pad = A6Type.padDp(bucket).dp
    if (bucket == WidgetSize.S1x1) {
        A6Frame(ground, onClick, 8.dp) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                A6Icon(iconRes, 20.dp, discBg)
                Spacer(GlanceModifier.height(2.dp))
                val v = A6Type.fit(A6Type.hero(size.height.value, 0.22f, 14f, 22f), value, size.width.value - 16f)
                A6Text(value, a6sp(v, 1f), valueColor, FontWeight.Bold, align = TextAlign.Center)
            }
        }
        return
    }
    val low = size.height.value < 72f
    val valueSp = A6Type.hero(size.height.value - 2 * pad.value, 0.42f, 17f, 26f)
    A6Frame(ground, onClick, pad) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            A6Disc(iconRes, if (low) 28.dp else 36.dp, if (low) 16.dp else 20.dp, discBg, discTint)
            Spacer(GlanceModifier.width(10.dp))
            if (low) {
                Row(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    A6Text(value, a6sp(valueSp, 1f), valueColor, FontWeight.Bold)
                    Spacer(GlanceModifier.width(8.dp))
                    A6Text(label, a6sp(A6Type.LABEL), labelColor, FontWeight.Medium, modifier = GlanceModifier.defaultWeight())
                }
            } else {
                Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    A6Text(value, a6sp(valueSp, 1f), valueColor, FontWeight.Bold)
                    A6Text(label, a6sp(A6Type.LABEL), labelColor, FontWeight.Medium)
                }
            }
            if (trailing != null && bucket == WidgetSize.S4x1) {
                Spacer(GlanceModifier.width(10.dp))
                trailing()
            }
        }
    }
}

/** Designed empty state: icon disc + 2-4 words + one action chip, centred. Compact cells get the one-row version. */
@Composable
internal fun A6Empty(
    bucket: WidgetSize,
    size: DpSize,
    ground: ColorProvider,
    onClick: Action?,
    iconRes: Int,
    discBg: ColorProvider,
    discTint: ColorProvider,
    title: String,
    chip: String,
    titleColor: ColorProvider = A6Ink.ink,
    chipBg: ColorProvider = discBg,
    chipFg: ColorProvider = discTint,
    chipColorCompact: ColorProvider = A6Ink.ink2,
) {
    if (A6Type.compact(bucket)) {
        A6Compact(bucket, size, ground, onClick, iconRes, discBg, discTint, title, chip, titleColor, chipColorCompact)
        return
    }
    val small = size.height.value < 150f
    A6Frame(ground, onClick, A6Type.padDp(bucket).dp) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            A6Disc(iconRes, if (small) 34.dp else 48.dp, if (small) 18.dp else 26.dp, discBg, discTint)
            Spacer(GlanceModifier.height(if (small) 6.dp else 10.dp))
            A6Text(title, a6sp(A6Type.BODY), titleColor, FontWeight.Bold, align = TextAlign.Center)
            Spacer(GlanceModifier.height(if (small) 6.dp else 10.dp))
            A6Pill(chip, chipBg, chipFg)
        }
    }
}
