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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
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
import kotlin.math.max
import kotlin.math.min
import app.dowidget.design.R as DR

/*
 * Compose copy of the KRL widget for the app's live previews. Mirrors the Glance layouts in KrlWidget.kt
 * (A2's round-2 spec: header / hero band / footer, 4x2 = two equal columns with the departures box, designed
 * NO-DATA / STALE / DONE states) at the bucket size the app shows (root = size.widthDp x size.heightDp).
 *
 * Cheap by design (opening a widget card used to lag):
 *  - one 1 s clock per preview, but only the countdown Text reads it; the model (krlUi) is recomputed once a
 *    minute or when a train leaves, never per second;
 *  - animated values are read in the draw phase (drawBehind / graphicsLayer), not in composition;
 *  - text styles, shapes and the ground brush are allocated once, not per frame;
 *  - no DataStore / flow reads; everything comes from [WidgetSnapshot]. Taps (swap, refresh) write in a coroutine.
 * Text is sized in dp, like a picture of the widget, so it never overflows the fixed preview box.
 */

private val PInk = Color.White
private val PInk2 = Color(0xC7FFFFFF)
private val PBoxColor = Color(0x29FFFFFF)
private val PCircle = Color(0x33FFFFFF)
private val PTrack = Color(0x3DFFFFFF)
private val PFillDim = Color(0x8CFFFFFF)
private val PLineDim = Color(0x59FFFFFF)
private val PDotOff = Color(0xFF0A6DAD)
private val PDotRing = Color(0x80FFFFFF)
private val PGround = Brush.verticalGradient(listOf(Color(0xFF0E83CC), Palette.Krl, Palette.KrlDeep))
private val Shape22 = RoundedCornerShape(22.dp)
private val Shape14 = RoundedCornerShape(14.dp)
private val Shape10 = RoundedCornerShape(10.dp)

/** The preview's room and every size derived from it; same formulas as KrlBox in KrlWidget.kt. */
@Stable
private class KrlPreviewRoom(val bucket: WidgetSize, density: Density) {
    private val compact = bucket == WidgetSize.S1x1 || bucket == WidgetSize.S2x1 || bucket == WidgetSize.S4x1
    val w: Float = bucket.widthDp.toFloat()
    val h: Float = bucket.heightDp.toFloat()
    val pad: Float = if (compact) 12f else 16f
    val innerW: Float = max(0f, w - 2 * pad)
    val innerH: Float = max(0f, h - 2 * pad)
    val smallDp: Float = if (innerH < 44f) 11f else 12f
    val heroDp: Float = (h * 0.28f).coerceIn(28f, 64f)
    val heroBox: Float = heroDp * 1.18f
    val titleBox: Float = if (innerH < 44f) 17f else 22f

    private val toSp = { dp: Float -> with(density) { dp.dp.toSp() } }

    /** SMALL role: 12 (11) dp medium, secondary ink by default. */
    val small = TextStyle(fontSize = toSp(smallDp), lineHeight = toSp(smallDp * 1.25f), fontWeight = FontWeight.Medium, color = PInk2)
    val smallBold = small.copy(fontWeight = FontWeight.Bold, color = PInk)
    val words = TextStyle(fontSize = toSp(15f), lineHeight = toSp(19f), fontWeight = FontWeight.Bold, color = PInk, textAlign = TextAlign.Center)

    /** Bold tabular text that fills a box [boxH] tall and never runs past [boxW] (like the widget's auto-size TextView). */
    fun fit(text: String, boxW: Float, boxH: Float, color: Color = PInk, align: TextAlign = TextAlign.Start): TextStyle {
        val byH = boxH / 1.18f
        val byW = boxW / (max(text.length, 1) * 0.6f)
        val dp = max(8f, min(byH, byW))
        return TextStyle(
            fontSize = toSp(dp),
            lineHeight = toSp(dp * 1.15f),
            fontWeight = FontWeight.Bold,
            color = color,
            textAlign = align,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum",
        )
    }
}

