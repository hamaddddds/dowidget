package app.dowidget.widgets.krl

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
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
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.floor
import app.dowidget.design.R as DR

/**
 * The KRL widget: one widget, six layouts picked by size (1x1 .. 4x4).
 * Ground is KRL blue with white ink; the big number is a live countdown that ticks on the home screen.
 */
class KrlWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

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

// ---------------------------------------------------------------- look

private val Ink = Color.White
private val Ink2 = Color(0xC7FFFFFF)
private val KrlBlue = Color(0xFF0B78BD)

private fun color(c: Color): ColorProvider = androidx.glance.color.ColorProvider(day = c, night = c)

private fun style(size: Int, weight: FontWeight = FontWeight.Medium, c: Color = Ink2, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color(c), fontSize = size.sp, fontWeight = weight, textAlign = align)

@Composable
private fun Ic(res: Int, size: Dp, tint: Color = Ink) {
    Image(
        provider = ImageProvider(res),
        contentDescription = null,
        modifier = GlanceModifier.size(size),
        colorFilter = ColorFilter.tint(color(tint)),
    )
}

@Composable
private fun KrlContent(ui: KrlUi, now: Long) {
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(22.dp)
            .background(ImageProvider(R.drawable.krl_ground))
            .clickable(actionStartActivity(openAppIntent(context, "krl"))),
    ) {
        when (bucket) {
            WidgetSize.S1x1 -> Krl1x1(ui)
            WidgetSize.S2x1 -> Krl2x1(ui)
            WidgetSize.S2x2 -> Krl2x2(ui)
            WidgetSize.S4x1 -> Krl4x1(ui)
            WidgetSize.S4x2 -> Krl4x2(ui, now)
            WidgetSize.S4x4 -> Krl4x4(ui)
        }
    }
}

// ---------------------------------------------------------------- sizes

/** 1x1: train + destination code. */
@Composable
private fun Krl1x1(ui: KrlUi) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxSize().padding(9.dp)) {
        Ic(DR.drawable.ph_train, 16.dp)
        Spacer(GlanceModifier.defaultWeight())
        AndroidRemoteViews(KrlRemote.text(context, ui.toCode), GlanceModifier.fillMaxWidth().height(22.dp))
    }
}

/** 2x1: destination only, big. */
@Composable
private fun Krl2x1(ui: KrlUi) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 13.dp)
            Spacer(GlanceModifier.width(5.dp))
            Text("ke", style = style(11), maxLines = 1)
        }
        AndroidRemoteViews(KrlRemote.text(context, ui.toName), GlanceModifier.fillMaxWidth().height(27.dp))
    }
}

/** 2x2: destination, big countdown, bar, time and platform. */
@Composable
private fun Krl2x2(ui: KrlUi) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
        Row(GlanceModifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 15.dp)
            Spacer(GlanceModifier.width(6.dp))
            AndroidRemoteViews(KrlRemote.text(context, ui.toName), GlanceModifier.defaultWeight().height(22.dp))
        }
        AndroidRemoteViews(KrlRemote.hero(context, ui), GlanceModifier.fillMaxWidth().defaultWeight())
        Spacer(GlanceModifier.height(6.dp))
        Bar(trackWidth = 102.dp, fill = ui.fill)
        Spacer(GlanceModifier.height(7.dp))
        Text(ui.caption, style = style(12), maxLines = 1)
    }
}

/** 4x1: destination, time, platform, countdown. */
@Composable
private fun Krl4x1(ui: KrlUi) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.size(36.dp).background(ImageProvider(R.drawable.krl_box_sm)),
            contentAlignment = Alignment.Center,
        ) { Ic(DR.drawable.ph_train, 20.dp) }
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            AndroidRemoteViews(KrlRemote.text(context, ui.toName), GlanceModifier.fillMaxWidth().height(24.dp))
            Text(ui.caption, style = style(12), maxLines = 1)
        }
        Spacer(GlanceModifier.width(8.dp))
        AndroidRemoteViews(KrlRemote.hero(context, ui, alignEnd = true), GlanceModifier.width(100.dp).height(44.dp))
    }
}

