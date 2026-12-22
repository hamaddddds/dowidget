package app.dowidget.widgets.krl

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.dowidget.data.DoData
import app.dowidget.data.DoSync
import app.dowidget.data.Route
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException
import app.dowidget.design.R as DR

/**
 * The KRL widget: one widget, six layouts picked by the REAL cell size (SizeMode.Exact + bucketFor).
 * Ground is KRL blue with white ink; the hero is a live countdown when the next train is within an hour,
 * otherwise the departure clock. Every layout fills its cell (header / hero band / footer, or two full-height columns).
 */
class KrlWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = loadSnapshot(context)
        KrlTicker.schedule(context, first, System.currentTimeMillis())
        val updates: Flow<WidgetSnapshot> = try {
            DoData.get(context).snapshots.snapshot.catch { }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            emptyFlow()
        }
        provideContent {
            val snap by remember { updates }.collectAsState(initial = first)
            // Reading the tick makes a running session recompose with a fresh "now" on every KrlTicker alarm.
            val tick = currentState<Preferences>()[KrlTicker.Tick] ?: 0L
            val now = maxOf(System.currentTimeMillis(), tick)
            val ctx = LocalContext.current
            LaunchedEffect(snap.updatedAtMillis, now / 60_000L) {
                KrlTicker.schedule(ctx, snap, System.currentTimeMillis())
            }
            KrlContent(krlUi(snap, now), now)
        }
    }
}

class KrlWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KrlWidget()
}

/** Pergi/Pulang: flips the saved route, asks for fresh data, re-renders. */
class KrlSwapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val stores = DoData.get(context).stores
            val r = stores.route.first()
            stores.setRoute(Route(from = r.to, to = r.from))
            DoSync.refreshNow(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Data layer not ready: nothing to swap yet.
        }
        KrlTicker.bump(context)
    }
}

/** "Perbarui": asks for fresh data now and re-renders. */
class KrlRefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            DoSync.refreshNow(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Data layer not ready; the next tick tries again.
        }
        KrlTicker.bump(context)
    }
}

// ---------------------------------------------------------------- look (shared by every size)

private val Ink = Color.White
private val Ink2 = Color(0xC7FFFFFF)
private val KrlBlue = Color(0xFF0B78BD)

private fun color(c: Color): ColorProvider = androidx.glance.color.ColorProvider(day = c, night = c)

/** SMALL text role (the only Glance Text size besides state words): 12 sp, 11 sp in very short cells. */
private fun small(sp: Int, bold: Boolean = false, c: Color = if (bold) Ink else Ink2, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color(c), fontSize = sp.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align)

/** The real room of this widget and the sizes derived from it. */
internal class KrlBox(val size: DpSize, val bucket: WidgetSize) {
    private val compact = bucket == WidgetSize.S1x1 || bucket == WidgetSize.S2x1 || bucket == WidgetSize.S4x1

    /** 12 dp at 1x1/2x1/4x1, 16 dp at 2x2 and up, same on all four sides. */
    val pad: Dp = if (compact) 12.dp else 16.dp
    val innerW: Dp = (size.width.value - 2 * pad.value).coerceAtLeast(0f).dp
    val innerH: Dp = (size.height.value - 2 * pad.value).coerceAtLeast(0f).dp

    /** SMALL text size in sp. */
    val smallSp: Int = if (innerH.value < 44f) 11 else 12

    /** Hero text size for 2x2+: clamp(cellHeight * 0.28, 28, 64) sp. */
    val heroSp: Float = (size.height.value * 0.28f).coerceIn(28f, 64f)

    /** Height of the auto-sized hero box (auto-size fills it, then shrinks to fit the width). */
    val heroBox: Dp = (heroSp * 1.18f).dp

    /** Height of a TITLE box (destination name): about 18 sp, shrinks for long names. */
    val titleBox: Dp = if (innerH.value < 44f) 17.dp else 22.dp
}