@Composable
private fun T(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1) {
    BasicText(text = text, modifier = modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, softWrap = maxLines > 1)
}

/** Wall clock that ticks once a second while this preview is composed. Only readers of the State recompose. */
@Composable
private fun rememberSecondClock(): State<Long> {
    val clock = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(clock) {
        while (true) {
            delay(1_000L - System.currentTimeMillis() % 1_000L)
            clock.longValue = System.currentTimeMillis()
        }
    }
    return clock
}

/** Model + the "now" it was computed at. */
private class KrlPreviewFrame(val ui: KrlUi, val now: Long)

@Composable
fun KrlPreview(size: WidgetSize, snapshot: WidgetSnapshot, dark: Boolean) {
    val reduce = DoTheme.motion.reduce
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val room = remember(size, density) { KrlPreviewRoom(size, density) }
    val clock = rememberSecondClock()

    // Optimistic flip: names swap at once, the real data follows when the refreshed snapshot arrives.
    var flipped by remember(snapshot.route) { mutableStateOf(false) }
    var spins by remember { mutableIntStateOf(0) }
    val shown = remember(snapshot, flipped) {
        if (flipped) snapshot.copy(route = Route(from = snapshot.route.to, to = snapshot.route.from)) else snapshot
    }
    // Recompute the model only when the minute changes or a train leaves (not every second).
    val tickKey by remember(shown) {
        derivedStateOf {
            val now = clock.value
            (now / 60_000L) * 8L + shown.departures.count { it.departAtMillis <= now }
        }
    }
    val frame = remember(shown, tickKey) {
        val now = System.currentTimeMillis()
        KrlPreviewFrame(krlUi(shown, now), now)
    }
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
    val onRefresh: () -> Unit = {
        scope.launch {
            try {
                DoSync.refreshNow(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Data layer not ready.
            }
        }
    }

    Box(
        Modifier
            .size(size.widthDp.dp, size.heightDp.dp)
            .clip(Shape22)
            .background(PGround)
            .padding(room.pad.dp),
    ) {
        val ui = frame.ui
        val screen = previewScreen(ui)
        if (screen != KrlPreviewScreen.Train) {
            PState(screen, ui, room, onRefresh)
        } else {
            when (size) {
                WidgetSize.S1x1 -> P1x1(ui, room)
                WidgetSize.S2x1 -> P2x1(ui, room)
                WidgetSize.S2x2 -> P2x2(ui, clock, room, reduce)
                WidgetSize.S4x1 -> P4x1(ui, clock, room, reduce)
                WidgetSize.S4x2 -> P4x2(frame, clock, room, reduce)
                WidgetSize.S4x4 -> P4x4(frame, clock, room, reduce, spins, onSwap)
            }
        }
    }
}

// ---------------------------------------------------------------- shared rules (same as KrlWidget.kt)

private enum class KrlPreviewScreen { Train, NoData, Stale, Done }

private fun previewScreen(ui: KrlUi): KrlPreviewScreen = when {
    ui.next != null -> KrlPreviewScreen.Train
    ui.stale -> KrlPreviewScreen.Stale
    ui.mode == KrlMode.Done -> KrlPreviewScreen.Done
    else -> KrlPreviewScreen.NoData
}

/** "7 mnt", "1j 5m" past an hour. Never negative. */
private fun minutesText(ms: Long): String {
    val m = KrlFmt.minutesLeft(ms)
    return if (m < 60) "$m mnt" else "${m / 60}j ${m % 60}m"
}

private fun isLast(ui: KrlUi): Boolean =
    ui.next != null && ui.later.isEmpty() && (ui.lastTrain == null || ui.lastTrain == ui.time)

/** Line under a live countdown: the departure clock; under a static clock hero: how long ("1j 5m" / "Besok"). */
private fun secondary(ui: KrlUi): String = when {
    KrlRemote.isLive(ui) -> ui.time
    ui.mode == KrlMode.Later -> ui.laterDayWord
    else -> minutesText(ui.msLeft)
}

// ---------------------------------------------------------------- parts

@Composable
private fun Ic(res: Int, size: Dp, tint: Color = PInk, modifier: Modifier = Modifier) {
    PhIcon(res, null, modifier, tint = tint, size = size)
}

/** Auto-fit bold text in a box: [modifier] sets the box, [boxW]/[boxH] are its size in dp. */
@Composable
private fun Fit(text: String, room: KrlPreviewRoom, boxW: Float, boxH: Float, modifier: Modifier, color: Color = PInk, align: TextAlign = TextAlign.Start) {
    val style = remember(room, text, boxW, boxH, color, align) { room.fit(text, boxW, boxH, color, align) }
    Box(modifier, contentAlignment = Alignment.CenterStart) { T(text, style, Modifier.fillMaxWidth()) }
}

/**
 * The hero: live countdown "MM:SS" (only this Text reads the 1 s clock; the minutes roll on change) or the
 * static departure clock / "Habis". Fills a [boxH] tall box, shrinks to [boxW].
 */
@Composable
private fun Hero(ui: KrlUi, clock: State<Long>, room: KrlPreviewRoom, boxW: Float, boxH: Float, align: TextAlign, reduce: Boolean, modifier: Modifier) {
    val next = ui.next
    val boxAlign = when (align) {
        TextAlign.Center -> Alignment.Center
        TextAlign.End -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }
    if (!KrlRemote.isLive(ui) || next == null) {
        val text = KrlRemote.staticHero(ui)
        val style = remember(room, text, boxW, boxH) { room.fit(text, boxW, boxH) }
        Box(modifier, contentAlignment = boxAlign) { T(text, style) }
        return
    }
    // Style sized once for "MM:SS" (5 tabular characters).
    val style = remember(room, boxW, boxH) { room.fit("00:00", boxW, boxH) }
    Box(modifier, contentAlignment = boxAlign) {
        val text = KrlFmt.chrono((next.departAtMillis - clock.value).coerceAtLeast(0L))
        val cut = text.lastIndexOf(':')
        val head = if (cut > 0) text.substring(0, cut) else text
        val tail = if (cut > 0) text.substring(cut) else ""
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedContent(
                targetState = head,
                transitionSpec = {
                    if (reduce) {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                    } else {
                        (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { -it } + fadeIn(tween(150))) togetherWith
                            (slideOutVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it } + fadeOut(tween(150)))
                    }
                },
                label = "minutes",
            ) { h -> T(h, style) }
            T(tail, style)
        }
    }
}

