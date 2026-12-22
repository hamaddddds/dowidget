package app.dowidget.widgets.krl

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.dowidget.data.DoData
import app.dowidget.data.DoSync
import app.dowidget.data.Route
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoTheme
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.widgets.WidgetSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.dowidget.design.R as DR

/*
 * Compose copy of the KRL widget for the app's live previews. Same layout and numbers as the Glance widget
 * (system sans like the home screen, KRL blue ground), plus motion: the countdown ticks every second with
 * the minutes rolling, bars and the train badge glide on springs, the swap button spins and really flips
 * the route. Everything falls back to a short fade or no motion with DoTheme.motion.reduce.
 * Text is sized in dp, like a picture of the widget, so it never overflows the fixed preview box.
 */

private val PInk = Color.White
private val PInk2 = Color(0xC7FFFFFF)
private val PBox = Color(0x29FFFFFF)
private val PTrack = Color(0x3DFFFFFF)
private val PGround = Brush.verticalGradient(listOf(Color(0xFF0E83CC), Palette.Krl, Palette.KrlDeep))

@Composable
private fun Dp.asSp(): TextUnit = with(LocalDensity.current) { this@asSp.toSp() }

@Composable
private fun PText(
    text: String,
    size: Dp,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Medium,
    color: Color = PInk2,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            fontSize = size.asSp(),
            lineHeight = (size * 1.2f).asSp(),
            fontWeight = weight,
            color = color,
            textAlign = align,
            letterSpacing = if (weight == FontWeight.Bold) (-0.02).em else 0.em,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun KrlPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val reduce = DoTheme.motion.reduce
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L - System.currentTimeMillis() % 1_000L)
            now = System.currentTimeMillis()
        }
    }

    // Optimistic flip: names swap at once, the real data follows when the refreshed snapshot arrives.
    var flipped by remember(snapshot.route) { mutableStateOf(false) }
    var spins by remember { mutableIntStateOf(0) }
    val shown = if (flipped) snapshot.copy(route = Route(from = snapshot.route.to, to = snapshot.route.from)) else snapshot
    val ui = krlUi(shown, now)
    val onSwap: () -> Unit = {
        flipped = !flipped
        spins++
        scope.launch {
            try {
                val stores = DoData.get(context).stores
                stores.setRoute(Route(from = snapshot.route.to, to = snapshot.route.from))
                DoSync.refreshNow(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Data layer not ready (first launch): the preview still shows the flip.
            }
        }
    }

    Box(
        Modifier
            .size(size.widthDp.dp, size.heightDp.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PGround),
    ) {
        when (size) {
            WidgetSize.S1x1 -> P1x1(ui)
            WidgetSize.S2x1 -> P2x1(ui)
            WidgetSize.S2x2 -> P2x2(ui, reduce)
            WidgetSize.S4x1 -> P4x1(ui, reduce)
            WidgetSize.S4x2 -> P4x2(ui, now, reduce)
            WidgetSize.S4x4 -> P4x4(ui, reduce, spins, onSwap)
        }
    }
}

// ---------------------------------------------------------------- sizes

@Composable
private fun P1x1(ui: KrlUi) {
    Column(Modifier.fillMaxSize().padding(9.dp)) {
        PhIcon(DR.drawable.ph_train, null, tint = PInk, size = 16.dp)
        Spacer(Modifier.weight(1f))
        PText(ui.toCode, 20.dp, weight = FontWeight.Bold, color = PInk)
    }
}

@Composable
private fun P2x1(ui: KrlUi) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 7.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PhIcon(DR.drawable.ph_train, null, tint = PInk, size = 13.dp)
            Spacer(Modifier.width(5.dp))
            PText("ke", 11.dp)
        }
        PText(ui.toName, 22.dp, weight = FontWeight.Bold, color = PInk)
    }
}

@Composable
private fun P2x2(ui: KrlUi, reduce: Boolean) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        NameRow(ui)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) { Hero(ui, 36.dp, reduce) }
        Spacer(Modifier.height(6.dp))
        PBar(ui.fill, reduce)
        Spacer(Modifier.height(7.dp))
        PText(ui.caption, 12.dp)
    }
}

@Composable
private fun P4x1(ui: KrlUi, reduce: Boolean) {
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(PBox), contentAlignment = Alignment.Center) {
            PhIcon(DR.drawable.ph_train, null, tint = PInk, size = 20.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            PText(ui.toName, 19.dp, weight = FontWeight.Bold, color = PInk)
            PText(ui.caption, 12.dp)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(100.dp), contentAlignment = Alignment.CenterEnd) { Hero(ui, 34.dp, reduce) }
    }
}

