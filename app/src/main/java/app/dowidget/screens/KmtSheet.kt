package app.dowidget.screens

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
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
import androidx.compose.foundation.layout.offset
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private sealed interface KmtState {
    data object Waiting : KmtState
    data object Reading : KmtState
    data class Done(val scan: CardScan) : KmtState
    data class Problem(val message: String, val unsupported: Boolean) : KmtState
}

private val ReaderFlags: Int =
    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
        NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

/** Trips that fill the bar: two weeks of Kranji–Sudirman round trips. */
private const val FullBarTrips = 20

/**
 * "Tempel KMT": reader mode while the sheet is open (re-armed on resume), read + save, then the balance
 * rolls up with trips left and the last 3 rides. Read-only; never claims to replace the gate tap.
 */
@Composable
internal fun KmtSheet(onDismiss: () -> Unit, fareRupiah: Int, routeLabel: String) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adapter: NfcAdapter? = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    val data = remember(context) { DoData.get(context) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var state by remember { mutableStateOf<KmtState>(KmtState.Waiting) }
    var nfcOn by remember { mutableStateOf(adapter?.isEnabled == true) }
    var lastTag by remember { mutableStateOf<Tag?>(null) }
    var dump by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    val busy = remember { AtomicBoolean(false) }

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
                        data.stores.saveCard(result.scan)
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
        // Raw dump while the card is likely still on the phone, for testing on a real card.
        dump = withContext(Dispatchers.IO) {
            try {
                data.cards.dump(tag)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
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

    LifecycleResumeEffect(adapter, activity, nfcOn) {
        val enabledNow = adapter?.isEnabled == true
        if (enabledNow != nfcOn) nfcOn = enabledNow
        var armed = false
        if (adapter != null && activity != null && enabledNow) {
            val callback = NfcAdapter.ReaderCallback { tag ->
                if (busy.compareAndSet(false, true)) {
                    scope.launch {
                        try {
                            handle(tag)
                        } finally {
                            busy.set(false)
                        }
                    }
                }
            }
            val extras = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 500) }
            armed = try {
                adapter.enableReaderMode(activity, callback, ReaderFlags, extras)
                true
            } catch (e: Exception) {
                false
            }
        }
        onPauseOrDispose {
            if (armed && adapter != null && activity != null) {
                try {
                    adapter.disableReaderMode(activity)
                } catch (e: Exception) {
                    // Activity already gone.
                }
            }
        }
    }

    fun copyDump() {
        val text = dump
        if (text != null) {
            copyToClipboard(context, text)
            copied = true
            haptics.tick()
            return
        }
        val tag = lastTag ?: return
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                try {
                    data.cards.dump(tag)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (fresh != null) {
                dump = fresh
                copyToClipboard(context, fresh)
                copied = true
                haptics.tick()
            } else {
                haptics.reject()
                state = KmtState.Problem("Tempel lagi dulu, terus salin.", unsupported = false)
            }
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
                val base = if (motion.reduce) fadeIn(motion.fade()) togetherWith fadeOut(motion.fade())
                else (fadeIn(motion.fade()) + scaleIn(motion.spring(), initialScale = 0.96f)) togetherWith fadeOut(motion.fade())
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
                    "wait", "read" -> {
                        Text(
                            if (v == "read") "Lagi baca, jangan digeser" else "Tempel KMT di belakang HP",
                            style = DoTheme.type.headline,
                            color = DoTheme.colors.ink,
                            textAlign = TextAlign.Center,
                        )
                        NfcWave(fast = v == "read")
                        Text(
                            "Tahan sampai getar",
                            style = DoTheme.type.footnote,
                            color = DoTheme.colors.ink2,
                        )
                    }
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
                    Row(
                        Modifier.height(40.dp).clip(CircleShape).clickable { copyDump() }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PhIcon(
                            if (copied) R.drawable.ph_check else R.drawable.ph_share_network,
                            null,
                            tint = if (copied) Palette.Green else DoTheme.colors.ink2,
                            size = 16.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (copied) "Data mentah disalin" else "Salin data mentah",
                            style = DoTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                            color = DoTheme.colors.ink2,
                        )
                    }
                }
            }
        }
    }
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

