package app.dowidget.widgets.kartu

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import app.dowidget.data.CardScan
import app.dowidget.data.CardType
import app.dowidget.data.Profile
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.min

/**
 * Kartu Kamu: the KMT card face, personalised (profile photo + name), with the last scanned balance as the hero,
 * trips left at the route fare, the last trips and the scan time. Tap opens the app on the KMT sheet ("dowidget.open" = "kartu").
 */
class KartuWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = a6LoadSnapshot(context)
        val initialAvatar = KartuAvatar.load(context, initial.profile.avatarUri)
        // The photo is decoded in this (app) process, off the main thread, and handed to Glance as a bitmap.
        val updates = a6Updates(context)
            .map { s -> s to KartuAvatar.load(context, s.profile.avatarUri) }
            .flowOn(Dispatchers.IO)
        provideContent {
            val state by updates.collectAsState(initial = initial to initialAvatar)
            KartuContent(state.first, System.currentTimeMillis(), state.second)
        }
    }
}

class KartuWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KartuWidget()
}

internal object KartuLogic {
    const val DEFAULT_FARE = 3000
    /** Width of the "Rp" prefix at body size plus its gap, in dp. */
    const val PREFIX_W = 24f
    const val HEADER_H = 26f
    const val FOOTER_H = 26f

    fun face(card: CardScan?): Color = if (card == null || card.cardType == CardType.KMT) A6Colors.KmtRed else A6Colors.Graphite

    fun type(card: CardScan?): String = when (card?.cardType) {
        null, CardType.KMT -> "KMT"
        CardType.EMONEY -> "e-money"
        CardType.BRIZZI -> "BRIZZI"
        CardType.TAPCASH -> "TapCash"
        CardType.FLAZZ -> "Flazz"
        CardType.UNKNOWN -> "Kartu"
    }

    fun holder(p: Profile): String = p.name.trim().ifBlank { p.nickname.trim() }.ifBlank { "Kartu Kamu" }
    fun initial(p: Profile): String = holder(p).firstOrNull()?.uppercaseChar()?.toString() ?: "K"

    fun fare(s: WidgetSnapshot): Int = s.fare?.totalRupiah?.takeIf { it > 0 } ?: DEFAULT_FARE
    fun trips(s: WidgetSnapshot): Int = s.card?.let { (it.balanceRupiah / fare(s)).coerceAtLeast(0) } ?: 0

    class Chip(val text: String, val icon: Int, val warn: Boolean)

    fun chip(s: WidgetSnapshot): Chip {
        val card = s.card ?: return Chip("Scan di app", R.drawable.ph_contactless_payment, false)
        return when {
            card.balanceRupiah <= 0 -> Chip("Saldo habis", R.drawable.ph_warning, true)
            trips(s) == 0 -> Chip("Isi saldo", R.drawable.ph_warning, true)
            else -> Chip("${trips(s)}× lagi", R.drawable.ph_ticket, false)
        }
    }

    fun balance(card: CardScan): String = A6Fmt.rupiah(card.balanceRupiah)

    /** 2x1 is narrow: drop the "Rp" unless the number is tiny ("Rp0"). */
    fun compactValue(card: CardScan, bucket: WidgetSize): String {
        val b = balance(card)
        return if (bucket == WidgetSize.S2x1 && b.length > 3) b else "Rp$b"
    }
    fun balanceShort(card: CardScan): String = A6Fmt.rupiahShort(card.balanceRupiah)
    fun scan(card: CardScan, now: Long): String = A6Fmt.scanText(card.atMillis, now)
    fun scanShort(card: CardScan, now: Long): String {
        val d = A6Fmt.localDate(card.atMillis)
        return if (d == A6Fmt.localDate(now)) A6Fmt.clock(card.atMillis) else "${d.dayOfMonth} ${A6Fmt.month(d.monthValue)}"
    }

    /** One line of the last-trips list: trips are negative amounts, top-ups positive (Samples convention). */
    class TripRow(val label: String, val amount: String)

    fun rows(card: CardScan, n: Int): List<TripRow> =
        if (n <= 0) emptyList()
        else card.history.sortedByDescending { it.atMillis }.take(n).map { t ->
            val topUp = t.amountRupiah > 0
            TripRow(
                label = if (topUp) "Isi saldo" else t.place?.trim()?.takeIf { it.isNotEmpty() } ?: "Perjalanan",
                amount = (if (topUp) "+" else "−") + A6Fmt.rupiah(abs(t.amountRupiah)),
            )
        }

    /** Rough width of the trips box (12 sp bold system sans), in dp. */
    fun tripsWidth(rows: List<TripRow>): Float =
        if (rows.isEmpty()) 0f
        else rows.maxOf { min(it.label.length, 11) } * 6.8f + rows.maxOf { it.amount.length } * 7.4f + 10f + 20f

    /** Layout decisions shared by the Glance widget and its Compose preview, from the real cell size. */
    class Plan(val balance: String, val heroSp: Float, val caption: Boolean, val rows: List<TripRow>, val prefix: Boolean = true)

