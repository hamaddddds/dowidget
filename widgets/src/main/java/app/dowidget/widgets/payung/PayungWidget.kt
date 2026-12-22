package app.dowidget.widgets.payung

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
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import app.dowidget.data.RainOutlook
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GBars
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GEmpty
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
import java.util.Locale

/** Bawa Payung? Big yes/no verdict, rain chance now at the origin vs later at the destination; 4x2 adds 12 hourly bars. */
class PayungWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            PayungGlance(snap)
        }
    }
}

class PayungWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PayungWidget()
}

/** Shared by the Glance widget and its Compose preview. */
internal object PayungLogic {
    val fam = W5Colors.Payung
    const val RAINY = 50
    const val EMPTY = "Cuaca belum ada"
    fun verdict(r: RainOutlook) = if (r.bringUmbrella) "Bawa" else "Aman"
    fun maxChance(r: RainOutlook) = maxOf(r.chanceNowPct, r.chanceLaterPct)
    fun hours(r: RainOutlook): List<Int> = r.hourlyPct.take(12).map { it.coerceIn(0, 100) }
    fun peakOffset(r: RainOutlook): Int = hours(r).withIndex().maxByOrNull { it.value }?.index ?: 0
    fun hourLabel(now: Long, plus: Int): String = String.format(Locale.US, "%02d", (W5Fmt.hourOf(now) + plus) % 24)
    fun barHeight(pct: Int, max: Dp): Dp = (max * (pct / 100f)).coerceAtLeast(4.dp)
    val BAR_MAX = 52.dp
}

@Composable
private fun PayungGlance(snap: WidgetSnapshot) {
    val fam = PayungLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "payung")
    val r = snap.rain
    if (r == null) {
        GEmpty(bucket, fam, click, R.drawable.ph_umbrella, PayungLogic.EMPTY)
        return
    }
    if (bucket.isCompact()) {
        GCompact(
            bucket, fam.groundP, click, R.drawable.ph_umbrella, fam.accentP, fam.onAccentP,
            PayungLogic.verdict(r), "Hujan ${PayungLogic.maxChance(r)}%",
            valueColor = if (r.bringUmbrella) fam.accentInkP else GInk.ink,
        )
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                GLabel(R.drawable.ph_umbrella, fam.accentP, "Bawa payung?")
                Spacer(GlanceModifier.height(2.dp))
                GText(PayungLogic.verdict(r), gsp(32f, 1f), if (r.bringUmbrella) fam.accentInkP else GInk.ink, FontWeight.Bold)
                Spacer(GlanceModifier.defaultWeight())
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GChance(snap.route.from.code, r.chanceNowPct, GlanceModifier.defaultWeight())
                    GIcon(R.drawable.ph_arrow_right, 12.dp, GInk.ink2)
                    Spacer(GlanceModifier.width(8.dp))
                    GChance(snap.route.to.code, r.chanceLaterPct, GlanceModifier.defaultWeight())
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    val hs = PayungLogic.hours(r)
                    val now = System.currentTimeMillis()
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GText("Per jam", gsp(12f), GInk.ink2, modifier = GlanceModifier.defaultWeight())
                        GIcon(R.drawable.ph_drop, 12.dp, fam.accentP)
                        Spacer(GlanceModifier.width(3.dp))
                        GText(PayungLogic.hourLabel(now, PayungLogic.peakOffset(r)) + ".00", gsp(12f), fam.accentInkP, FontWeight.Bold)
                    }
                    Spacer(GlanceModifier.height(6.dp))
                    if (hs.isEmpty()) {
                        Spacer(GlanceModifier.defaultWeight())
                    } else {
                        GBars(
                            heights = hs.map { PayungLogic.barHeight(it, PayungLogic.BAR_MAX) },
                            colors = hs.map { if (it >= PayungLogic.RAINY) fam.accentP else fam.boxP },
                            modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                            gap = 3.dp,
                        )
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        GText(PayungLogic.hourLabel(now, 0), gsp(10f), GInk.ink2, modifier = GlanceModifier.defaultWeight())
                        GText(PayungLogic.hourLabel(now, 6), gsp(10f), GInk.ink2, modifier = GlanceModifier.defaultWeight(), align = TextAlign.Center)
                        GText(PayungLogic.hourLabel(now, 11), gsp(10f), GInk.ink2, modifier = GlanceModifier.defaultWeight(), align = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun GChance(code: String, pct: Int, modifier: GlanceModifier) {
    val fam = PayungLogic.fam
    Column(modifier = modifier) {
        GText("$pct%", gsp(17f, 1f), if (pct >= PayungLogic.RAINY) fam.accentInkP else GInk.ink, FontWeight.Bold)
        GText(code, gsp(11f), GInk.ink2)
    }
}
