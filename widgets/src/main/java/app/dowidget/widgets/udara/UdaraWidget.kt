package app.dowidget.widgets.udara

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import app.dowidget.data.AirQuality
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.Aqi
import app.dowidget.widgets.payung.kit.GBlock
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GEmpty
import app.dowidget.widgets.payung.kit.GFrame
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** Udara: AQI number, a six-step colored level bar with the current step raised, Indonesian label, PM2.5. */
class UdaraWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            UdaraGlance(snap)
        }
    }
}

class UdaraWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UdaraWidget()
}

internal object UdaraLogic {
    val fam = W5Colors.Udara
    const val EMPTY = "Data udara belum ada"
    fun pm(a: AirQuality): String = W5Fmt.oneDecimal(a.pm25)
}

@Composable
private fun UdaraGlance(snap: WidgetSnapshot) {
    val fam = UdaraLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "udara")
    val a = snap.air
    if (a == null) {
        GEmpty(bucket, fam, click, R.drawable.ph_wind, UdaraLogic.EMPTY)
        return
    }
    val band = Aqi.band(a.aqi)
    val bandP = cp(band.color)
    val bandInk = cp(Aqi.ink(band, false), Aqi.ink(band, true))
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, click, R.drawable.ph_wind, bandP, cp(androidx.compose.ui.graphics.Color.White),
            "AQI ${a.aqi}", band.label, valueColor = bandInk)
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GIcon(R.drawable.ph_wind, 16.dp, bandP)
                    Spacer(GlanceModifier.width(6.dp))
                    GText(band.label, gsp(12f), bandInk, FontWeight.Bold)
                }
                Spacer(GlanceModifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    GText(a.aqi.toString(), gsp(32f, 1f), GInk.ink, FontWeight.Bold)
                    Spacer(GlanceModifier.width(4.dp))
                    GText("AQI", gsp(11f), GInk.ink2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = 7.dp))
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GLevelBar(band.index, GlanceModifier.defaultWeight())
                    if (!wide) {
                        Spacer(GlanceModifier.width(6.dp))
                        GText("PM " + UdaraLogic.pm(a), gsp(11f), GInk.ink2, FontWeight.Bold)
                    }
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(fam.boxP).padding(12.dp)) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        GIcon(if (band.index >= 2) R.drawable.ph_warning else R.drawable.ph_leaf, 18.dp, bandP)
                        Spacer(GlanceModifier.height(4.dp))
                        GText(band.advice, gsp(15f), GInk.ink, FontWeight.Bold, maxLines = 2)
                        Spacer(GlanceModifier.defaultWeight())
                        GText("PM2.5 " + UdaraLogic.pm(a) + " µg", gsp(11f), GInk.ink2, FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Six colored steps; the current one is taller (solid marker, no thin lines). */
@Composable
private fun GLevelBar(current: Int, modifier: GlanceModifier) {
    Row(modifier = modifier.height(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (b in Aqi.bands) {
            val on = b.index == current
            Box(modifier = GlanceModifier.defaultWeight().padding(horizontal = 1.dp)) {
                GBlock(null, if (on) 12.dp else 6.dp, if (b.index <= current) cp(b.color) else UdaraLogic.fam.boxP, if (on) 4.dp else 3.dp)
            }
        }
    }
}