/** Rounded track with a fill; the animated fill is read in the draw phase only. */
@Composable
private fun PBar(fill: Float, reduce: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 5.dp, color: Color = PInk) {
    val f = animateFloatAsState(
        targetValue = fill.coerceIn(0f, 1f),
        animationSpec = if (reduce) tween(150) else spring(dampingRatio = 0.9f, stiffness = 200f),
        label = "bar",
    )
    Box(
        modifier
            .height(height)
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(PTrack, cornerRadius = r)
                val fw = max(size.height, size.width * f.value)
                drawRoundRect(color, size = Size(fw, size.height), cornerRadius = r)
            },
    )
}

/** A pill: solid white with blue text for an action, translucent with white text for info. */
@Composable
private fun Pill(text: String, solid: Boolean, room: KrlPreviewRoom, onClick: (() -> Unit)?) {
    var m = Modifier
        .height(28.dp)
        .clip(CircleShape)
        .background(if (solid) PInk else PBoxColor)
    if (onClick != null) {
        m = m.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
    }
    Box(m.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        T(text, room.smallBold.copy(color = if (solid) Palette.Krl else PInk))
    }
}

@Composable
private fun RowScope.FooterEnd(ui: KrlUi, room: KrlPreviewRoom) {
    if (isLast(ui)) {
        Ic(DR.drawable.ph_moon_stars, 12.dp, PInk2)
        Spacer(Modifier.width(4.dp))
        T("Terakhir", room.small)
    } else {
        val end = ui.platformShort.ifEmpty { ui.car?.let { "Gbg $it" } ?: "" }
        if (end.isNotEmpty()) T(end, room.small.copy(textAlign = TextAlign.End))
    }
}

