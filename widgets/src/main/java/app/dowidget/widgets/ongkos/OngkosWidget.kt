package app.dowidget.widgets.ongkos

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GBlock
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GFrame
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GLabel
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.accentInkP
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** Ongkos: this week's fare total and trips; 4x2 adds Monday-Sunday bars from the KMT scan history. */
class OngkosWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            OngkosGlance(snap)
        }
    }
}

class OngkosWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OngkosWidget()
}

internal object OngkosLogic {
    val fam = W5Colors.Ongkos
    val BAR_MAX = 46.dp
    fun total(s: WidgetSnapshot) = W5Fmt.rupiahShort(s.weekFareRupiah)
    fun trips(s: WidgetSnapshot) = "${s.weekTrips}× naik"
    fun days(s: WidgetSnapshot, now: Long): List<Int> = W5Fmt.weekBars(s.card?.history.orEmpty(), now)
    fun barHeight(v: Int, max: Int): Dp = if (v <= 0 || max <= 0) 5.dp else (BAR_MAX * (v.toFloat() / max)).coerceAtLeast(8.dp)
}

@Composable
private fun OngkosGlance(snap: WidgetSnapshot) {
    val fam = OngkosLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "ongkos")
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, click, R.drawable.ph_coins, fam.accentP, fam.onAccentP,
            "Rp" + OngkosLogic.total(snap), OngkosLogic.trips(snap))
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                GLabel(R.drawable.ph_coins, fam.accentP, "Minggu ini")
                Spacer(GlanceModifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    GText("Rp", gsp(13f, 1f), GInk.ink2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = 7.dp))
                    Spacer(GlanceModifier.width(2.dp))
                    GText(OngkosLogic.total(snap), gsp(32f, 1f), GInk.ink, FontWeight.Bold)
                }
                Spacer(GlanceModifier.defaultWeight())
                Box(modifier = GlanceModifier.cornerRadius(11.dp).background(fam.boxP).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GIcon(R.drawable.ph_ticket, 13.dp, fam.accentInkP)
                        Spacer(GlanceModifier.width(4.dp))
                        GText(OngkosLogic.trips(snap), gsp(12f), GInk.ink, FontWeight.Bold)
                    }
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                val now = System.currentTimeMillis()
                val days = OngkosLogic.days(snap, now)
                val max = days.maxOrNull() ?: 0
                val today = W5Fmt.todayIndex(now)
                Row(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.Bottom) {
                    for (d in 0 until 7) {
                        Column(
                            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                                GBlock(null, OngkosLogic.barHeight(days[d], max), if (days[d] > 0) fam.accentP else fam.boxP, 4.dp)
                            }
                            Spacer(GlanceModifier.height(4.dp))
                            GText(
                                W5Fmt.weekLetters[d], gsp(10f),
                                if (d == today) GInk.ink else GInk.ink2,
                                if (d == today) FontWeight.Bold else FontWeight.Medium,
                                align = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
