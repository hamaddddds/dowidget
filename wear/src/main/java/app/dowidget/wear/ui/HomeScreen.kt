package app.dowidget.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.R
import kotlinx.coroutines.delay

/** Which part of the home list sits in the middle of the screen at start (renders use this). */
enum class HomeSection { Hero, Trains, Route, Kmt, Naik }

private sealed interface Entry {
    val key: String
    val section: HomeSection

    data object HeroE : Entry { override val key = "hero"; override val section = HomeSection.Hero }
    data object HeaderE : Entry { override val key = "head"; override val section = HomeSection.Trains }
    data class RowE(val row: HomeModel.Row) : Entry {
        override val key = "row_${row.key}"; override val section = HomeSection.Trains
    }
    data object RouteE : Entry { override val key = "route"; override val section = HomeSection.Route }
    data object KmtE : Entry { override val key = "kmt"; override val section = HomeSection.Kmt }
    data object NaikE : Entry { override val key = "naik"; override val section = HomeSection.Naik }
}

private val Tnum = TextStyle(fontFeatureSettings = "tnum")

/**
 * The watch app: one scrolling list. Hero (ring + countdown), next trains, route, KMT, Mode Naik.
 * Pure: everything comes in as parameters ([now] ticks in MainActivity), so a render test can draw it.
 */
@Composable
fun HomeScreen(
    state: WatchState?,
    naik: WatchNaik?,
    now: Long,
    animate: Boolean = true,
    focus: HomeSection = HomeSection.Hero,
    onTryBuzz: () -> Unit = {},
    onStartNaik: () -> Unit = {},
    onStopNaik: () -> Unit = {},
) {
    val startAt = HomeModel.startLabel(state, now)
    val hero = HomeModel.hero(state, now)
    val rows = HomeModel.rows(state, now)
    val route = HomeModel.route(state, now)
    val kmt = HomeModel.kmt(state, now)
    val naikUi = HomeModel.naik(naik, now)

    val entries = buildList<Entry> {
        add(Entry.HeroE)
        if (rows.isNotEmpty()) {
            add(Entry.HeaderE)
            rows.forEach { add(Entry.RowE(it)) }
        }
        if (route != null) add(Entry.RouteE)
        if (kmt != null) add(Entry.KmtE)
        add(Entry.NaikE)
    }
    val start = entries.indexOfFirst { it.section == focus }.coerceAtLeast(0)
    val listState = rememberScalingLazyListState(initialCenterItemIndex = start)

    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 0.dp, bottom = 36.dp),
            autoCentering = AutoCenteringParams(itemIndex = 0),
        ) {
            entries.forEachIndexed { i, e ->
                item(key = e.key) {
                    val m = Modifier.entrance(i, animate)
                    when (e) {
                        Entry.HeroE -> HeroRing(hero, animate, m)
                        Entry.HeaderE -> Text(
                            text = stringResource(R.string.ui_next_header),
                            modifier = m.padding(top = 4.dp),
                            color = WC.Ink3,
                            fontSize = 12.sp,
                        )
                        is Entry.RowE -> TrainRow(e.row, m)
                        Entry.RouteE -> route?.let { RouteCard(it, m) }
                        Entry.KmtE -> kmt?.let { KmtCard(it, m) }
                        Entry.NaikE -> NaikCard(naikUi, onTryBuzz, m, startAt, onStartNaik, onStopNaik)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- hero

/** Gap at 12 o'clock left open for the curved time text. Angles: 0 = 3 o'clock, clockwise. */
private const val RING_GAP = 44f
private const val RING_START = 270f + RING_GAP / 2f
private const val RING_SWEEP = 360f - RING_GAP

@Composable
fun HeroRing(hero: HomeModel.Hero, animate: Boolean, modifier: Modifier = Modifier) {
    val sweepIn = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) sweepIn.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing)) else sweepIn.snapTo(1f)
    }
    val train = hero as? HomeModel.Hero.Train
    val soon = train?.soon == true
    val pulse = if (soon && animate) {
        val t = rememberInfiniteTransition(label = "soon")
        t.animateFloat(
            initialValue = 1f, targetValue = 0.45f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse",
        ).value
    } else 1f
    val progress = train?.progress ?: 0f
    val ringColor = when {
        train == null -> WC.Surface2
        train.last -> WC.Danger
        else -> WC.BlueBright
    }

    Box(modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2f + 3.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val tl = Offset(inset, inset)
            drawArc(
                color = WC.Surface2, startAngle = RING_START, sweepAngle = RING_SWEEP * sweepIn.value,
                useCenter = false, topLeft = tl, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val p = (progress * sweepIn.value).coerceIn(0f, 1f)
            if (p > 0.002f) {
                drawArc(
                    color = ringColor.copy(alpha = pulse), startAngle = RING_START, sweepAngle = RING_SWEEP * p,
                    useCenter = false, topLeft = tl, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        when (hero) {
            is HomeModel.Hero.Train -> HeroTrain(hero)
            is HomeModel.Hero.Done -> HeroMessage(
                icon = R.drawable.ui_train,
                title = stringResource(R.string.ui_done_title),
                sub = stringResource(R.string.ui_done_sub, hero.nickname),
                stale = false,
            )
            is HomeModel.Hero.NoData -> HeroMessage(
                icon = R.drawable.ui_train,
                title = stringResource(if (hero.stale) R.string.ui_stale_title else R.string.ui_nodata_title),
                sub = stringResource(R.string.ui_nodata_sub),
                stale = hero.stale,
            )
        }
    }
}

@Composable
private fun HeroTrain(h: HomeModel.Hero.Train) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (h.stale) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(WC.Warn))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = if (h.last) "${stringResource(R.string.ui_last)} \u00B7 ${h.toName}" else stringResource(R.string.ui_to, h.toName),
                color = if (h.last) WC.Danger else WC.Ink2,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = h.big,
            color = if (h.soon) WC.BlueBright else WC.Ink,
            fontSize = if (h.bigIsWord) 34.sp else 54.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            style = Tnum,
        )
        Text(text = h.sub, color = if (h.soon) WC.Ink else WC.Ink2, fontSize = 15.sp, style = Tnum, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Text(
            text = h.foot,
            color = WC.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = Tnum,
        )
    }
}