    fun plan(bucket: WidgetSize, widthDp: Float, heightDp: Float, card: CardScan): Plan {
        val pad = A6Type.padDp(bucket)
        val innerW = widthDp - 2 * pad
        val innerH = heightDp - 2 * pad
        val bandH = innerH - HEADER_H - FOOTER_H
        val base = A6Type.hero(heightDp)
        val full = balance(card)
        return when (bucket) {
            WidgetSize.S4x2 -> {
                val n = ((bandH - 16f) / 16f).toInt().coerceIn(1, 3)
                val rows = rows(card, n)
                val sideHero = A6Type.fit(base, full, innerW - tripsWidth(rows) - 12f - PREFIX_W)
                val side = rows.isNotEmpty() && sideHero >= 28f
                val caption = bandH >= 70f
                val hero = if (side) sideHero else A6Type.fit(base, full, innerW - PREFIX_W)
                Plan(full, heroCap(hero, bandH, caption), caption, if (side) rows else emptyList())
            }
            WidgetSize.S4x4 -> {
                val rows = rows(card, 4)
                val boxH = if (rows.isEmpty()) 0f else rows.size * 16f + 24f + 12f
                val heroBand = bandH - boxH
                Plan(full, heroCap(A6Type.fit(base, full, innerW - PREFIX_W), heroBand, true), true, rows)
            }
            else -> {
                // 2x2: no "Rp" prefix (the narrow cell needs the room; "Saldo" says what it is); short form if still too tight.
                val caption = bandH >= 70f
                val fullSp = A6Type.fit(base, full, innerW)
                val short = balanceShort(card)
                if (full.length <= 3) {
                    // "Rp0", "Rp800": short enough to keep the prefix (Rp0 is a real balance, ham's card).
                    Plan(full, heroCap(A6Type.fit(base, full, innerW - PREFIX_W), bandH, caption), caption, emptyList())
                } else if (fullSp >= 24f || short.length >= full.length) {
                    Plan(full, heroCap(fullSp, bandH, caption), caption, emptyList(), prefix = false)
                } else {
                    Plan(short, heroCap(A6Type.fit(base, short, innerW), bandH, caption), caption, emptyList(), prefix = false)
                }
            }
        }
    }

    /** Keeps the hero (plus its caption line) inside the hero band's height. */
    private fun heroCap(sp: Float, bandH: Float, caption: Boolean): Float {
        val room = bandH - (if (caption) 16f else 0f)
        return min(sp, room / 1.2f).coerceAtLeast(18f)
    }
}

/** The real widget content, data in: snapshot, clock, and the already decoded profile photo (null = initial disc). */
@Composable
internal fun KartuContent(snap: WidgetSnapshot, now: Long, avatar: Bitmap?) {
    val size = LocalSize.current
    val bucket = bucketFor(size)
    val click = a6OpenApp(LocalContext.current, "kartu")
    val card = snap.card
    val face = a6cp(KartuLogic.face(card))
    val white = A6Ink.white
    val white2 = A6Ink.white2
    val chipBg = a6cp(A6Colors.KmtChip)
    val chip = KartuLogic.chip(snap)

    if (A6Type.compact(bucket)) {
        if (card == null) {
            A6Compact(bucket, size, face, click, R.drawable.ph_contactless_payment, white, face, "Tempel KMT", "Scan di app", white, white2)
        } else {
            A6Compact(
                bucket, size, face, click, R.drawable.ph_credit_card, white, face,
                KartuLogic.compactValue(card, bucket), chip.text, white, if (chip.warn) a6cp(A6Colors.Warn) else white2,
                trailing = { A6Text(KartuLogic.scan(card, now), a6sp(A6Type.LABEL), white2, align = TextAlign.End) },
            )
        }
        return
    }

    val pad = A6Type.padDp(bucket)
    val innerH = size.height.value - 2 * pad
    Box(modifier = GlanceModifier.fillMaxSize().a6Corner().background(face).clickable(click)) {
        Image(
            provider = ImageProvider(app.dowidget.widgets.R.drawable.kartu_deco),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = GlanceModifier.fillMaxSize().padding(pad.dp)) {
            if (card == null) {
                // Never scanned: same card, centred call to action (NFC icon, "Tempel KMT", chip).
                val showHeader = bucket != WidgetSize.S2x2 || innerH >= 120f
                if (showHeader) Header(snap.profile, avatar, KartuLogic.type(null), showType = false, showNfc = false)
                Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (bucket == WidgetSize.S4x2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            A6Disc(R.drawable.ph_contactless_payment, 44.dp, 26.dp, chipBg, white)
                            Spacer(GlanceModifier.width(12.dp))
                            Column {
                                A6Text("Tempel KMT", a6sp(A6Type.BODY), white, FontWeight.Bold)
                                Spacer(GlanceModifier.height(6.dp))
                                A6Pill(chip.text, chipBg, white, chip.icon)
                            }
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            A6Disc(R.drawable.ph_contactless_payment, 40.dp, 24.dp, chipBg, white)
                            Spacer(GlanceModifier.height(6.dp))
                            A6Text("Tempel KMT", a6sp(A6Type.BODY), white, FontWeight.Bold, align = TextAlign.Center)
                            Spacer(GlanceModifier.height(6.dp))
                            A6Pill(chip.text, chipBg, white, chip.icon)
                        }
                    }
                }
            } else {
                val plan = KartuLogic.plan(bucket, size.width.value, size.height.value, card)
                Header(snap.profile, avatar, KartuLogic.type(card), showType = bucket != WidgetSize.S2x2, showNfc = true)
                when (bucket) {
                    WidgetSize.S4x2 -> {
                        Row(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                                Balance(plan, Alignment.Start)
                            }
                            if (plan.rows.isNotEmpty()) {
                                Spacer(GlanceModifier.width(12.dp))
                                TripsBox(plan.rows, fill = false)
                            }
                        }
                    }
                    WidgetSize.S4x4 -> {
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Balance(plan, Alignment.CenterHorizontally)
                        }
                        if (plan.rows.isNotEmpty()) {
                            TripsBox(plan.rows, fill = true)
                            Spacer(GlanceModifier.height(12.dp))
                        }
                    }
                    else -> {
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Balance(plan, Alignment.CenterHorizontally)
                        }
                    }
                }
                // Footer: trips-left chip (or "Saldo habis"), scan time at the right.
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (chip.warn) A6Pill(chip.text, a6cp(A6Colors.Warn), a6cp(Color(0xFF1A1400)), chip.icon)
                    else A6Pill(chip.text, chipBg, white, chip.icon)
                    Spacer(GlanceModifier.defaultWeight())
                    A6Text(
                        if (bucket == WidgetSize.S2x2) KartuLogic.scanShort(card, now) else KartuLogic.scan(card, now),
                        a6sp(A6Type.LABEL), white2, align = TextAlign.End,
                    )
                }
            }
        }
    }
}

