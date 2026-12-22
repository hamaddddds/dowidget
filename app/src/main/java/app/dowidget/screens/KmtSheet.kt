package app.dowidget.screens

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.dowidget.data.CardReadResult
import app.dowidget.data.CardScan
import app.dowidget.data.CardTrip
import app.dowidget.data.CardType
import app.dowidget.data.DoData
import app.dowidget.design.DoButton
import app.dowidget.design.DoSheet
import app.dowidget.design.DoTheme
import app.dowidget.design.Palette
import app.dowidget.design.PhIcon
import app.dowidget.design.R
import app.dowidget.design.rememberHaptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Cards that reach the app outside a sheet: a Home-screen tap (TECH_DISCOVERED intent) or MainActivity's foreground
 * reader mode. The KMT sheet that is showing takes the tag; MainActivity opens one when [openSheets] is 0.
 */
internal object KmtTagInbox {
    private val pending = MutableStateFlow<Tag?>(null)
    val tag: StateFlow<Tag?> = pending.asStateFlow()

    /** KMT sheets on screen right now. */
    val openSheets = MutableStateFlow(0)

    fun post(tag: Tag) {
        pending.value = tag
    }

    /** True for exactly one caller per posted tag. */
    fun take(tag: Tag): Boolean = pending.compareAndSet(tag, null)
}

private sealed interface KmtState {
    data object Waiting : KmtState
    data object Reading : KmtState
    data class Done(val scan: CardScan) : KmtState
    data class Problem(val message: String, val unsupported: Boolean) : KmtState
}

/** Trips that fill the bar: two weeks of Kranji–Sudirman round trips. */
private const val FullBarTrips = 20

/** Recent history rows shown after a read. */
private const val RecentRows = 5

private val RowShape = RoundedCornerShape(14.dp)
private val TripTimeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM \u00B7 HH.mm", Locale.forLanguageTag("id-ID"))

private fun tripTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TripTimeFmt)

/**
 * "Tempel KMT": MainActivity keeps NFC reader mode on while the app is in front and hands every tapped card to this
 * sheet through [KmtTagInbox]. Read + save (the Kartu widget follows the store), then the balance rolls in with the
 * trips left and the latest rides. Read-only; never claims to replace the gate tap.
 */
