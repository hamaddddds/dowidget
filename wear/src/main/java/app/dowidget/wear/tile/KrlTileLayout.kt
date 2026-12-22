package app.dowidget.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.R
import app.dowidget.wear.core.WatchModel
import app.dowidget.wear.core.WearColors

/**
 * The KRL tile (W1). Round black ground, the screen edge is the progress ring (fills as the train gets close),
 * one big number in the middle, few words. Pure function of (state, now): the service builds a timeline of these,
 * the render test draws them directly.
 *
 * States: normal ("7 mnt"), soon (< 2 min: "Sekarang"), later (>= 60 min: clock + "1j 5m lagi"),
 * last train (red pill), low KMT balance (pill), stale (quiet amber dot, still shows data),
 * done for today ("Kereta habis"), no data ("Buka DoWidget di HP").
 */
object KrlTileLayout {
    const val RESOURCES_VERSION = "1"
    private const val IMG_TRAIN = "tile_train"
    private const val MIN = 60_000L
    private const val MAIN_ACTIVITY = "app.dowidget.wear.ui.MainActivity"

    private val Ground = argb(WearColors.Ground.toInt())
    private val Surface = argb(WearColors.Surface.toInt())
    private val Track = argb(WearColors.Surface2.toInt())
    private val Accent = argb(WearColors.KrlBlueBright.toInt())
    private val Ink = argb(WearColors.Ink.toInt())
    private val Ink2 = argb(WearColors.Ink2.toInt())
    private val Warn = argb(WearColors.Warn.toInt())
    private val Danger = argb(WearColors.Danger.toInt())
    private val CardRed = argb(WearColors.Card.toInt())