@Composable
private fun P4x2(ui: KrlUi, now: Long, reduce: Boolean) {
    Row(Modifier.fillMaxSize().padding(16.dp)) {
        Column(Modifier.width(112.dp).fillMaxHeight()) {
            NameRow(ui)
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) { Hero(ui, 36.dp, reduce) }
            Spacer(Modifier.height(4.dp))
            PText(ui.caption, 12.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (ui.later.isEmpty()) {
                PText(if (ui.mode == KrlMode.NoData) "Belum ada jadwal" else "Ini yang terakhir", 13.dp)
            } else {
                ui.later.forEachIndexed { i, d ->
                    if (i > 0) Spacer(Modifier.height(4.dp))
                    val ms = d.departAtMillis - now
                    val fill = (1f - ms.toFloat() / (45 * 60_000f)).coerceIn(0.08f, 1f)
                    Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        PText(KrlFmt.clock(d.departAtMillis), 14.dp, Modifier.width(46.dp), FontWeight.Bold, if (i == 0) PInk else Color(0xD9FFFFFF))
                        Spacer(Modifier.width(6.dp))
                        PBar(fill, reduce, height = 6.dp, color = if (i == 0) PInk else Color(0x8CFFFFFF), modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        PText(KrlFmt.minutesShort(ms), 12.dp, Modifier.width(30.dp), align = TextAlign.End)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().height(26.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PChip(DR.drawable.ph_train_simple, ui.carShort)
                PChip(DR.drawable.ph_credit_card, ui.tripsLeft?.let { "$it\u00D7 lagi" } ?: "Cek KMT")
            }
        }
    }
}

@Composable
private fun P4x4(ui: KrlUi, reduce: Boolean, spins: Int, onSwap: () -> Unit) {
    val rotation by animateFloatAsState(
        targetValue = spins * 180f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "swap",
    )
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            PhIcon(DR.drawable.ph_train, null, tint = PInk, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            PText(ui.greeting, 13.dp, Modifier.weight(1f))
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Tukar arah",
                        onClick = onSwap,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PhIcon(DR.drawable.ph_arrows_left_right, "Tukar arah", Modifier.rotate(rotation), tint = PInk, size = 16.dp)
            }
        }
        Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.width(150.dp).fillMaxHeight(), contentAlignment = Alignment.BottomStart) { Hero(ui, 44.dp, reduce) }
            Spacer(Modifier.weight(1f))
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
                PText(top, 20.dp, weight = FontWeight.Bold, color = PInk, align = TextAlign.End)
                PText(bottom, 12.dp, align = TextAlign.End)
            }
        }
        Spacer(Modifier.height(8.dp))
        PLine(ui, reduce)
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth()) {
            PText(ui.nodes.first().name, 11.dp, Modifier.weight(1f))
            PText(ui.nodes.last().name, 11.dp, Modifier.weight(1f), align = TextAlign.End)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PTile(DR.drawable.ph_train_simple, ui.carText)
            PTile(DR.drawable.ph_ticket, ui.fare?.let { KrlFmt.rupiah(it) } ?: "Tarif \u2013")
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PTile(DR.drawable.ph_credit_card, ui.balance?.let { KrlFmt.rupiah(it) } ?: "Scan KMT", extra = ui.tripsLeft?.let { "$it\u00D7" })
            PTile(DR.drawable.ph_users, ui.density?.let { KrlFmt.densityWord(it) } ?: "Kepadatan \u2013", meter = ui.density, reduce = reduce)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val after = ui.later.take(2).joinToString(" \u00B7 ") { KrlFmt.clock(it.departAtMillis) }
            PText(if (after.isEmpty()) "Ini yang terakhir" else "Lalu $after", 12.dp, Modifier.weight(1f))
            PhIcon(DR.drawable.ph_moon_stars, null, tint = PInk, size = 13.dp)
            Spacer(Modifier.width(4.dp))
            PText(ui.lastTrain ?: "\u2013", 12.dp, weight = FontWeight.Bold, color = PInk)
        }
    }
}

// ---------------------------------------------------------------- parts

@Composable
private fun NameRow(ui: KrlUi) {
    Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
        PhIcon(DR.drawable.ph_train, null, tint = PInk, size = 15.dp)
        Spacer(Modifier.width(6.dp))
        PText(ui.toName, 18.dp, weight = FontWeight.Bold, color = PInk)
    }
}