/** 4x2: the 2x2 on the left; next three trains, car and KMT trips on the right. */
@Composable
private fun Krl4x2(ui: KrlUi, now: Long) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize().padding(16.dp)) {
        Column(GlanceModifier.width(112.dp).fillMaxHeight()) {
            Row(GlanceModifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Ic(DR.drawable.ph_train, 15.dp)
                Spacer(GlanceModifier.width(6.dp))
                AndroidRemoteViews(KrlRemote.text(context, ui.toName), GlanceModifier.defaultWeight().height(22.dp))
            }
            AndroidRemoteViews(KrlRemote.hero(context, ui), GlanceModifier.fillMaxWidth().defaultWeight())
            Spacer(GlanceModifier.height(4.dp))
            Text(ui.caption, style = style(12), maxLines = 1)
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            if (ui.later.isEmpty()) {
                Text(if (ui.mode == KrlMode.NoData) "Belum ada jadwal" else "Ini yang terakhir", style = style(13), maxLines = 1)
            } else {
                ui.later.forEachIndexed { i, d ->
                    if (i > 0) Spacer(GlanceModifier.height(4.dp))
                    NextRow(context, d.departAtMillis, now, first = i == 0)
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth().height(26.dp)) {
                Chip(GlanceModifier.defaultWeight(), DR.drawable.ph_train_simple, ui.carShort)
                Spacer(GlanceModifier.width(6.dp))
                Chip(GlanceModifier.defaultWeight(), DR.drawable.ph_credit_card, ui.tripsLeft?.let { "$it\u00D7 lagi" } ?: "Cek KMT")
            }
        }
    }
}