@Composable
private fun Ic(res: Int, size: Dp, tint: Color = Ink) {
    Image(
        provider = ImageProvider(res),
        contentDescription = null,
        modifier = GlanceModifier.size(size),
        colorFilter = ColorFilter.tint(color(tint)),
    )
}

/** Auto-sized single-line bold text; the [modifier] must bound both width and height. */
@Composable
private fun Auto(text: String, modifier: GlanceModifier, align: KrlAlign = KrlAlign.Start, color: Int = KrlRemote.White) {
    AndroidRemoteViews(KrlRemote.text(LocalContext.current, text, align, color), modifier)
}

/** The hero: live countdown or departure clock, auto-sized into [modifier]'s box. */
@Composable
private fun Hero(ui: KrlUi, now: Long, modifier: GlanceModifier, align: KrlAlign = KrlAlign.Center) {
    AndroidRemoteViews(KrlRemote.hero(LocalContext.current, ui, now, align), modifier)
}

/** "7 mnt", "1j 5m" past an hour. Never negative. */
private fun minutesText(ms: Long): String {
    val m = KrlFmt.minutesLeft(ms)
    return if (m < 60) "$m mnt" else "${m / 60}j ${m % 60}m"
}

/** The hero train is the last one tonight (nothing after it in the data, and it is the snapshot's last train). */
private fun isLast(ui: KrlUi): Boolean =
    ui.next != null && ui.later.isEmpty() && (ui.lastTrain == null || ui.lastTrain == ui.time)

/** Rounded track with a white fill. [trackWidth] must be the bar's real width (from KrlBox), not a design width. */
@Composable
private fun Bar(trackWidth: Dp, fill: Float, height: Dp = 5.dp, dim: Boolean = false) {
    Box(GlanceModifier.fillMaxWidth().height(height).background(ImageProvider(R.drawable.krl_track))) {
        Box(
            GlanceModifier
                .width((trackWidth.value * fill.coerceIn(0f, 1f)).coerceAtLeast(height.value).dp)
                .height(height)
                .background(ImageProvider(if (dim) R.drawable.krl_fill_dim else R.drawable.krl_fill)),
        ) {}
    }
}

/** A pill: solid white with blue text for an action, translucent with white text for info. Wraps its content. */
@Composable
private fun Pill(text: String, icon: Int?, solid: Boolean, action: Action?, sp: Int = 12) {
    val ink = if (solid) KrlBlue else Ink
    var m = GlanceModifier
        .height(28.dp)
        .background(ImageProvider(if (solid) R.drawable.krl_chip_solid else R.drawable.krl_chip))
        .padding(horizontal = 12.dp)
    if (action != null) m = m.clickable(action)
    Row(modifier = m, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Ic(icon, 14.dp, ink)
            Spacer(GlanceModifier.width(5.dp))
        }
        Text(text, style = small(sp, bold = true, c = ink), maxLines = 1)
    }
}

// ---------------------------------------------------------------- content

internal enum class KrlScreen { Train, NoData, Stale, Done }

internal fun krlScreen(ui: KrlUi): KrlScreen = when {
    ui.next != null -> KrlScreen.Train
    ui.stale -> KrlScreen.Stale
    ui.mode == KrlMode.Done -> KrlScreen.Done
    else -> KrlScreen.NoData
}

/**
 * The whole widget for one state. Reads nothing but its arguments and LocalSize (renders call it directly).
 * No train to show -> a designed state: [KrlUi.stale] "Jadwal perlu update", Done "Kereta habis", else "Belum ada jadwal".
 */