@Composable
private fun Header(ui: KrlUi, room: KrlPreviewRoom, iconSize: Dp = 14.dp) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Ic(DR.drawable.ph_train, iconSize)
        Spacer(Modifier.width(6.dp))
        Fit(ui.toName, room, room.innerW, room.titleBox, Modifier.weight(1f).height(room.titleBox.dp))
    }
}

// ---------------------------------------------------------------- states (no train to show)

@Composable
private fun PState(screen: KrlPreviewScreen, ui: KrlUi, room: KrlPreviewRoom, onRefresh: () -> Unit) {
    val icon: Int
    val word: String
    val words: String
    val chip: String?
    when (screen) {
        KrlPreviewScreen.Stale -> { icon = DR.drawable.ph_arrows_clockwise; word = "Update"; words = "Jadwal perlu update"; chip = "Perbarui" }
        KrlPreviewScreen.Done -> { icon = DR.drawable.ph_moon_stars; word = "Habis"; words = "Kereta habis"; chip = ui.firstTomorrowTime?.let { "Besok $it" } }
        else -> { icon = DR.drawable.ph_train; word = "Buka"; words = "Belum ada jadwal"; chip = "Buka app" }
    }
    val action: (() -> Unit)? = if (screen == KrlPreviewScreen.Stale) onRefresh else null
    val solid = screen != KrlPreviewScreen.Done
    when (room.bucket) {
        WidgetSize.S1x1 -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Ic(icon, if (room.innerH < 44f) 18.dp else 24.dp)
            Spacer(Modifier.height(4.dp))
            T(word, room.smallBold.copy(textAlign = TextAlign.Center))
        }
        WidgetSize.S2x1, WidgetSize.S4x1, WidgetSize.S4x2 -> {
            val circle = (room.innerH * 0.62f).coerceIn(30f, 52f)
            val chipUnder = chip != null && room.bucket != WidgetSize.S2x1 && room.innerH >= 64f
            val chipBeside = chip != null && room.bucket == WidgetSize.S4x1 && !chipUnder
            Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.size(circle.dp).clip(CircleShape).background(PCircle), contentAlignment = Alignment.Center) {
                    Ic(icon, (circle * 0.5f).dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.Center) {
                    T(words, room.words.copy(textAlign = TextAlign.Start), maxLines = if (room.bucket == WidgetSize.S2x1) 2 else 1)
                    if (chipUnder && chip != null) {
                        Spacer(Modifier.height(8.dp))
                        Pill(chip, solid, room, action)
                    }
                }
                if (chipBeside && chip != null) {
                    Spacer(Modifier.width(12.dp))
                    Pill(chip, solid, room, action)
                }
            }
        }
        else -> {
            val tight = room.innerH < 110f
            val circle = (room.innerH * 0.3f).coerceIn(32f, 60f)
            val gap = if (tight) 6.dp else 10.dp
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(circle.dp).clip(CircleShape).background(PCircle), contentAlignment = Alignment.Center) {
                    Ic(icon, (circle * 0.5f).dp)
                }
                Spacer(Modifier.height(gap))
                T(words, room.words, maxLines = 2)
                if (chip != null) {
                    Spacer(Modifier.height(gap))
                    Pill(chip, solid, room, action)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- sizes (one train to show)

/** 1x1: destination code over the minutes, one centred column. */
@Composable
private fun P1x1(ui: KrlUi, room: KrlPreviewRoom) {
    val codeH = (room.innerH * 0.46f).coerceIn(16f, 34f)
    val sub = if (KrlRemote.isLive(ui)) minutesText(ui.msLeft) else ui.time
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Fit(ui.toCode, room, room.innerW, codeH, Modifier.fillMaxWidth().height(codeH.dp), align = TextAlign.Center)
        Spacer(Modifier.height(2.dp))
        T(sub, room.small.copy(textAlign = TextAlign.Center))
    }
}