    fun resources(context: Context): ResourceBuilders.Resources =
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .addIdToImageMapping(
                IMG_TRAIN,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.tile_ic_train)
                            .build()
                    )
                    .build()
            )
            .build()

    fun root(context: Context, deviceParams: DeviceParameters, state: WatchState?, now: Long): LayoutElement {
        val k = scaleOf(deviceParams)
        val next = WatchModel.next(state, now)
        val stale = state != null && WatchModel.isStale(state, now)

        val progress: Float
        val center: LayoutElement
        val description: String
        if (state == null) {
            progress = 0f
            center = message(k, "Belum ada jadwal", "Buka DoWidget di HP", stale = false)
            description = "KRL: belum ada jadwal. Buka DoWidget di HP."
        } else if (next == null) {
            progress = 0f
            if (stale) {
                center = message(k, "Jadwal belum update", "Buka DoWidget di HP", stale = true)
                description = "KRL: jadwal belum update. Buka DoWidget di HP."
            } else {
                val name = state.nickname.ifBlank { "ham" }
                center = message(k, "Kereta habis", "Sampai besok, $name", stale = false)
                description = "KRL ke ${state.toName}: kereta habis untuk hari ini."
            }
        } else {
            val soon = next.msLeft < 2 * MIN
            progress = if (soon) 1f else next.progress
            center = trainBody(k, state, next, stale)
            val leaves = if (soon) "berangkat sekarang" else "${WatchModel.minutes(next.msLeft)} lagi"
            val plat = next.train.platform?.takeIf { it.isNotBlank() }?.let { ", peron $it" } ?: ""
            description = "KRL ke ${state.toName}, $leaves, jam ${WatchModel.clock(next.train.departAt)}$plat."
        }

        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(ModifiersBuilders.Background.Builder().setColor(Ground).build())
                    .setClickable(openApp(context))
                    .setSemantics(ModifiersBuilders.Semantics.Builder().setContentDescription(description).build())
                    .build()
            )
            .addContent(ring(k, progress))
            .addContent(center)
            .build()
    }

    // ---- parts ----

    /** Full-screen ring: grey track all around, blue part from 12 o'clock clockwise = how close the train is. */
    private fun ring(k: Float, progress: Float): LayoutElement {
        val thickness = dp(6f * k)
        val track = LayoutElementBuilders.Arc.Builder()
            .setAnchorAngle(degrees(0f))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
            .addContent(
                LayoutElementBuilders.ArcLine.Builder()
                    .setLength(degrees(360f))
                    .setThickness(thickness)
                    .setColor(Track)
                    .build()
            )
            .build()
        val box = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(padding(3f * k, 3f * k, 3f * k, 3f * k))
                    .build()
            )
            .addContent(track)
        val p = progress.coerceIn(0f, 1f)
        if (p > 0.01f) {
            box.addContent(
                LayoutElementBuilders.Arc.Builder()
                    .setAnchorAngle(degrees(0f))
                    .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
                    .addContent(
                        LayoutElementBuilders.ArcLine.Builder()
                            .setLength(degrees(if (p >= 0.995f) 360f else 360f * p))
                            .setThickness(thickness)
                            .setColor(Accent)
                            .build()
                    )
                    .build()
            )
        }
        return box.build()
    }

    private fun trainBody(k: Float, state: WatchState, next: WatchModel.Next, stale: Boolean): LayoutElement {
        val ms = next.msLeft
        val soon = ms < 2 * MIN
        val later = ms >= 60 * MIN
        val t = next.train
        val plat = t.platform?.takeIf { it.isNotBlank() }?.let { " · P$it" } ?: ""

        val col = LayoutElementBuilders.Column.Builder()
            .setWidth(dp(160f * k))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(topLabel(k, "ke ${state.toName}", stale))
            .addContent(spacer(2f * k))

        when {
            soon -> {
                col.addContent(spacer(6f * k))
                col.addContent(text("Sekarang", 34f * k, Accent, LayoutElementBuilders.FONT_WEIGHT_BOLD))
                col.addContent(spacer(6f * k))
                col.addContent(text("Berangkat ${WatchModel.clock(t.departAt)}$plat", 14f * k, Ink2))
            }
            later -> {
                col.addContent(spacer(2f * k))
                col.addContent(text(WatchModel.clock(t.departAt), 44f * k, Ink, LayoutElementBuilders.FONT_WEIGHT_BOLD))
                col.addContent(spacer(2f * k))
                col.addContent(text("${WatchModel.minutes(ms)} lagi$plat", 14f * k, Ink2))
            }
            else -> {
                val m = (ms / MIN).toInt().coerceAtLeast(0)
                col.addContent(
                    LayoutElementBuilders.Row.Builder()
                        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM)
                        .addContent(text("$m", 60f * k, Ink, LayoutElementBuilders.FONT_WEIGHT_BOLD))
                        .addContent(
                            text(
                                " mnt", 20f * k, Ink2, LayoutElementBuilders.FONT_WEIGHT_BOLD,
                                bottomPad = 10f * k,
                            )
                        )
                        .build()
                )
                col.addContent(text("Berangkat ${WatchModel.clock(t.departAt)}$plat", 14f * k, Ink2))
            }
        }

        bottomPill(k, state, next)?.let {
            col.addContent(spacer(8f * k))
            col.addContent(it)
        }
        return col.build()
    }

    /** One pill under the countdown, by priority: last train, low balance, following trains, best car. */
    private fun bottomPill(k: Float, state: WatchState, next: WatchModel.Next): LayoutElement? {
        if (next.isLast) return pill(k, "Kereta terakhir", Danger)
        val bal = state.cardBalance
        val fare = state.fareRupiah
        if (bal != null && fare != null && fare > 0 && bal < fare) {
            return if (bal <= 0) pill(k, "KMT ${WatchModel.rupiah(0)} · isi dulu", CardRed)
            else pill(k, "KMT ${WatchModel.rupiah(bal)} · kurang", Warn)
        }
        if (next.following.isNotEmpty()) {
            val times = next.following.take(2).joinToString(" · ") { WatchModel.clock(it.departAt) }
            return pill(k, "Lalu $times", Ink2)
        }
        val car = state.car
        if (car != null) {
            val exit = state.exitHint?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
            return pill(k, "Gerbong $car$exit", Ink2)
        }
        return null
    }

    /** Done / no data / stale-without-trains: solid train icon, one bold line, one quiet line. */
    private fun message(k: Float, title: String, sub: String, stale: Boolean): LayoutElement {
        val col = LayoutElementBuilders.Column.Builder()
            .setWidth(dp(160f * k))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(IMG_TRAIN)
                    .setWidth(dp(34f * k))
                    .setHeight(dp(34f * k))
                    .build()
            )
            .addContent(spacer(8f * k))
        if (stale) {
            col.addContent(
                LayoutElementBuilders.Row.Builder()
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                    .addContent(dot(k))
                    .addContent(spacerW(5f * k))
                    .addContent(text(title, 18f * k, Ink, LayoutElementBuilders.FONT_WEIGHT_BOLD))
                    .build()
            )
        } else {
            col.addContent(text(title, 20f * k, Ink, LayoutElementBuilders.FONT_WEIGHT_BOLD))
        }
        col.addContent(spacer(4f * k))
        col.addContent(text(sub, 14f * k, Ink2, maxLines = 2))
        return col.build()
    }

    private fun topLabel(k: Float, label: String, stale: Boolean): LayoutElement {
        if (!stale) return text(label, 14f * k, Ink2, LayoutElementBuilders.FONT_WEIGHT_MEDIUM)
        return LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(dot(k))
            .addContent(spacerW(5f * k))
            .addContent(text(label, 14f * k, Ink2, LayoutElementBuilders.FONT_WEIGHT_MEDIUM))
            .build()
    }

    /** Quiet amber dot = phone data is old; we still show what we have. */
    private fun dot(k: Float): LayoutElement {
        val size = 7f * k
        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(size))
            .setHeight(dp(size))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(Warn)
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(size / 2f)).build())
                            .build()
                    )
                    .build()
            )
            .build()
    }

    private fun pill(k: Float, label: String, color: androidx.wear.protolayout.ColorBuilders.ColorProp): LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(Surface)
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(12f * k)).build())
                            .build()
                    )
                    .setPadding(padding(10f * k, 10f * k, 4f * k, 5f * k))
                    .build()
            )
            .addContent(text(label, 13f * k, color, LayoutElementBuilders.FONT_WEIGHT_MEDIUM))
            .build()

    private fun text(
        value: String,
        sizeSp: Float,
        color: androidx.wear.protolayout.ColorBuilders.ColorProp,
        weight: Int = LayoutElementBuilders.FONT_WEIGHT_NORMAL,
        maxLines: Int = 1,
        bottomPad: Float = 0f,
    ): LayoutElement {
        val b = LayoutElementBuilders.Text.Builder()
            .setText(value)
            .setMaxLines(maxLines)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(sp(sizeSp))
                    .setColor(color)
                    .setWeight(weight)
                    .build()
            )
        if (bottomPad > 0f) {
            b.setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(padding(0f, 0f, 0f, bottomPad))
                    .build()
            )
        }
        return b.build()
    }

    private fun spacer(h: Float): LayoutElement =
        LayoutElementBuilders.Spacer.Builder().setHeight(dp(h)).build()

    private fun spacerW(w: Float): LayoutElement =
        LayoutElementBuilders.Spacer.Builder().setWidth(dp(w)).build()

    private fun padding(start: Float, end: Float, top: Float, bottom: Float): ModifiersBuilders.Padding =
        ModifiersBuilders.Padding.Builder()
            .setStart(dp(start))
            .setEnd(dp(end))
            .setTop(dp(top))
            .setBottom(dp(bottom))
            .build()

    private fun openApp(context: Context): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder()
            .setId("open_app")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(context.packageName)
                            .setClassName(MAIN_ACTIVITY)
                            .build()
                    )
                    .build()
            )
            .build()

    /** Galaxy Watch 4 44 mm is ~227 dp wide; scale everything to the real screen (40 mm ~198 dp). */
    private fun scaleOf(dp: DeviceParameters): Float {
        val w = dp.screenWidthDp
        return if (w <= 0) 1f else (w / 227f).coerceIn(0.8f, 1.25f)
    }
}