@Composable
internal fun KmtSheet(onDismiss: () -> Unit, fareRupiah: Int, routeLabel: String) {
    val context = LocalContext.current
    val adapter: NfcAdapter? = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    val data = remember(context) { DoData.get(context) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var state by remember { mutableStateOf<KmtState>(KmtState.Waiting) }
    var nfcOn by remember { mutableStateOf(adapter?.isEnabled == true) }
    var lastTag by remember { mutableStateOf<Tag?>(null) }
    var dump by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var wantDump by remember { mutableStateOf(false) }
    val busy = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        KmtTagInbox.openSheets.update { it + 1 }
        onDispose { KmtTagInbox.openSheets.update { (it - 1).coerceAtLeast(0) } }
    }

    suspend fun readDump(tag: Tag): String? = withContext(Dispatchers.IO) {
        try {
            data.cards.dump(tag)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    suspend fun handle(tag: Tag) {
        lastTag = tag
        dump = null
        copied = false
        state = KmtState.Reading
        val result = withContext(Dispatchers.IO) {
            try {
                data.cards.read(tag)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CardReadResult.Failed("Kartunya kegeser. Tempel lagi, tahan sebentar.")
            }
        }
        state = when (result) {
            is CardReadResult.Ok -> {
                withContext(Dispatchers.IO) {
                    try {
                        data.stores.saveCard(result.scan)   // also refreshes the Kartu widget
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Showing the balance still helps; the store can catch up next tap.
                    }
                }
                haptics.confirm()
                KmtState.Done(result.scan)
            }
            is CardReadResult.Unsupported -> {
                haptics.reject()
                KmtState.Problem(result.message, unsupported = true)
            }
            is CardReadResult.Failed -> {
                haptics.reject()
                KmtState.Problem(result.message, unsupported = false)
            }
        }
        // Raw dump while the card is likely still on the phone: after a failed read, or when asked for.
        if (wantDump || result !is CardReadResult.Ok) {
            val text = readDump(tag)
            dump = text
            if (wantDump && text != null) {
                copyToClipboard(context, text)
                copied = true
                wantDump = false
                haptics.tick()
            }
        }
    }

    // Tags from MainActivity (Home-screen tap or foreground reader). Each runs in the sheet's scope, so taking the
    // tag (which changes the flow) never cancels its own read.
    LaunchedEffect(Unit) {
        KmtTagInbox.tag.collect { t ->
            if (t != null && KmtTagInbox.take(t) && busy.compareAndSet(false, true)) {
                scope.launch {
                    try {
                        handle(t)
                    } finally {
                        busy.set(false)
                    }
                }
            }
        }
    }

    // NFC switched from quick settings while the sheet is open (no pause/resume).
    DisposableEffect(adapter, context) {
        if (adapter == null) {
            onDispose { }
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    nfcOn = adapter.isEnabled
                }
            }
            val registered = try {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                true
            } catch (e: Exception) {
                false
            }
            onDispose {
                if (registered) {
                    try {
                        context.unregisterReceiver(receiver)
                    } catch (e: Exception) {
                        // Already gone.
                    }
                }
            }
        }
    }

    // Back from NFC settings.
    LifecycleResumeEffect(adapter) {
        val enabledNow = adapter?.isEnabled == true
        if (enabledNow != nfcOn) nfcOn = enabledNow
        onPauseOrDispose { }
    }

    fun copyDump() {
        val text = dump
        if (text != null) {
            copyToClipboard(context, text)
            copied = true
            haptics.tick()
        } else {
            // The card has usually left by now: the next tap reads it again and copies the dump.
            wantDump = true
            haptics.tick()
        }
    }

    DoSheet(onDismiss = onDismiss) {
        val motion = DoTheme.motion
        val view: String = when {
            adapter == null -> "none"
            !nfcOn -> "off"
            else -> when (state) {
                KmtState.Waiting -> "wait"
                KmtState.Reading -> "read"
                is KmtState.Done -> "done"
                is KmtState.Problem -> "problem"
            }
        }
        AnimatedContent(
            targetState = view,
            transitionSpec = {
                val base = if (motion.reduce) {
                    fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                } else if (initialState == "wait" && targetState == "read") {
                    // Same visual, faster rings: a soft cross-fade, no pop.
                    fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                } else {
                    (fadeIn(motion.fade()) + scaleIn(motion.spring(), initialScale = 0.94f)) togetherWith fadeOut(motion.fade())
                }
                base using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.TopCenter,
            label = "kmtView",
        ) { v ->
            Column(
                Modifier.fillMaxWidth(), // DoSheet gives 16 dp sides and bottom
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (v) {
                    "none" -> NfcMessage(
                        title = "HP ini nggak ada NFC",
                        body = "Saldo KMT cuma bisa dibaca lewat NFC. Cek saldo di gate atau mesin tiket ya.",
                        button = "Tutup",
                        onButton = onDismiss,
                    )
                    "off" -> NfcMessage(
                        title = "NFC lagi mati",
                        body = "Nyalain NFC dulu, terus balik ke sini.",
                        button = "Buka setelan NFC",
                        onButton = { openNfcSettings(context) },
                    )
                    "wait", "read" -> WaitView(reading = v == "read")
                    "done" -> {
                        val scan = (state as? KmtState.Done)?.scan
                        if (scan != null) DoneView(scan, fareRupiah, routeLabel, onDismiss)
                    }
                    else -> {
                        val p = state as? KmtState.Problem
                        ProblemView(
                            message = p?.message ?: "Belum kebaca",
                            unsupported = p?.unsupported == true,
                            onRetry = { state = KmtState.Waiting },
                        )
                    }
                }
                if ((v == "done" || v == "problem") && lastTag != null) {
                    Spacer(Modifier.height(8.dp))
                    DumpLink(copied = copied, waitingForTap = wantDump && !copied, onClick = { copyDump() })
                }
            }
        }
    }
}

@Composable
private fun WaitView(reading: Boolean) {
    val colors = DoTheme.colors
    Text(
        if (reading) "Lagi baca\u2026" else "Tempel KMT di belakang HP",
        style = DoTheme.type.title2,
        color = colors.ink,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        if (reading) "Jangan digeser dulu" else "Tahan sampai getar",
        style = DoTheme.type.subhead,
        color = colors.ink2,
        textAlign = TextAlign.Center,
    )
    NfcPulse(reading = reading)
    Row(
        Modifier.clip(CircleShape).background(colors.box).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhIcon(R.drawable.ph_device_mobile, null, tint = colors.ink2, size = 16.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "Dari Home juga bisa: tempel, pilih DoWidget",
            style = DoTheme.type.footnote,
            color = colors.ink2,
            maxLines = 2,
        )
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun NfcMessage(title: String, body: String, button: String, onButton: () -> Unit) {
    Spacer(Modifier.height(8.dp))
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(DoTheme.colors.box),
        contentAlignment = Alignment.Center,
    ) { PhIcon(R.drawable.ph_contactless_payment, null, tint = DoTheme.colors.ink2, size = 32.dp) }
    Spacer(Modifier.height(16.dp))
    Text(title, style = DoTheme.type.title2, color = DoTheme.colors.ink, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(body, style = DoTheme.type.callout, color = DoTheme.colors.ink2, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
    DoButton(button, onButton, Modifier.fillMaxWidth())
}

/**
 * The card breathing over three expanding rings (waiting), rings twice as fast and the card held still (reading).
 * Static under reduce motion.
 */
@Composable
private fun NfcPulse(reading: Boolean) {
    val motion = DoTheme.motion
    val ring = DoTheme.colors.accent
    val glow = if (reading) ring else ring.copy(alpha = 0.85f)
    Box(Modifier.fillMaxWidth().height(208.dp), contentAlignment = Alignment.Center) {
        if (motion.reduce) {
            Canvas(Modifier.size(184.dp)) {
                drawCircle(glow.copy(alpha = 0.16f), radius = size.minDimension * 0.46f)
                drawCircle(glow.copy(alpha = 0.5f), radius = size.minDimension * 0.4f, style = Stroke(width = 3.dp.toPx()))
            }
            KmtCardArt(Modifier)
        } else {
            val transition = rememberInfiniteTransition(label = "nfc")
            val t by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(if (reading) 900 else 2100, easing = LinearEasing)),
                label = "wave",
            )
            val breathe by transition.animateFloat(
                initialValue = -1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "breathe",
            )
            Canvas(Modifier.size(184.dp)) {
                val maxR = size.minDimension / 2f
                drawCircle(glow.copy(alpha = if (reading) 0.18f else 0.10f + 0.04f * breathe), radius = maxR * 0.5f)
                for (k in 0..2) {
                    val p = (t + k / 3f) % 1f
                    val eased = 1f - (1f - p) * (1f - p)
                    drawCircle(
                        glow.copy(alpha = (1f - p) * 0.8f),
                        radius = maxR * (0.4f + 0.6f * eased),
                        style = Stroke(width = (3f - 1.5f * p).dp.toPx()),
                    )
                }
            }
            KmtCardArt(
                Modifier.graphicsLayer {
                    if (!reading) {
                        translationY = breathe * 6.dp.toPx()
                        rotationZ = breathe * 2f
                    }
                    val s = if (reading) 0.98f else 1f
                    scaleX = s
                    scaleY = s
                },
            )
        }
    }
}

/** Solid KMT card: red body, yellow chip, bold label. */
@Composable
private fun KmtCardArt(modifier: Modifier) {
    Box(
        modifier.size(136.dp, 86.dp).clip(RoundedCornerShape(12.dp)).background(Palette.KmtRed).padding(12.dp),
    ) {
        Box(Modifier.size(22.dp, 16.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Yellow))
        Text(
            "KMT",
            style = DoTheme.type.headline.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier.align(Alignment.BottomStart),
        )
        PhIcon(
            R.drawable.ph_contactless_payment,
            null,
            tint = Color.White.copy(alpha = 0.85f),
            size = 18.dp,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
private fun DoneView(scan: CardScan, fare: Int, routeLabel: String, onDone: () -> Unit) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val empty = scan.balanceRupiah <= 0

    // Balance counts up from 0 (or pops in when it is Rp0).
    var target by remember { mutableStateOf(0) }
    LaunchedEffect(scan.balanceRupiah) { target = scan.balanceRupiah }
    val shownBalance by animateIntAsState(
        targetValue = target,
        animationSpec = if (motion.reduce) tween(0) else tween(900, easing = FastOutSlowInEasing),
        label = "balance",
    )
    val pop = remember { Animatable(if (motion.reduce) 1f else 0.85f) }
    LaunchedEffect(Unit) { if (!motion.reduce) pop.animateTo(1f, motion.spring()) }

    val safeFare = fare.coerceAtLeast(1)
    val trips = scan.balanceRupiah.coerceAtLeast(0) / safeFare
    val fill = remember { Animatable(0f) }
    LaunchedEffect(trips) {
        val goal = (trips.toFloat() / FullBarTrips).coerceIn(0f, 1f)
        if (motion.reduce) fill.snapTo(goal) else fill.animateTo(goal, tween(900, easing = FastOutSlowInEasing))
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        PhIcon(R.drawable.ph_check_circle, null, tint = Palette.Green, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "Kebaca \u00B7 " + cardName(scan.cardType),
            style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = Palette.Green,
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        Fmt.rp(shownBalance),
        style = DoTheme.type.hero,
        color = colors.ink,
        maxLines = 1,
        modifier = Modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
        },
    )
    Spacer(Modifier.height(8.dp))
    if (empty) {
        Row(
            Modifier.clip(CircleShape).background(Palette.Orange.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PhIcon(R.drawable.ph_wallet, null, tint = Palette.Orange, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                "Saldo habis",
                style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                color = Palette.Orange,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Isi dulu sebelum tap gate",
            style = DoTheme.type.footnote,
            color = colors.ink2,
            textAlign = TextAlign.Center,
        )
    } else {
        Text(
            "Cukup ${trips}\u00D7 $routeLabel",
            style = DoTheme.type.subhead.copy(fontFeatureSettings = "tnum"),
            color = colors.ink2,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.box)) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(fill.value.coerceIn(0f, 1f)).clip(CircleShape)
                    .background(if (trips <= 2) Palette.Orange else Palette.Green),
            )
        }
    }

    val rows = remember(scan) { scan.history.sortedByDescending { it.atMillis }.take(RecentRows) }
    if (rows.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Riwayat terakhir",
                style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink2,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${scan.history.size} catatan",
                style = DoTheme.type.footnote.copy(fontFeatureSettings = "tnum"),
                color = colors.ink3,
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clip(RowShape).background(colors.box)) {
            rows.forEachIndexed { i, trip ->
                HistoryRow(trip, i)
                if (i < rows.lastIndex) {
                    Box(Modifier.padding(start = 60.dp).fillMaxWidth().height(1.dp).background(colors.card.copy(alpha = 0.6f)))
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    DoButton("Sip", onDone, Modifier.fillMaxWidth())
}

@Composable
private fun HistoryRow(trip: CardTrip, index: Int) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val anim = remember { Animatable(if (motion.reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduce) {
            delay(200L + index * 40L)
            anim.animateTo(1f, motion.gentle())
        }
    }
    val topUp = trip.amountRupiah > 0
    val tint = if (topUp) Palette.Green else colors.accent
    Row(
        Modifier.fillMaxWidth().height(60.dp)
            .graphicsLayer {
                alpha = anim.value.coerceIn(0f, 1f)
                translationY = (1f - anim.value) * 12.dp.toPx()
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            PhIcon(if (topUp) R.drawable.ph_plus else R.drawable.ph_train, null, tint = tint, size = 16.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                trip.place?.takeIf { it.isNotBlank() } ?: if (topUp) "Isi saldo" else "Naik KRL",
                style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink,
                maxLines = 1,
            )
            Text(tripTime(trip.atMillis), style = DoTheme.type.footnote, color = colors.ink2, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            (if (topUp) "+" else "\u2212") + Fmt.num(abs(trip.amountRupiah)),
            style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = if (topUp) Palette.Green else colors.ink,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

@Composable
private fun ProblemView(message: String, unsupported: Boolean, onRetry: () -> Unit) {
    val tint = if (unsupported) Palette.Orange else Palette.Red
    val motion = DoTheme.motion
    val shake = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduce) {
            for (x in listOf(1f, -1f, 0.6f, -0.6f, 0f)) shake.animateTo(x, tween(60))
        }
    }
    Spacer(Modifier.height(8.dp))
    Box(
        Modifier.size(64.dp)
            .graphicsLayer { translationX = shake.value * 6.dp.toPx() }
            .clip(RoundedCornerShape(20.dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { PhIcon(R.drawable.ph_warning, null, tint = tint, size = 32.dp) }
    Spacer(Modifier.height(16.dp))
    Text(
        if (unsupported) "Kartu ini belum bisa" else "Belum kebaca",
        style = DoTheme.type.title2,
        color = DoTheme.colors.ink,
    )
    Spacer(Modifier.height(8.dp))
    Text(message, style = DoTheme.type.callout, color = DoTheme.colors.ink2, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
    DoButton("Coba lagi", onRetry, Modifier.fillMaxWidth(), icon = R.drawable.ph_arrows_clockwise)
}

@Composable
private fun DumpLink(copied: Boolean, waitingForTap: Boolean, onClick: () -> Unit) {
    val colors = DoTheme.colors
    Row(
        Modifier.height(40.dp).clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhIcon(
            when {
                copied -> R.drawable.ph_check
                waitingForTap -> R.drawable.ph_contactless_payment
                else -> R.drawable.ph_share_network
            },
            null,
            tint = if (copied) Palette.Green else colors.ink2,
            size = 16.dp,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                copied -> "Data mentah disalin"
                waitingForTap -> "Tempel lagi buat salin data"
                else -> "Salin data mentah"
            },
            style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = colors.ink2,
        )
    }
}

private fun cardName(t: CardType): String = when (t) {
    CardType.KMT -> "KMT"
    CardType.EMONEY -> "e-money"
    CardType.BRIZZI -> "Brizzi"
    CardType.TAPCASH -> "TapCash"
    CardType.FLAZZ -> "Flazz"
    CardType.UNKNOWN -> "Kartu"
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("DoWidget KMT", text))
}

private fun openNfcSettings(context: Context) {
    val intents = listOf(Intent(Settings.ACTION_NFC_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
    for (intent in intents) {
        try {
            if (context.findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        } catch (e: Exception) {
            // Try the next one.
        }
    }
}