@Composable
internal fun KrlContent(ui: KrlUi, now: Long) {
    val context = LocalContext.current
    val size = LocalSize.current
    val bucket = bucketFor(size)
    val box = KrlBox(size, bucket)
    val screen = krlScreen(ui)
    val tap: Action =
        if (screen == KrlScreen.Stale) actionRunCallback<KrlRefreshAction>() else actionStartActivity(openAppIntent(context, "krl"))
    val corners = if (Build.VERSION.SDK_INT >= 31) {
        GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        GlanceModifier.cornerRadius(22.dp)
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .then(corners)
            .background(ImageProvider(R.drawable.krl_wground))
            .clickable(tap)
            .padding(box.pad),
    ) {
        if (screen != KrlScreen.Train) {
            KrlState(screen, ui, box)
        } else {
            when (bucket) {
                WidgetSize.S1x1 -> Krl1x1(ui, now, box)
                WidgetSize.S2x1 -> Krl2x1(ui, now, box)
                WidgetSize.S2x2 -> Krl2x2(ui, now, box)
                WidgetSize.S4x1 -> Krl4x1(ui, now, box)
                WidgetSize.S4x2 -> Krl4x2(ui, now, box)
                WidgetSize.S4x4 -> Krl4x4(ui, now, box)
            }
        }
    }
}

// ---------------------------------------------------------------- states (no train to show)

private class StateCopy(val icon: Int, val word: String, val words: String, val chip: String?)

private fun stateCopy(screen: KrlScreen, ui: KrlUi): StateCopy = when (screen) {
    KrlScreen.Stale -> StateCopy(DR.drawable.ph_arrows_clockwise, "Update", "Jadwal perlu update", "Perbarui")
    KrlScreen.Done -> StateCopy(DR.drawable.ph_moon_stars, "Habis", "Kereta habis", ui.firstTomorrowTime?.let { "Besok $it" })
    else -> StateCopy(DR.drawable.ph_train, "Buka", "Belum ada jadwal", "Buka app")
}

