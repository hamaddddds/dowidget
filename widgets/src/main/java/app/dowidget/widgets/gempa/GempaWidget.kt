package app.dowidget.widgets.gempa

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
import androidx.glance.text.TextAlign
import app.dowidget.data.Quake
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GEmpty
import app.dowidget.widgets.payung.kit.GFrame
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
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

/** Gempa: latest BMKG quake. Magnitude big, region, depth, time ago; "Terasa" when it was felt. */
class GempaWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            GempaGlance(snap)
        }
    }
}

class GempaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GempaWidget()
}

internal object GempaLogic {
    val fam = W5Colors.Gempa
    const val EMPTY = "Belum ada data gempa"
    fun mag(q: Quake): String = W5Fmt.oneDecimal(q.magnitude)
    fun strong(q: Quake): Boolean = q.magnitude >= 5.0
    fun label(q: Quake): String = if (q.felt) "Terasa" else "Gempa"
}

@Composable
private fun GempaGlance(snap: WidgetSnapshot) {
    val fam = GempaLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "gempa")
    val q = snap.quake
    if (q == null) {
        GEmpty(bucket, fam, click, R.drawable.ph_wave_sine, GempaLogic.EMPTY)
        return
    }
    val now = System.currentTimeMillis()
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, click, R.drawable.ph_wave_sine, fam.accentP, fam.onAccentP,
            "M" + GempaLogic.mag(q), q.region)
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GIcon(R.drawable.ph_wave_sine, 16.dp, fam.accentP)
                    Spacer(GlanceModifier.width(6.dp))
                    GText(GempaLogic.label(q), gsp(12f), if (q.felt) fam.accentInkP else GInk.ink2, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                    if (!wide) GText(W5Fmt.agoShort(q.atMillis, now), gsp(12f), GInk.ink2)
                }
                Spacer(GlanceModifier.height(2.dp))
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    GText("M", gsp(15f, 1f), GInk.ink2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = 7.dp))
                    Spacer(GlanceModifier.width(2.dp))
                    GText(GempaLogic.mag(q), gsp(32f, 1f), if (GempaLogic.strong(q)) fam.accentInkP else GInk.ink, FontWeight.Bold)
                    if (!wide) {
                        Spacer(GlanceModifier.defaultWeight())
                        Column(modifier = GlanceModifier.padding(bottom = 6.dp), horizontalAlignment = Alignment.End) {
                            GText(q.depthKm.toString(), gsp(15f, 1f), GInk.ink, FontWeight.Bold, align = TextAlign.End)
                            GText("km", gsp(11f), GInk.ink2, align = TextAlign.End)
                        }
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                GText(q.region, gsp(13f), GInk.ink, FontWeight.Bold)
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(fam.boxP).padding(10.dp)) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        GText("Kedalaman", gsp(11f), GInk.ink2)
                        GText("${q.depthKm} km", gsp(17f, 1f), GInk.ink, FontWeight.Bold)
                        Spacer(GlanceModifier.defaultWeight())
                        GText("Jam " + W5Fmt.clock(q.atMillis), gsp(11f), GInk.ink2)
                        GText(W5Fmt.ago(q.atMillis, now), gsp(13f), GInk.ink, FontWeight.Bold)
                    }
                }
            }
        }
    }
}