/** Card floating over two expanding rings. Static under reduce motion. */
@Composable
private fun NfcWave(fast: Boolean) {
    val motion = DoTheme.motion
    val ring = DoTheme.colors.accent
    Box(Modifier.fillMaxWidth().height(192.dp), contentAlignment = Alignment.Center) {
        if (motion.reduce) {
            Canvas(Modifier.size(176.dp)) {
                drawCircle(ring.copy(alpha = 0.5f), radius = size.minDimension * 0.4f, style = Stroke(width = 3.dp.toPx()))
            }
            KmtCardArt(Modifier)
        } else {
            val transition = rememberInfiniteTransition(label = "nfc")
            val t by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(if (fast) 1000 else 2000, easing = LinearEasing)),
                label = "wave",
            )
            val float by transition.animateFloat(
                initialValue = -1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "float",
            )
            Canvas(Modifier.size(176.dp)) {
                for (k in 0..1) {
                    val p = (t + k * 0.5f) % 1f
                    drawCircle(
                        ring.copy(alpha = (1f - p) * 0.9f),
                        radius = size.minDimension / 2f * (0.42f + 0.58f * p),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }
            KmtCardArt(Modifier.graphicsLayer { translationY = float * 6.dp.toPx() })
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
    var target by remember { mutableStateOf(0) }
    LaunchedEffect(scan.balanceRupiah) { target = scan.balanceRupiah }
    val shownBalance by animateIntAsState(
        targetValue = target,
        animationSpec = if (motion.reduce) tween(0) else tween(900, easing = FastOutSlowInEasing),
        label = "balance",
    )
    val safeFare = fare.coerceAtLeast(1)
    val trips = scan.balanceRupiah.coerceAtLeast(0) / safeFare
    val fill = remember { Animatable(0f) }
    LaunchedEffect(trips) {
        val goal = (trips.toFloat() / FullBarTrips).coerceIn(0f, 1f)
        if (motion.reduce) fill.snapTo(goal) else fill.animateTo(goal, tween(900, easing = FastOutSlowInEasing))
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        PhIcon(R.drawable.ph_check_circle, null, tint = Palette.Green, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            if (scan.cardType == CardType.KMT || scan.cardType == CardType.UNKNOWN) "Kebaca" else "Kebaca · " + cardName(scan.cardType),
            style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = Palette.Green,
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(Fmt.rp(shownBalance), style = DoTheme.type.hero, color = colors.ink, maxLines = 1)
    Spacer(Modifier.height(4.dp))
    Text(
        "Cukup ${trips}× $routeLabel",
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
    val rows = scan.history.sortedByDescending { it.atMillis }.take(3)
    if (rows.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(BoxShape).background(colors.box)) {
            rows.forEachIndexed { i, trip ->
                HistoryRow(trip, i)
                if (i < rows.lastIndex) {
                    Box(Modifier.padding(start = 44.dp).fillMaxWidth().height(1.dp).background(colors.card.copy(alpha = 0.6f)))
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    DoButton("Sip", onDone, Modifier.fillMaxWidth())
}

@Composable
private fun HistoryRow(trip: CardTrip, index: Int) {
    val colors = DoTheme.colors
    val motion = DoTheme.motion
    val anim = remember { Animatable(if (motion.reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!motion.reduce) {
            kotlinx.coroutines.delay(120L + index * 60L)
            anim.animateTo(1f, motion.gentle())
        }
    }
    val topUp = trip.amountRupiah > 0
    Row(
        Modifier.fillMaxWidth().height(48.dp)
            .graphicsLayer {
                alpha = anim.value.coerceIn(0f, 1f)
                translationX = (1f - anim.value) * 24.dp.toPx()
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        PhIcon(
            if (topUp) R.drawable.ph_plus else R.drawable.ph_train,
            null,
            tint = if (topUp) Palette.Green else colors.accent,
            size = 16.dp,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            trip.place?.takeIf { it.isNotBlank() } ?: if (topUp) "Isi saldo" else "Perjalanan",
            style = DoTheme.type.subhead,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(Fmt.dayClock(trip.atMillis), style = DoTheme.type.footnote, color = colors.ink2, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            (if (topUp) "+" else "\u2212") + Fmt.num(kotlin.math.abs(trip.amountRupiah)),
            style = DoTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = if (topUp) Palette.Green else colors.ink,
            textAlign = TextAlign.End,
            modifier = Modifier.width(72.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun ProblemView(message: String, unsupported: Boolean, onRetry: () -> Unit) {
    val tint = if (unsupported) Palette.Orange else Palette.Red
    Spacer(Modifier.height(8.dp))
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(tint.copy(alpha = 0.16f)),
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