/** Designed empty / stale / done state: icon + 2-3 words + one chip, centred in the whole cell. */
@Composable
private fun KrlState(screen: KrlScreen, ui: KrlUi, box: KrlBox) {
    val context = LocalContext.current
    val copy = stateCopy(screen, ui)
    val chipAction: Action? = when (screen) {
        KrlScreen.Stale -> actionRunCallback<KrlRefreshAction>()
        KrlScreen.NoData -> actionStartActivity(openAppIntent(context, "krl"))
        else -> null
    }
    val solid = chipAction != null
    val words = TextStyle(color = color(Ink), fontSize = 15.sp, fontWeight = FontWeight.Bold)
    when (box.bucket) {
        WidgetSize.S1x1 -> Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Ic(copy.icon, if (box.innerH.value < 44f) 18.dp else 24.dp)
            Spacer(GlanceModifier.height(4.dp))
            Text(copy.word, style = small(box.smallSp, bold = true, align = TextAlign.Center), maxLines = 1)
        }
        WidgetSize.S2x1, WidgetSize.S4x1, WidgetSize.S4x2 -> {
            val circle = (box.innerH.value * 0.62f).coerceIn(30f, 52f).dp
            val chip = copy.chip
            // The chip goes under the words when there is height for it, beside them in a short 4x1, never in 2x1.
            val chipUnder = chip != null && box.bucket != WidgetSize.S2x1 && box.innerH.value >= 64f
            val chipBeside = chip != null && box.bucket == WidgetSize.S4x1 && !chipUnder
            Row(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = GlanceModifier.size(circle).background(ImageProvider(R.drawable.krl_circle)),
                    contentAlignment = Alignment.Center,
                ) { Ic(copy.icon, (circle.value * 0.5f).dp) }
                Spacer(GlanceModifier.width(12.dp))
                Column(verticalAlignment = Alignment.CenterVertically) {
                    Text(copy.words, style = words, maxLines = if (box.bucket == WidgetSize.S2x1) 2 else 1)
                    if (chipUnder && chip != null) {
                        Spacer(GlanceModifier.height(8.dp))
                        Pill(chip, null, solid, chipAction)
                    }
                }
                if (chipBeside && chip != null) {
                    Spacer(GlanceModifier.width(12.dp))
                    Pill(chip, null, solid, chipAction)
                }
            }
        }
        else -> {
            val tight = box.innerH.value < 110f
            val circle = (box.innerH.value * 0.3f).coerceIn(32f, 60f).dp
            val gap = if (tight) 6.dp else 10.dp
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = GlanceModifier.size(circle).background(ImageProvider(R.drawable.krl_circle)),
                    contentAlignment = Alignment.Center,
                ) { Ic(copy.icon, (circle.value * 0.5f).dp) }
                Spacer(GlanceModifier.height(gap))
                Text(
                    copy.words,
                    style = TextStyle(color = color(Ink), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    maxLines = 2,
                )
                val chip = copy.chip
                if (chip != null) {
                    Spacer(GlanceModifier.height(gap))
                    Pill(chip, null, solid, chipAction)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- departures box (4x2, 4x4)

/**
 * The trains after the hero train as rows sharing the box height evenly, in a filled inner box (radius 14).
 * [boxW]/[boxH]: the box's real size. [lastRow]: add "moon Terakhir 22.23" (last train tonight) as the final row.
 * The caller's [modifier] sizes the box (e.g. defaultWeight().fillMaxHeight() inside a Row).
 */
@Composable
private fun DeparturesBox(ui: KrlUi, now: Long, modifier: GlanceModifier, boxW: Dp, boxH: Dp, sp: Int, lastRow: Boolean) {
    val padH = 12f
    val padV = 6f
    val innerH = (boxH.value - 2 * padV).coerceAtLeast(0f)
    val lastClock = ui.later.lastOrNull()?.let { KrlFmt.clock(it.departAtMillis) }
    val showLast = lastRow && ui.lastTrain != null && ui.later.isNotEmpty() && ui.lastTrain != lastClock
    val slots = if (innerH >= 3 * 28f + (if (showLast) 28f else 0f)) 3 else 2
    val rows = ui.later.take(slots)
    Column(
        modifier = modifier
            .background(ImageProvider(R.drawable.krl_box))
            .padding(horizontal = padH.dp, vertical = padV.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (rows.isEmpty()) {
            Ic(DR.drawable.ph_moon_stars, 18.dp)
            Spacer(GlanceModifier.height(6.dp))
            Text("Ini yang terakhir", style = small(sp, bold = true, align = TextAlign.Center), maxLines = 2)
        } else {
            val count = rows.size + if (showLast) 1 else 0
            val rowH = innerH / count
            val timeH = (rowH * 0.5f).coerceIn(15f, 22f)
            val timeW = timeH * 2.7f
            val minW = 34f
            val barW = (boxW.value - 2 * padH - timeW - minW - 16f).coerceAtLeast(12f)
            rows.forEachIndexed { i, d ->
                val ms = d.departAtMillis - now
                val fill = (1f - ms.toFloat() / (45 * 60_000f)).coerceIn(0.08f, 1f)
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Auto(
                        KrlFmt.clock(d.departAtMillis),
                        GlanceModifier.width(timeW.dp).height(timeH.dp),
                        color = if (i == 0) KrlRemote.White else KrlRemote.White2,
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                        Bar(barW.dp, fill, height = 4.dp, dim = i > 0)
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Text(
                        KrlFmt.minutesShort(ms),
                        style = small(sp, align = TextAlign.End),
                        maxLines = 1,
                        modifier = GlanceModifier.width(minW.dp),
                    )
                }
            }
            if (showLast) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Ic(DR.drawable.ph_moon_stars, 14.dp, Ink2)
                    Spacer(GlanceModifier.width(6.dp))
                    Text("Terakhir", style = small(sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    Text(ui.lastTrain ?: "", style = small(sp, bold = true, align = TextAlign.End), maxLines = 1)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- sizes (one train to show)

/**
 * Second line under a live countdown: "Berangkat 12.27" (the word keeps the ticking "06.59" from reading as a
 * clock time, since the Indonesian locale writes both with a dot); under a static clock hero: how long ("1j 5m" / "Besok").
 */
private fun secondary(ui: KrlUi): String = when {
    KrlRemote.isLive(ui) -> "Berangkat ${ui.time}"
    ui.mode == KrlMode.Later -> ui.laterDayWord
    else -> minutesText(ui.msLeft)
}

/** Footer end text: "P2", "Terakhir" for the last train tonight, or the car when no platform is known. */
@Composable
private fun FooterEnd(ui: KrlUi, sp: Int) {
    if (isLast(ui)) {
        Ic(DR.drawable.ph_moon_stars, 12.dp, Ink2)
        Spacer(GlanceModifier.width(4.dp))
        Text("Terakhir", style = small(sp), maxLines = 1)
    } else {
        val end = ui.platformShort.ifEmpty { ui.car?.let { "Gbg $it" } ?: "" }
        if (end.isNotEmpty()) Text(end, style = small(sp, align = TextAlign.End), maxLines = 1)
    }
}

/** 1x1: destination code over the minutes, one centred column. */
@Composable
private fun Krl1x1(ui: KrlUi, now: Long, box: KrlBox) {
    val codeH = (box.innerH.value * 0.46f).coerceIn(16f, 34f)
    val sub = if (KrlRemote.isLive(ui)) minutesText(ui.msLeft) else ui.time
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Auto(ui.toCode, GlanceModifier.fillMaxWidth().height(codeH.dp), KrlAlign.Center)
        Spacer(GlanceModifier.height(2.dp))
        Text(sub, style = small(box.smallSp, align = TextAlign.Center), maxLines = 1)
    }
}

/** 2x1: two equal halves in one centred row: destination + "P2 · 7 mnt" | departure clock as hero. */
@Composable
private fun Krl2x1(ui: KrlUi, now: Long, box: KrlBox) {
    val heroH = (box.innerH.value * 0.85f).coerceIn(22f, 52f)
    val caption = listOf(
        if (isLast(ui)) "Terakhir" else ui.platformShort,
        if (ui.mode == KrlMode.Later) ui.laterDayWord else minutesText(ui.msLeft),
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Auto(ui.toName, GlanceModifier.fillMaxWidth().height(box.titleBox))
            Spacer(GlanceModifier.height(2.dp))
            Text(caption, style = small(box.smallSp), maxLines = 1)
        }
        Spacer(GlanceModifier.width(10.dp))
        Auto(ui.time, GlanceModifier.defaultWeight().height(heroH.dp), KrlAlign.End)
    }
}

/** 2x2: header, hero band (all remaining height, hero centred), bar + time/platform footer. */
@Composable
private fun Krl2x2(ui: KrlUi, now: Long, box: KrlBox) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 14.dp)
            Spacer(GlanceModifier.width(6.dp))
            Auto(ui.toName, GlanceModifier.defaultWeight().height(box.titleBox))
        }
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
            Hero(ui, now, GlanceModifier.fillMaxWidth().height(box.heroBox), KrlAlign.Center)
        }
        Bar(box.innerW, ui.fill)
        Spacer(GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(secondary(ui), style = small(box.smallSp, bold = true), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            FooterEnd(ui, box.smallSp)
        }
    }
}

/** 4x1: one centred row: train icon box, destination over "12.27 · P2", hero at the end (~1/3 of the width). */
@Composable
private fun Krl4x1(ui: KrlUi, now: Long, box: KrlBox) {
    val iconBox = box.innerH.value.coerceIn(28f, 40f)
    val heroW = box.innerW.value * 0.34f
    val heroH = (box.innerH.value * 0.9f).coerceIn(26f, 54f)
    val caption = listOf(secondary(ui), if (isLast(ui)) "Terakhir" else ui.platformShort)
        .filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier.size(iconBox.dp).background(ImageProvider(R.drawable.krl_box_sm)),
            contentAlignment = Alignment.Center,
        ) { Ic(DR.drawable.ph_train, (iconBox * 0.55f).dp) }
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Auto(ui.toName, GlanceModifier.fillMaxWidth().height(box.titleBox))
            Spacer(GlanceModifier.height(2.dp))
            Text(caption, style = small(box.smallSp), maxLines = 1)
        }
        Spacer(GlanceModifier.width(12.dp))
        Hero(ui, now, GlanceModifier.width(heroW.dp).height(heroH.dp), KrlAlign.End)
    }
}