/** Card header: profile photo (or initial disc) + holder name, card type and the contactless mark at the right. */
@Composable
private fun Header(profile: Profile, avatar: Bitmap?, type: String, showType: Boolean, showNfc: Boolean) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Avatar(avatar, KartuLogic.initial(profile))
        Spacer(GlanceModifier.width(8.dp))
        A6Text(KartuLogic.holder(profile), a6sp(A6Type.BODY), A6Ink.white, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
        if (showType) {
            Spacer(GlanceModifier.width(8.dp))
            A6Text(type, a6sp(A6Type.LABEL), A6Ink.white2, FontWeight.Bold)
        }
        if (showNfc) {
            Spacer(GlanceModifier.width(6.dp))
            A6Icon(R.drawable.ph_contactless_payment, 20.dp, A6Ink.white)
        }
    }
}

@Composable
private fun Avatar(avatar: Bitmap?, initial: String) {
    if (avatar != null) {
        Image(
            provider = ImageProvider(avatar),
            contentDescription = null,
            modifier = GlanceModifier.size(24.dp),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = GlanceModifier.size(24.dp).cornerRadius(12.dp).background(a6cp(A6Colors.KmtChip)),
            contentAlignment = Alignment.Center,
        ) { A6Text(initial, a6sp(A6Type.LABEL, 1f), A6Ink.white, FontWeight.Bold, align = TextAlign.Center) }
    }
}

/** "Saldo" caption over "Rp" + the balance in hero size, bottoms aligned. */
@Composable
private fun Balance(plan: KartuLogic.Plan, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        if (plan.caption) A6Text("Saldo", a6sp(A6Type.LABEL), A6Ink.white2, FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom) {
            if (plan.prefix) {
                A6Text("Rp", a6sp(A6Type.BODY, 1f), A6Ink.white2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = (plan.heroSp * 0.14f).dp))
                Spacer(GlanceModifier.width(3.dp))
            }
            A6Text(plan.balance, a6sp(plan.heroSp, 1f), A6Ink.white, FontWeight.Bold)
        }
    }
}

/** Last trips as a small two-column table on darker glass: place at the left, amount right-aligned. */
@Composable
private fun TripsBox(rows: List<KartuLogic.TripRow>, fill: Boolean) {
    val box: ColorProvider = a6cp(A6Colors.KmtBox)
    val m = if (fill) GlanceModifier.fillMaxWidth() else GlanceModifier
    Row(modifier = m.cornerRadius(12.dp).background(box).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Column(modifier = if (fill) GlanceModifier.defaultWeight() else GlanceModifier) {
            rows.forEach { r -> A6Text(r.label, a6sp(A6Type.LABEL), A6Ink.white2, FontWeight.Medium) }
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            rows.forEach { r -> A6Text(r.amount, a6sp(A6Type.LABEL), A6Ink.white, FontWeight.Bold, align = TextAlign.End) }
        }
    }
}