@Composable
private fun HeroMessage(icon: Int, title: String, sub: String, stale: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                colorFilter = ColorFilter.tint(WC.Ink3),
            )
            if (stale) Box(Modifier.size(8.dp).clip(CircleShape).background(WC.Warn))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title, color = WC.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, maxLines = 2,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = sub, color = WC.Ink2, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

// ---------------------------------------------------------------------------------------------- rows

private val CardShape = RoundedCornerShape(22.dp)

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(CardShape)
            .background(WC.Surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
fun TrainRow(row: HomeModel.Row, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = row.clock, color = WC.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, style = Tnum)
            Spacer(Modifier.width(8.dp))
            row.platform?.let {
                Text(
                    text = it,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(WC.Surface2).padding(horizontal = 5.dp, vertical = 1.dp),
                    color = WC.Ink2, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = if (row.last) stringResource(R.string.ui_last) else row.left,
                color = if (row.last) WC.Danger else WC.BlueBright,
                fontSize = 13.sp, fontWeight = FontWeight.Medium, style = Tnum, maxLines = 1,
            )
        }
    }
}

@Composable
fun RouteCard(r: HomeModel.Route, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = r.from, color = WC.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(text = "  \u2192  ", color = WC.Ink3, fontSize = 14.sp)
                Text(
                    text = r.to, color = WC.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            r.car?.let { Text(text = it, color = WC.BlueBright, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                r.fare?.let { Text(text = it, color = WC.Ink2, fontSize = 13.sp, style = Tnum) }
                Spacer(Modifier.weight(1f))
                if (r.stale) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(WC.Warn))
                    Spacer(Modifier.width(4.dp))
                }
                Text(text = r.updated, color = if (r.stale) WC.Warn else WC.Ink3, fontSize = 11.sp, style = Tnum)
            }
        }
    }
}