/**
 * 4x2: two equal full-height columns. Left = the 2x2 (header, hero band, bar, footer).
 * Right = the trains after it, rows sharing the column height evenly. No chips.
 */
@Composable
private fun Krl4x2(ui: KrlUi, now: Long, box: KrlBox) {
    val gap = 12f
    val colW = ((box.innerW.value - gap) / 2f).coerceAtLeast(0f)
    Row(modifier = GlanceModifier.fillMaxSize()) {
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ic(DR.drawable.ph_train, 14.dp)
                Spacer(GlanceModifier.width(6.dp))
                Auto(ui.toName, GlanceModifier.defaultWeight().height(box.titleBox))
            }
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
                Hero(ui, now, GlanceModifier.fillMaxWidth().height(box.heroBox), KrlAlign.Center)
            }
            Bar(colW.dp, ui.fill)
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(secondary(ui), style = small(box.smallSp, bold = true), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                FooterEnd(ui, box.smallSp)
            }
        }
        Spacer(GlanceModifier.width(gap.dp))
        DeparturesBox(ui, now, GlanceModifier.defaultWeight().fillMaxHeight(), colW.dp, box.innerH, box.smallSp, lastRow = false)
    }
}

/**
 * 4x4: header with swap, hero row (hero | time + platform/car), middle band (all remaining height) with the
 * vertical stop diagram and the departures box side by side, footer chips (fare, KMT).
 */