/** The big number. Countdown: minutes roll (slide) when they change, seconds tick in place, like the home screen. */
@Composable
private fun Hero(ui: KrlUi, size: Dp, reduce: Boolean) {
    if (ui.mode != KrlMode.Countdown) {
        PText(ui.heroText, size, weight = FontWeight.Bold, color = PInk)
        return
    }
    val text = KrlFmt.chrono(ui.msLeft)
    val cut = text.lastIndexOf(':')
    val head = if (cut > 0) text.substring(0, cut) else text
    val tail = if (cut > 0) text.substring(cut) else ""
    Row(verticalAlignment = Alignment.Bottom) {
        AnimatedContent(
            targetState = head,
            transitionSpec = {
                if (reduce) fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                else (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { -it } + fadeIn(tween(150))) togetherWith
                    (slideOutVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it } + fadeOut(tween(150)))
            },
            label = "minutes",
        ) { h -> PText(h, size, weight = FontWeight.Bold, color = PInk) }
        PText(tail, size, weight = FontWeight.Bold, color = PInk)
    }
}

@Composable
private fun PBar(
    fill: Float,
    reduce: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    height: Dp = 5.dp,
    color: Color = PInk,
) {
    val f by animateFloatAsState(
        targetValue = fill.coerceIn(0f, 1f),
        animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.9f, stiffness = 200f),
        label = "bar",
    )
    Box(modifier.height(height).clip(RoundedCornerShape(height / 2)).background(PTrack)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(RoundedCornerShape(height / 2)).background(color))
    }
}

@Composable
private fun RowScope.PChip(icon: Int, text: String) {
    Row(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(PBox).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhIcon(icon, null, tint = PInk, size = 13.dp)
        Spacer(Modifier.width(4.dp))
        PText(text, 12.dp, weight = FontWeight.Bold, color = PInk)
    }
}

@Composable
private fun RowScope.PTile(icon: Int, text: String, extra: String? = null, meter: Int? = null, reduce: Boolean = false) {
    Row(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(PBox).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhIcon(icon, null, tint = PInk, size = 16.dp)
        Spacer(Modifier.width(7.dp))
        PText(text, 14.dp, Modifier.weight(1f), FontWeight.Bold, PInk)
        if (extra != null) {
            Spacer(Modifier.width(4.dp))
            PText(extra, 12.dp, weight = FontWeight.Bold)
        }
        if (meter != null) {
            Spacer(Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 0..3) {
                    val on by animateFloatAsState(
                        targetValue = if (i <= meter) 1f else 0f,
                        animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.7f, stiffness = 400f),
                        label = "meter",
                    )
                    Box(
                        Modifier
                            .width(4.dp)
                            .height((6 + i * 3).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.3f + 0.7f * on)),
                    )
                }
            }
        }
    }
}

/** Line diagram: track, stops, and the train badge gliding to its timetable position. */
@Composable
private fun PLine(ui: KrlUi, reduce: Boolean) {
    val n = ui.nodes.size
    val target = ui.trainPos.coerceIn(0f, (n - 1).toFloat())
    val pos by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.85f, stiffness = 120f),
        label = "train",
    )
    BoxWithConstraints(Modifier.fillMaxWidth().height(26.dp)) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val dot = with(density) { 12.dp.toPx() }
        val track = with(density) { 4.dp.toPx() }
        val ring = with(density) { 3.dp.toPx() }
        val step = if (n > 1) (wPx - dot) / (n - 1) else 0f
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val xFor = { i: Float -> dot / 2f + i * step }
            drawRoundRect(
                color = PTrack,
                topLeft = Offset(xFor(0f), cy - track / 2f),
                size = Size(xFor((n - 1).toFloat()) - xFor(0f), track),
                cornerRadius = CornerRadius(track / 2f),
            )
            drawRoundRect(
                color = PInk,
                topLeft = Offset(xFor(0f), cy - track / 2f),
                size = Size(xFor(pos) - xFor(0f), track),
                cornerRadius = CornerRadius(track / 2f),
            )
            for (i in 0 until n) {
                val c = Offset(xFor(i.toFloat()), cy)
                if (i <= pos + 0.15f) {
                    drawCircle(PInk, radius = dot / 2f, center = c)
                } else {
                    drawCircle(Color(0xFF0A6DAD), radius = dot / 2f, center = c)
                    drawCircle(Color(0x80FFFFFF), radius = dot / 2f - ring / 2f, center = c, style = Stroke(width = ring))
                }
            }
        }
        val badgeX = with(density) { (dot / 2f + pos * step).toDp() } - 13.dp
        Box(
            Modifier
                .offset(x = badgeX)
                .size(26.dp)
                .clip(CircleShape)
                .background(PInk),
            contentAlignment = Alignment.Center,
        ) { PhIcon(DR.drawable.ph_train, null, tint = Palette.Krl, size = 14.dp) }
    }
}