/** 2x1: two equal halves: destination + "P2 · 7 mnt" | departure clock as hero. */
@Composable
private fun P2x1(ui: KrlUi, room: KrlPreviewRoom) {
    val heroH = (room.innerH * 0.85f).coerceIn(22f, 52f)
    val half = (room.innerW - 10f) / 2f
    val caption = listOf(
        if (isLast(ui)) "Terakhir" else ui.platformShort,
        if (ui.mode == KrlMode.Later) ui.laterDayWord else minutesText(ui.msLeft),
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Fit(ui.toName, room, half, room.titleBox, Modifier.fillMaxWidth().height(room.titleBox.dp))
            Spacer(Modifier.height(2.dp))
            T(caption, room.small)
        }
        Spacer(Modifier.width(10.dp))
        Fit(ui.time, room, half, heroH, Modifier.weight(1f).height(heroH.dp), align = TextAlign.End)
    }
}

/** The 2x2 column (also the left half of 4x2): header, hero band, bar, time/platform footer. */
@Composable
private fun ColumnScope.TrainColumn(ui: KrlUi, clock: State<Long>, room: KrlPreviewRoom, colW: Float, reduce: Boolean) {
    Header(ui, room)
    Hero(ui, clock, room, colW, room.heroBox, TextAlign.Center, reduce, Modifier.fillMaxWidth().weight(1f))
    PBar(ui.fill, reduce)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(secondary(ui), room.smallBold, Modifier.weight(1f))
        FooterEnd(ui, room)
    }
}

@Composable
private fun P2x2(ui: KrlUi, clock: State<Long>, room: KrlPreviewRoom, reduce: Boolean) {
    Column(Modifier.fillMaxSize()) { TrainColumn(ui, clock, room, room.innerW, reduce) }
}

/** 4x1: icon box, destination over "12.27 · P2", hero at the end (~1/3 of the width). */
@Composable
private fun P4x1(ui: KrlUi, clock: State<Long>, room: KrlPreviewRoom, reduce: Boolean) {
    val iconBox = room.innerH.coerceIn(28f, 40f)
    val heroW = room.innerW * 0.34f
    val heroH = (room.innerH * 0.9f).coerceIn(26f, 54f)
    val caption = listOf(secondary(ui), if (isLast(ui)) "Terakhir" else ui.platformShort)
        .filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(iconBox.dp).clip(Shape10).background(PBoxColor), contentAlignment = Alignment.Center) {
            Ic(DR.drawable.ph_train, (iconBox * 0.55f).dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Fit(ui.toName, room, room.innerW - iconBox - heroW - 22f, room.titleBox, Modifier.fillMaxWidth().height(room.titleBox.dp))
            Spacer(Modifier.height(2.dp))
            T(caption, room.small)
        }
        Spacer(Modifier.width(12.dp))
        Hero(ui, clock, room, heroW, heroH, TextAlign.End, reduce, Modifier.width(heroW.dp).height(heroH.dp))
    }
}

/** 4x2: two equal full-height columns: the 2x2 | the trains after it in a filled box. */
@Composable
private fun P4x2(frame: KrlPreviewFrame, clock: State<Long>, room: KrlPreviewRoom, reduce: Boolean) {
    val gap = 12f
    val colW = max(0f, (room.innerW - gap) / 2f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) { TrainColumn(frame.ui, clock, room, colW, reduce) }
        Spacer(Modifier.width(gap.dp))
        Departures(frame, room, colW, room.innerH, lastRow = false, reduce = reduce, modifier = Modifier.weight(1f).fillMaxHeight())
    }
}