@Composable
private fun Krl4x4(ui: KrlUi, now: Long, box: KrlBox) {
    val sp = box.smallSp
    val headerH = 28f
    val heroH = minOf(box.heroBox.value, box.innerH.value * 0.26f)
    val chips = buildList<Pair<Int, String>> {
        ui.fare?.let { add(DR.drawable.ph_ticket to KrlFmt.rupiah(it)) }
        val kmt = ui.balance?.let { b -> KrlFmt.rupiah(b) + (ui.tripsLeft?.let { " \u00B7 $it\u00D7" } ?: "") } ?: "Scan KMT"
        add(DR.drawable.ph_credit_card to kmt)
    }
    val chipH = 30f
    val midH = (box.innerH.value - headerH - 8f - heroH - 10f - 10f - chipH).coerceAtLeast(0f)
    val gap = 12f
    val colW = ((box.innerW.value - gap) / 2f).coerceAtLeast(0f)
    val maxStops = (midH / 22f).toInt().coerceIn(2, 5)
    val rightTop = if (KrlRemote.isLive(ui)) ui.time else secondary(ui)
    val rightBottom = listOf(
        if (isLast(ui)) "Terakhir" else ui.platformShort,
        ui.car?.let { c -> "Gerbong $c" + (ui.door?.let { " \u00B7 $it" } ?: "") } ?: "",
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")

    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth().height(headerH.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 16.dp)
            Spacer(GlanceModifier.width(8.dp))
            Auto(ui.toName, GlanceModifier.defaultWeight().height(box.titleBox))
            Spacer(GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .size(headerH.dp)
                    .background(ImageProvider(R.drawable.krl_circle))
                    .clickable(actionRunCallback<KrlSwapAction>()),
                contentAlignment = Alignment.Center,
            ) { Ic(DR.drawable.ph_arrows_left_right, 15.dp) }
        }
        Spacer(GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Hero(ui, now, GlanceModifier.defaultWeight().height(heroH.dp), KrlAlign.Start)
            Spacer(GlanceModifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Auto(rightTop, GlanceModifier.width((box.titleBox.value * 2.8f).dp).height(box.titleBox), KrlAlign.End)
                if (rightBottom.isNotEmpty()) Text(rightBottom, style = small(sp, align = TextAlign.End), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            StopDiagram(ui, now, GlanceModifier.defaultWeight().fillMaxHeight(), maxStops, sp)
            Spacer(GlanceModifier.width(gap.dp))
            DeparturesBox(ui, now, GlanceModifier.defaultWeight().fillMaxHeight(), colW.dp, midH.dp, sp, lastRow = true)
        }
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth().height(chipH.dp)) {
            chips.forEachIndexed { i, (icon, text) ->
                if (i > 0) Spacer(GlanceModifier.width(8.dp))
                FillChip(GlanceModifier.defaultWeight(), icon, text)
            }
        }
    }
}

