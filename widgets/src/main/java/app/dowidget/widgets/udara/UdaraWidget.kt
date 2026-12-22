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
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import app.dowidget.data.AirQuality
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.kartu.A6Aqi
import app.dowidget.widgets.kartu.A6Bar
import app.dowidget.widgets.kartu.A6Colors
import app.dowidget.widgets.kartu.A6Compact
import app.dowidget.widgets.kartu.A6Disc
import app.dowidget.widgets.kartu.A6Empty
import app.dowidget.widgets.kartu.A6Fmt
import app.dowidget.widgets.kartu.A6Frame
import app.dowidget.widgets.kartu.A6Header
import app.dowidget.widgets.kartu.A6Icon
import app.dowidget.widgets.kartu.A6Ink
import app.dowidget.widgets.kartu.A6Text
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6LoadSnapshot
import app.dowidget.widgets.kartu.a6OpenApp
import app.dowidget.widgets.kartu.a6Updates
import app.dowidget.widgets.kartu.a6cp
import app.dowidget.widgets.kartu.a6sp
import app.dowidget.widgets.kartu.accentP
import app.dowidget.widgets.kartu.boxP
import app.dowidget.widgets.kartu.groundP
import app.dowidget.widgets.kartu.onAccentP

/** Udara: AQI number as the hero, a six-step level bar with the current step raised, Indonesian label, PM2.5, advice. */
class UdaraWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = a6LoadSnapshot(context)
        val updates = a6Updates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            UdaraContent(snap, System.currentTimeMillis())
        }
    }
}

class UdaraWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UdaraWidget()
}

internal object UdaraLogic {
    val fam = A6Colors.Udara
    const val EMPTY = "Udara belum ada"
    const val EMPTY_CHIP = "Buka app"
    fun pm(a: AirQuality): String = A6Fmt.oneDecimal(a.pm25)
    fun icon(b: A6Aqi.Band): Int = if (b.index >= 2) R.drawable.ph_warning else R.drawable.ph_leaf
}

/** The real widget content, data in (no DoData, no clock, no network here). [now] is not needed by Udara yet. */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun UdaraContent(snap: WidgetSnapshot, now: Long) {
    val fam = UdaraLogic.fam
    val size = LocalSize.current
    val bucket = bucketFor(size)
    val click = a6OpenApp(LocalContext.current, "udara")
    val a = snap.air
    if (a == null) {
        A6Empty(bucket, size, fam.groundP, click, R.drawable.ph_wind, fam.accentP, fam.onAccentP, UdaraLogic.EMPTY, UdaraLogic.EMPTY_CHIP)
        return
    }
    val band = A6Aqi.band(a.aqi)
    val bandP = a6cp(band.color)
    val bandInk = a6cp(A6Aqi.inkDay(band), A6Aqi.inkNight(band))
    val onBand = a6cp(A6Aqi.onBand(band))
    if (A6Type.compact(bucket)) {
        A6Compact(
            bucket, size, fam.groundP, click, R.drawable.ph_wind, bandP, onBand,
            a.aqi.toString(), "AQI · " + band.label, bandInk, A6Ink.ink2,
            trailing = { Box(modifier = GlanceModifier.defaultWeight()) { LevelBar(band.index, fam.boxP) } },
        )
        return
    }
    val pad = A6Type.padDp(bucket)
    val innerW = size.width.value - 2 * pad
    val innerH = size.height.value - 2 * pad
    A6Frame(fam.groundP, click, pad.dp) {
        when (bucket) {
            WidgetSize.S4x2 -> {
                // Two balanced columns, both weighted and full height: AQI hero + level bar | advice box.
                Row(modifier = GlanceModifier.fillMaxSize()) {
                    val colW = (innerW - 12f) / 2f
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                        A6Header(R.drawable.ph_wind, bandP, band.label, bandInk)
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AqiHero(a.aqi, A6Type.fit(A6Type.hero(size.height.value), "999", colW), "AQI")
                        }
                        LevelBar(band.index, fam.boxP)
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(fam.boxP).padding(12.dp)) {
                        Column(modifier = GlanceModifier.fillMaxSize()) {
                            A6Icon(UdaraLogic.icon(band), 18.dp, bandP)
                            Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                A6Text(band.advice, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, maxLines = 2)
                            }
                            A6Text("PM2.5 " + UdaraLogic.pm(a) + " µg/m³", a6sp(A6Type.LABEL), A6Ink.ink2)
                        }
                    }
                }
            }
            WidgetSize.S4x4 -> {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    A6Header(R.drawable.ph_wind, bandP, band.label, bandInk, "PM2.5 " + UdaraLogic.pm(a))
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                        AqiHero(a.aqi, A6Type.fit(A6Type.hero(size.height.value), "999", innerW), "AQI")
                    }
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(fam.boxP).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        A6Disc(UdaraLogic.icon(band), 32.dp, 18.dp, bandP, onBand)
                        Spacer(GlanceModifier.width(10.dp))
                        A6Text(band.advice, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, modifier = GlanceModifier.defaultWeight())
                    }
                    Spacer(GlanceModifier.height(12.dp))
                    LevelBar(band.index, fam.boxP)
                    Spacer(GlanceModifier.height(6.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        A6Text(A6Aqi.bands.first().label, a6sp(A6Type.LABEL), A6Ink.ink2, modifier = GlanceModifier.defaultWeight())
                        A6Text(A6Aqi.bands.last().label, a6sp(A6Type.LABEL), A6Ink.ink2, align = TextAlign.End)
                    }
                }
            }
            else -> {
                // 2x2 (also a tall 2x2): header, centred AQI hero with its PM line, level bar footer.
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    A6Header(R.drawable.ph_wind, bandP, band.label, bandInk)
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AqiHero(a.aqi, A6Type.fit(A6Type.hero(size.height.value), "999", innerW), "AQI · PM " + UdaraLogic.pm(a))
                            if (innerH >= 200f) {
                                Spacer(GlanceModifier.height(10.dp))
                                Box(
                                    modifier = GlanceModifier.cornerRadius(12.dp).background(fam.boxP).padding(horizontal = 10.dp, vertical = 4.dp),
                                ) { A6Text(band.advice, a6sp(A6Type.LABEL), A6Ink.ink, FontWeight.Bold) }
                            }
                        }
                    }
                    LevelBar(band.index, fam.boxP)
                }
            }
        }
    }
}

/** Big AQI number with a one-line caption under it, centred. */
@Composable
private fun AqiHero(aqi: Int, heroSp: Float, caption: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        A6Text(aqi.toString(), a6sp(heroSp, 1f), A6Ink.ink, FontWeight.Bold, align = TextAlign.Center)
        A6Text(caption, a6sp(A6Type.LABEL), A6Ink.ink2, FontWeight.Medium, align = TextAlign.Center)
    }
}

/** Six colored steps spanning the width; lit up to the current band, the current one raised (solid, no thin lines). */
@Composable
private fun LevelBar(current: Int, off: ColorProvider) {
    Row(modifier = GlanceModifier.fillMaxWidth().height(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (b in A6Aqi.bands) {
            val on = b.index == current
            Box(modifier = GlanceModifier.defaultWeight().padding(horizontal = 1.5.dp), contentAlignment = Alignment.Center) {
                A6Bar(if (on) 12.dp else 6.dp, if (b.index <= current) a6cp(b.color) else off, if (on) 4.dp else 3.dp)
            }
        }
    }
}