/** 4x4: header + swap, hero row, stop diagram | departures, fare and KMT chips. */
@Composable
private fun P4x4(frame: KrlPreviewFrame, clock: State<Long>, room: KrlPreviewRoom, reduce: Boolean, spins: Int, onSwap: () -> Unit) {
    val ui = frame.ui
    val headerH = 28f
    val heroH = min(room.heroBox, room.innerH * 0.26f)
    val chipH = 30f
    val midH = max(0f, room.innerH - headerH - 8f - heroH - 10f - 10f - chipH)
    val gap = 12f
    val colW = max(0f, (room.innerW - gap) / 2f)
    val maxStops = (midH / 22f).toInt().coerceIn(2, 5)
    val rightTop = if (KrlRemote.isLive(ui)) ui.time else secondary(ui)
    val rightBottom = listOf(
        if (isLast(ui)) "Terakhir" else ui.platformShort,
        ui.car?.let { c -> "Gerbong $c" + (ui.door?.let { " \u00B7 $it" } ?: "") } ?: "",
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    val chips = remember(ui) {
        buildList<Pair<Int, String>> {
            ui.fare?.let { add(DR.drawable.ph_ticket to KrlFmt.rupiah(it)) }
            val kmt = ui.balance?.let { b -> KrlFmt.rupiah(b) + (ui.tripsLeft?.let { " \u00B7 $it\u00D7" } ?: "") } ?: "Scan KMT"
            add(DR.drawable.ph_credit_card to kmt)
        }
    }
    val rotation = animateFloatAsState(
        targetValue = spins * 180f,
        animationSpec = if (reduce) tween(0) else spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "swap",
    )
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(headerH.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic(DR.drawable.ph_train, 16.dp)
            Spacer(Modifier.width(8.dp))
            Fit(ui.toName, room, room.innerW - 60f, room.titleBox, Modifier.weight(1f).height(room.titleBox.dp))
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(headerH.dp)
                    .clip(CircleShape)
                    .background(PCircle)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Tukar arah",
                        onClick = onSwap,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Ic(DR.drawable.ph_arrows_left_right, 15.dp, modifier = Modifier.graphicsLayer { rotationZ = rotation.value })
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val rightW = room.titleBox * 2.8f
            Hero(ui, clock, room, room.innerW - rightW - 10f, heroH, TextAlign.Start, reduce, Modifier.weight(1f).height(heroH.dp))
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Fit(rightTop, room, rightW, room.titleBox, Modifier.width(rightW.dp).height(room.titleBox.dp), align = TextAlign.End)
                if (rightBottom.isNotEmpty()) T(rightBottom, room.small.copy(textAlign = TextAlign.End))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            StopDiagram(frame, room, maxStops, Modifier.weight(1f).fillMaxHeight())
            Spacer(Modifier.width(gap.dp))
            Departures(frame, room, colW, midH, lastRow = true, reduce = reduce, modifier = Modifier.weight(1f).fillMaxHeight())
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(chipH.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { (icon, text) ->
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(PBoxColor).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ic(icon, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    val w = (room.innerW - 8f) / chips.size - 24f - 20f
                    Fit(text, room, w, 15f, Modifier.weight(1f).height(15.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- departures box + stop diagram

/** The trains after the hero train as rows sharing the box height evenly (mirrors DeparturesBox). */
@Composable
private fun Departures(frame: KrlPreviewFrame, room: KrlPreviewRoom, boxW: Float, boxH: Float, lastRow: Boolean, reduce: Boolean, modifier: Modifier) {
    val ui = frame.ui
    val padH = 12f
    val padV = 6f
    val innerH = max(0f, boxH - 2 * padV)
    val lastClock = ui.later.lastOrNull()?.let { KrlFmt.clock(it.departAtMillis) }
    val showLast = lastRow && ui.lastTrain != null && ui.later.isNotEmpty() && ui.lastTrain != lastClock
    val slots = if (innerH >= 3 * 28f + (if (showLast) 28f else 0f)) 3 else 2
    val rows = ui.later.take(slots)
    Column(
        modifier.clip(Shape14).background(PBoxColor).padding(horizontal = padH.dp, vertical = padV.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (rows.isEmpty()) {
            Ic(DR.drawable.ph_moon_stars, 18.dp)
            Spacer(Modifier.height(6.dp))
            T("Ini yang terakhir", room.smallBold.copy(textAlign = TextAlign.Center), maxLines = 2)
        } else {
            val count = rows.size + if (showLast) 1 else 0
            val rowH = innerH / count
            val timeH = (rowH * 0.5f).coerceIn(15f, 22f)
            val timeW = timeH * 2.7f
            val minW = 34f
            rows.forEachIndexed { i, d ->
                val ms = d.departAtMillis - frame.now
                val fill = (1f - ms.toFloat() / (45 * 60_000f)).coerceIn(0.08f, 1f)
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Fit(
                        KrlFmt.clock(d.departAtMillis), room, timeW, timeH,
                        Modifier.width(timeW.dp).height(timeH.dp),
                        color = if (i == 0) PInk else PInk2,
                    )
                    Spacer(Modifier.width(8.dp))
                    PBar(fill, reduce, Modifier.weight(1f), height = 4.dp, color = if (i == 0) PInk else PFillDim)
                    Spacer(Modifier.width(8.dp))
                    T(KrlFmt.minutesShort(ms), room.small.copy(textAlign = TextAlign.End), Modifier.width(minW.dp))
                }
            }
            if (showLast) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Ic(DR.drawable.ph_moon_stars, 14.dp, PInk2)
                    Spacer(Modifier.width(6.dp))
                    T("Terakhir", room.small, Modifier.weight(1f))
                    T(ui.lastTrain ?: "", room.smallBold.copy(textAlign = TextAlign.End))
                }
            }
        }
    }
}

/** [max] stops of [nodes]: first, last and evenly spaced between (same pick as the widget). */
private fun pickStops(nodes: List<KrlNode>, max: Int): List<KrlNode> {
    if (nodes.size <= max) return nodes
    val n = nodes.size
    return (0 until max).map { i -> nodes[(i * (n - 1) + (max - 1) / 2) / (max - 1)] }.distinct()
}

/** Vertical trip diagram: one row per stop sharing the height, reached part white, train badge at the last reached stop. */
@Composable
private fun StopDiagram(frame: KrlPreviewFrame, room: KrlPreviewRoom, maxStops: Int, modifier: Modifier) {
    val stops = remember(frame, maxStops) { pickStops(frame.ui.nodes, maxStops) }
    val reached = stops.indexOfLast { it.atMillis in 1..frame.now }.coerceAtLeast(0)
    Column(modifier) {
        stops.forEachIndexed { i, s ->
            val end = i == 0 || i == stops.size - 1
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(18.dp)
                        .fillMaxHeight()
                        .drawBehind {
                            val lw = 3.dp.toPx()
                            val x = size.width / 2f - lw / 2f
                            val mid = size.height / 2f
                            if (i > 0) {
                                drawRect(if (i <= reached) PInk else PLineDim, topLeft = androidx.compose.ui.geometry.Offset(x, 0f), size = Size(lw, mid))
                            }
                            if (i < stops.size - 1) {
                                drawRect(if (i < reached) PInk else PLineDim, topLeft = androidx.compose.ui.geometry.Offset(x, mid), size = Size(lw, size.height - mid))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (i == reached) {
                        Box(Modifier.size(18.dp).clip(CircleShape).background(PInk), contentAlignment = Alignment.Center) {
                            Ic(DR.drawable.ph_train, 11.dp, Palette.Krl)
                        }
                    } else {
                        Box(
                            Modifier.size(10.dp).drawBehind {
                                if (i < reached) {
                                    drawCircle(PInk)
                                } else {
                                    drawCircle(PDotOff)
                                    val ring = 2.5.dp.toPx()
                                    drawCircle(PDotRing, radius = size.minDimension / 2f - ring / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = ring))
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                T(s.name, if (end) room.smallBold else room.small, Modifier.weight(1f))
                if (s.atMillis > 0L) T(KrlFmt.clock(s.atMillis), room.small.copy(textAlign = TextAlign.End))
            }
        }
    }
}
