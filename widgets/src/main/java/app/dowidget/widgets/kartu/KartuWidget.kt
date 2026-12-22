package app.dowidget.widgets.kartu

import android.content.Context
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import app.dowidget.data.CardScan
import app.dowidget.data.CardType
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** Kartu Kamu: the KMT card face with its last scanned balance, trips left at the route fare, last scan time. Tap opens the app. */
class KartuWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            KartuGlance(snap)
        }
    }
}

class KartuWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KartuWidget()
}

internal object KartuLogic {
    const val DEFAULT_FARE = 3000

    fun face(card: CardScan?): Color = if (card == null || card.cardType == CardType.KMT) W5Colors.KmtRed else W5Colors.Graphite
    fun chip(card: CardScan?): Color = if (card == null || card.cardType == CardType.KMT) W5Colors.KmtChip else W5Colors.GraphiteDeep

    fun name(card: CardScan?): String = when (card?.cardType) {
        null, CardType.KMT -> "KMT"
        CardType.EMONEY -> "e-money"
        CardType.BRIZZI -> "BRIZZI"
        CardType.TAPCASH -> "TapCash"
        CardType.FLAZZ -> "Flazz"
        CardType.UNKNOWN -> "Kartu"
    }

    fun fare(s: WidgetSnapshot): Int = s.fare?.totalRupiah?.takeIf { it > 0 } ?: DEFAULT_FARE
    fun trips(s: WidgetSnapshot): Int = s.card?.let { it.balanceRupiah / fare(s) } ?: 0
    fun tripsText(s: WidgetSnapshot): String = if (s.card == null) "Scan di app" else "${trips(s)}× lagi"

    fun scanText(card: CardScan, now: Long): String {
        val d = W5Fmt.localDate(card.atMillis)
        return if (d == W5Fmt.localDate(now)) "Scan " + W5Fmt.clock(card.atMillis)
        else "Scan ${d.dayOfMonth} ${W5Fmt.month(d.monthValue)}"
    }
}

@Composable
private fun KartuGlance(snap: WidgetSnapshot) {
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "kartu")
    val card = snap.card
    val face = cp(KartuLogic.face(card))
    val white = GInk.white
    val white2 = GInk.white2
    if (bucket.isCompact()) {
        GCompact(
            bucket, face, click, R.drawable.ph_credit_card, white, face,
            card?.let { "Rp" + W5Fmt.rupiahShort(it.balanceRupiah) } ?: KartuLogic.name(card),
            KartuLogic.tripsText(snap), white, white2,
        )
        return
    }
    val wide = bucket == WidgetSize.S4x2 || bucket == WidgetSize.S4x4
    Box(modifier = GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(face).clickable(click)) {
        Image(
            provider = ImageProvider(app.dowidget.widgets.R.drawable.w5_kmt_deco),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GText(KartuLogic.name(card), gsp(15f), white, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                GIcon(R.drawable.ph_contactless_payment, 22.dp, white)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (card == null) {
                GText("Belum scan", gsp(22f, 1f), white, FontWeight.Bold)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    GText("Rp", gsp(15f, 1f), white2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = 7.dp))
                    Spacer(GlanceModifier.width(3.dp))
                    GText(
                        if (wide) W5Fmt.rupiah(card.balanceRupiah) else W5Fmt.rupiahShort(card.balanceRupiah),
                        gsp(if (wide) 34f else 30f, 1f), white, FontWeight.Bold,
                    )
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = GlanceModifier.cornerRadius(11.dp).background(cp(KartuLogic.chip(card))).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GIcon(if (card == null) R.drawable.ph_contactless_payment else R.drawable.ph_ticket, 13.dp, white)
                        Spacer(GlanceModifier.width(4.dp))
                        GText(KartuLogic.tripsText(snap), gsp(12f), white, FontWeight.Bold)
                    }
                }
                if (wide && card != null) {
                    Spacer(GlanceModifier.defaultWeight())
                    GText(KartuLogic.scanText(card, System.currentTimeMillis()), gsp(12f), white2)
                }
            }
        }
    }
}