@Composable
fun KmtCard(k: HomeModel.Kmt, modifier: Modifier = Modifier) {
    val balanceColor = when (k.level) {
        HomeModel.Level.Zero -> WC.Danger
        HomeModel.Level.Low -> WC.Warn
        else -> WC.Ink
    }
    Panel(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                        .background(if (k.level == HomeModel.Level.Never) WC.Surface2 else WC.CardRed),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ui_card), contentDescription = null,
                        modifier = Modifier.size(14.dp), colorFilter = ColorFilter.tint(WC.Ink),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(text = stringResource(R.string.ui_kmt), color = WC.Ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(4.dp))
            if (k.level == HomeModel.Level.Never) {
                Text(text = stringResource(R.string.ui_kmt_never), color = WC.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(text = stringResource(R.string.ui_kmt_never_sub), color = WC.Ink3, fontSize = 12.sp)
            } else {
                Text(
                    text = k.balance.orEmpty(), color = balanceColor, fontSize = 26.sp,
                    fontWeight = FontWeight.Bold, style = Tnum, maxLines = 1,
                )
                k.trips?.let {
                    Text(
                        text = it, color = if (k.level == HomeModel.Level.Zero) WC.Danger else WC.Ink2,
                        fontSize = 13.sp, maxLines = 1,
                    )
                }
                k.scanned?.let { Text(text = it, color = WC.Ink3, fontSize = 11.sp, style = Tnum, maxLines = 1) }
            }
        }
    }
}

@Composable
fun NaikCard(
    n: HomeModel.Naik,
    onTryBuzz: () -> Unit,
    modifier: Modifier = Modifier,
    startAt: String? = null,
    onStart: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting) {
            delay(5_500L)
            waiting = false
        }
    }
    Panel(modifier) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(if (n.active) WC.Blue else WC.Surface2),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.naik_exit), contentDescription = null,
                        modifier = Modifier.size(13.dp), colorFilter = ColorFilter.tint(WC.Ink),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(text = stringResource(R.string.ui_naik), color = WC.Ink2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (n.active) WC.Ok else WC.Ink3))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(if (n.active) R.string.ui_naik_on else R.string.ui_naik_off),
                    color = if (n.active) WC.Ok else WC.Ink3, fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(4.dp))
            if (n.active) {
                Text(
                    text = "Turun di ${n.toName}", color = WC.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                n.left?.let { Text(text = it, color = WC.BlueBright, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                n.nextStop?.let { Text(text = it, color = WC.Ink2, fontSize = 12.sp, style = Tnum, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                n.buzzAt?.let { Text(text = it, color = WC.Ink3, fontSize = 11.sp, style = Tnum) }
            } else {
                Text(text = stringResource(R.string.ui_naik_off_sub), color = WC.Ink2, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (n.active || startAt != null) {
                Button(
                    onClick = { if (n.active) onStop() else onStart() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (n.active) WC.Surface2 else WC.Blue,
                        contentColor = WC.Ink,
                    ),
                    label = {
                        Text(
                            text = if (n.active) stringResource(R.string.ui_naik_stop) else stringResource(R.string.ui_naik_start, startAt ?: ""),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    },
                )
                Spacer(Modifier.height(6.dp))
            }
            Button(
                onClick = {
                    if (!waiting) {
                        waiting = true
                        onTryBuzz()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WC.Surface2,
                    contentColor = if (waiting) WC.Ink3 else WC.Ink,
                ),
                label = {
                    Text(
                        text = stringResource(if (waiting) R.string.ui_try_buzz_wait else R.string.ui_try_buzz),
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    )
                },
            )
        }
    }
}