/** 4x4: everything, with the Pergi/Pulang swap. */
@Composable
private fun Krl4x4(ui: KrlUi) {
    val context = LocalContext.current
    Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
        // Header: greeting + swap.
        Row(GlanceModifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 16.dp)
            Spacer(GlanceModifier.width(8.dp))
            Text(ui.greeting, style = style(13), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .size(30.dp)
                    .background(ImageProvider(R.drawable.krl_circle))
                    .clickable(actionRunCallback<KrlSwapAction>()),
                contentAlignment = Alignment.Center,
            ) { Ic(DR.drawable.ph_arrows_left_right, 16.dp) }
        }
        // Hero: countdown left, departure time and platform right.
        Row(GlanceModifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.Bottom) {
            AndroidRemoteViews(KrlRemote.hero(context, ui), GlanceModifier.width(150.dp).fillMaxHeight())
            Spacer(GlanceModifier.defaultWeight())
            Column(horizontalAlignment = Alignment.End) {
                val top = when (ui.mode) {
                    KrlMode.Countdown -> ui.time
                    KrlMode.Later -> ui.laterDayWord
                    KrlMode.Done -> ui.lastTrain ?: "\u2013"
                    KrlMode.NoData -> "\u2013"
                }
                val bottom = when (ui.mode) {
                    KrlMode.Done -> "terakhir"
                    KrlMode.NoData -> "buka app"
                    else -> ui.platformLong
                }
                Text(top, style = style(20, FontWeight.Bold, Ink, TextAlign.End), maxLines = 1)
                Text(bottom, style = style(12, align = TextAlign.End), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        // Line diagram with the train between stops, station names under the ends.
        Column(GlanceModifier.fillMaxWidth()) {
            LineDiagram(ui)
            Spacer(GlanceModifier.height(2.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                Text(ui.nodes.first().name, style = style(11), maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                Text(ui.nodes.last().name, style = style(11, align = TextAlign.End), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        // Tiles: car + door, fare, KMT balance, density.
        Column(GlanceModifier.fillMaxWidth()) {
            Row(GlanceModifier.fillMaxWidth().height(38.dp)) {
                Tile(GlanceModifier.defaultWeight(), DR.drawable.ph_train_simple, ui.carText)
                Spacer(GlanceModifier.width(6.dp))
                Tile(GlanceModifier.defaultWeight(), DR.drawable.ph_ticket, ui.fare?.let { KrlFmt.rupiah(it) } ?: "Tarif \u2013")
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(GlanceModifier.fillMaxWidth().height(38.dp)) {
                Tile(
                    GlanceModifier.defaultWeight(), DR.drawable.ph_credit_card,
                    ui.balance?.let { KrlFmt.rupiah(it) } ?: "Scan KMT",
                    extra = ui.tripsLeft?.let { "$it\u00D7" },
                )
                Spacer(GlanceModifier.width(6.dp))
                Tile(
                    GlanceModifier.defaultWeight(), DR.drawable.ph_users,
                    ui.density?.let { KrlFmt.densityWord(it) } ?: "Kepadatan \u2013",
                    meter = ui.density,
                )
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        // Footer: the trains after, and the last train tonight.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val after = ui.later.take(2).joinToString(" \u00B7 ") { KrlFmt.clock(it.departAtMillis) }
            Text(if (after.isEmpty()) "Ini yang terakhir" else "Lalu $after", style = style(12), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            Ic(DR.drawable.ph_moon_stars, 13.dp)
            Spacer(GlanceModifier.width(4.dp))
            Text(ui.lastTrain ?: "\u2013", style = style(12, FontWeight.Bold, Ink), maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- parts

/** Rounded track with a white fill. [trackWidth] is the design width of the bucket. */
@Composable
private fun Bar(trackWidth: Dp, fill: Float, height: Dp = 5.dp) {
    Box(GlanceModifier.fillMaxWidth().height(height).background(ImageProvider(R.drawable.krl_track))) {
        Box(
            GlanceModifier
                .width((trackWidth.value * fill.coerceIn(0f, 1f)).dp)
                .height(height)
                .background(ImageProvider(R.drawable.krl_fill)),
        ) {}
    }
}

@Composable
private fun NextRow(context: Context, departAt: Long, now: Long, first: Boolean) {
    val ms = departAt - now
    val fill = (1f - ms.toFloat() / (45 * 60_000f)).coerceIn(0.08f, 1f)
    Row(GlanceModifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
        AndroidRemoteViews(
            KrlRemote.text(context, KrlFmt.clock(departAt), color = if (first) KrlRemote.White else 0xD9FFFFFF.toInt()),
            GlanceModifier.width(46.dp).height(20.dp),
        )
        Spacer(GlanceModifier.width(6.dp))
        Box(GlanceModifier.defaultWeight().height(6.dp).background(ImageProvider(R.drawable.krl_track))) {
            Box(
                GlanceModifier
                    .width((32f * fill).dp)
                    .height(6.dp)
                    .background(ImageProvider(if (first) R.drawable.krl_fill else R.drawable.krl_fill_dim)),
            ) {}
        }
        Spacer(GlanceModifier.width(6.dp))
        Text(
            KrlFmt.minutesShort(ms),
            style = style(12, align = TextAlign.End),
            maxLines = 1,
            modifier = GlanceModifier.width(30.dp),
        )
    }
}

@Composable
private fun Chip(modifier: GlanceModifier, icon: Int, text: String) {
    val context = LocalContext.current
    Row(
        modifier = modifier.fillMaxHeight().background(ImageProvider(R.drawable.krl_box_sm)).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, 13.dp)
        Spacer(GlanceModifier.width(4.dp))
        AndroidRemoteViews(KrlRemote.text(context, text), GlanceModifier.defaultWeight().height(16.dp))
    }
}

@Composable
private fun Tile(modifier: GlanceModifier, icon: Int, text: String, extra: String? = null, meter: Int? = null) {
    val context = LocalContext.current
    Row(
        modifier = modifier.fillMaxHeight().background(ImageProvider(R.drawable.krl_box)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, 16.dp)
        Spacer(GlanceModifier.width(7.dp))
        AndroidRemoteViews(KrlRemote.text(context, text), GlanceModifier.defaultWeight().height(18.dp))
        if (extra != null) {
            Spacer(GlanceModifier.width(4.dp))
            Text(extra, style = style(12, FontWeight.Bold, Ink2), maxLines = 1)
        }
        if (meter != null) {
            Spacer(GlanceModifier.width(6.dp))
            Meter(meter)
        }
    }
}

/** Four rising bars, lit up to [level] (0..3). */
@Composable
private fun Meter(level: Int) {
    Row(verticalAlignment = Alignment.Bottom) {
        for (i in 0..3) {
            if (i > 0) Spacer(GlanceModifier.width(2.dp))
            Box(
                GlanceModifier
                    .width(4.dp)
                    .height((6 + i * 3).dp)
                    .background(ImageProvider(if (i <= level) R.drawable.krl_meter_on else R.drawable.krl_meter_off)),
            ) {}
        }
    }
}

/**
 * Stops as dots joined by a track; the train badge sits on a stop or in the middle of the segment it is on.
 * At most 5 stops (9 children), inside Glance's 10-children limit.
 */
@Composable
private fun LineDiagram(ui: KrlUi) {
    val nodes = ui.nodes
    val p = ui.trainPos.coerceIn(0f, (nodes.size - 1).toFloat())
    val base = floor(p).toInt()
    val frac = p - base
    val badgeNode: Int? = when {
        frac < 0.15f -> base
        frac > 0.85f -> base + 1
        else -> null
    }
    val badgeSegment: Int? = if (badgeNode == null) base else null
    Row(GlanceModifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        nodes.forEachIndexed { i, _ ->
            if (badgeNode == i) {
                Badge()
            } else {
                Image(
                    provider = ImageProvider(if (i <= p + 0.15f) R.drawable.krl_dot_on else R.drawable.krl_dot_off),
                    contentDescription = null,
                    modifier = GlanceModifier.size(12.dp),
                )
            }
            if (i < nodes.size - 1) {
                val passed = p >= i + 0.85f
                Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(
                        GlanceModifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(ImageProvider(if (passed) R.drawable.krl_fill else R.drawable.krl_track)),
                    ) {}
                    if (badgeSegment == i) Badge()
                }
            }
        }
    }
}

@Composable
private fun Badge() {
    Box(
        modifier = GlanceModifier.size(26.dp).background(ImageProvider(R.drawable.krl_badge)),
        contentAlignment = Alignment.Center,
    ) { Ic(DR.drawable.ph_train, 14.dp, KrlBlue) }
}