/** A chip that shares the footer width: icon + auto-shrinking value. */
@Composable
private fun FillChip(modifier: GlanceModifier, icon: Int, text: String) {
    Row(
        modifier = modifier.fillMaxHeight().background(ImageProvider(R.drawable.krl_chip)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, 14.dp)
        Spacer(GlanceModifier.width(6.dp))
        Auto(text, GlanceModifier.defaultWeight().height(15.dp))
    }
}

/** [max] stops of [nodes]: first, last and evenly spaced between. */
private fun pickStops(nodes: List<KrlNode>, max: Int): List<KrlNode> {
    if (nodes.size <= max) return nodes
    val n = nodes.size
    return (0 until max).map { i -> nodes[(i * (n - 1) + (max - 1) / 2) / (max - 1)] }.distinct()
}

/**
 * Vertical line diagram of the trip: one row per stop sharing the height evenly, dot + line on the left,
 * name, time at the end. Reached part white, the rest dim; the train badge sits at the last reached stop.
 */
@Composable
private fun StopDiagram(ui: KrlUi, now: Long, modifier: GlanceModifier, maxStops: Int, sp: Int) {
    val stops = pickStops(ui.nodes, maxStops)
    val reached = stops.indexOfLast { it.atMillis in 1..now }.coerceAtLeast(0)
    Column(modifier = modifier) {
        stops.forEachIndexed { i, s ->
            val end = i == 0 || i == stops.size - 1
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = GlanceModifier.width(18.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = GlanceModifier.width(18.dp).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        var top = GlanceModifier.width(3.dp).defaultWeight()
                        if (i > 0) top = top.background(ImageProvider(if (i <= reached) R.drawable.krl_line else R.drawable.krl_line_dim))
                        Box(modifier = top) {}
                        var bottom = GlanceModifier.width(3.dp).defaultWeight()
                        if (i < stops.size - 1) {
                            bottom = bottom.background(ImageProvider(if (i < reached) R.drawable.krl_line else R.drawable.krl_line_dim))
                        }
                        Box(modifier = bottom) {}
                    }
                    if (i == reached) {
                        Box(
                            modifier = GlanceModifier.size(18.dp).background(ImageProvider(R.drawable.krl_badge)),
                            contentAlignment = Alignment.Center,
                        ) { Ic(DR.drawable.ph_train, 11.dp, KrlBlue) }
                    } else {
                        Image(
                            provider = ImageProvider(if (i < reached) R.drawable.krl_dot_on else R.drawable.krl_dot_off),
                            contentDescription = null,
                            modifier = GlanceModifier.size(10.dp),
                        )
                    }
                }
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    s.name,
                    style = small(sp, bold = end, c = if (end) Ink else Ink2),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (s.atMillis > 0L) {
                    Text(KrlFmt.clock(s.atMillis), style = small(sp, align = TextAlign.End), maxLines = 1)
                }
            }
        }
    }
}
