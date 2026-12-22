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
import androidx.glance.unit.ColorProvider
import app.dowidget.data.Quake
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.kartu.A6Colors
import app.dowidget.widgets.kartu.A6Compact
import app.dowidget.widgets.kartu.A6Empty
import app.dowidget.widgets.kartu.A6Fmt
import app.dowidget.widgets.kartu.A6Frame
import app.dowidget.widgets.kartu.A6Header
import app.dowidget.widgets.kartu.A6Ink
import app.dowidget.widgets.kartu.A6Text
import app.dowidget.widgets.kartu.A6Type
import app.dowidget.widgets.kartu.a6LoadSnapshot
import app.dowidget.widgets.kartu.a6OpenApp
import app.dowidget.widgets.kartu.a6Updates
import app.dowidget.widgets.kartu.a6sp
import app.dowidget.widgets.kartu.accentInkP
import app.dowidget.widgets.kartu.accentP
import app.dowidget.widgets.kartu.boxP
import app.dowidget.widgets.kartu.groundP
import app.dowidget.widgets.kartu.onAccentP

/** Gempa: latest BMKG quake. Magnitude as the hero, region, depth, time; "Dirasakan" when it was felt. */
class GempaWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = a6LoadSnapshot(context)
        val updates = a6Updates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            GempaContent(snap, System.currentTimeMillis())
        }
    }
}

class GempaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GempaWidget()
}

internal object GempaLogic {
    val fam = A6Colors.Gempa
    const val EMPTY = "Belum ada data"
    const val EMPTY_CHIP = "Buka app"
    fun mag(q: Quake): String = A6Fmt.fixedOne(q.magnitude)
    fun strong(q: Quake): Boolean = q.magnitude >= 5.0
    fun label(q: Quake): String = if (q.felt) "Dirasakan" else "Gempa terkini"
    fun depth(q: Quake): String = "${q.depthKm} km"

    /** Label/value rows of the stats box, most useful first. */
    fun stats(q: Quake, now: Long): List<Pair<String, String>> = listOf(
        "Kedalaman" to depth(q),
        "Kapan" to A6Fmt.ago(q.atMillis, now),
        "Jam" to A6Fmt.clock(q.atMillis) + " WIB",
    )
}

/** The real widget content, data in (no DoData, no clock, no network here). */
@Composable
internal fun GempaContent(snap: WidgetSnapshot, now: Long) {
    val fam = GempaLogic.fam
    val size = LocalSize.current
    val bucket = bucketFor(size)
    val click = a6OpenApp(LocalContext.current, "gempa")
    val q = snap.quake
    if (q == null) {
        A6Empty(bucket, size, fam.groundP, click, R.drawable.ph_wave_sine, fam.accentP, fam.onAccentP, GempaLogic.EMPTY, GempaLogic.EMPTY_CHIP)
        return
    }
    val magInk = if (GempaLogic.strong(q)) fam.accentInkP else A6Ink.ink
    val labelInk = if (q.felt) fam.accentInkP else A6Ink.ink2
    if (A6Type.compact(bucket)) {
        A6Compact(
            bucket, size, fam.groundP, click, R.drawable.ph_wave_sine, fam.accentP, fam.onAccentP,
            "M" + GempaLogic.mag(q), q.region, magInk, A6Ink.ink2,
            trailing = { A6Text(A6Fmt.agoShort(q.atMillis, now), a6sp(A6Type.LABEL), A6Ink.ink2, FontWeight.Bold, align = TextAlign.End) },
        )
        return
    }
    val pad = A6Type.padDp(bucket)
    val innerW = size.width.value - 2 * pad
    val innerH = size.height.value - 2 * pad
    A6Frame(fam.groundP, click, pad.dp) {
        when (bucket) {
            WidgetSize.S4x2 -> {
                // Header, then two balanced columns (magnitude | stats box), region footer.
                val roomy = innerH >= 120f
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    A6Header(R.drawable.ph_wave_sine, fam.accentP, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now))
                    Spacer(GlanceModifier.height(8.dp))
                    Row(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) {
                            MagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(size.height.value), "M4,8", (innerW - 12f) / 2f), magInk)
                        }
                        Spacer(GlanceModifier.width(12.dp))
                        Column(
                            modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(fam.boxP)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            val rows = GempaLogic.stats(q, now).take(if (roomy) 3 else 2)
                            rows.forEachIndexed { i, (label, value) ->
                                if (i > 0) Spacer(GlanceModifier.defaultWeight())
                                StatRow(label, value)
                            }
                        }
                    }
                    Spacer(GlanceModifier.height(8.dp))
                    A6Text(q.region, a6sp(A6Type.LABEL), A6Ink.ink, FontWeight.Bold)
                }
            }
            WidgetSize.S4x4 -> {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    A6Header(R.drawable.ph_wave_sine, fam.accentP, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now))
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            MagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(size.height.value), "M4,8", innerW), magInk)
                            A6Text(q.region, a6sp(A6Type.BODY), A6Ink.ink, FontWeight.Bold, maxLines = 2, align = TextAlign.Center)
                        }
                    }
                    Column(
                        modifier = GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(fam.boxP).padding(12.dp),
                    ) {
                        GempaLogic.stats(q, now).forEachIndexed { i, (label, value) ->
                            if (i > 0) Spacer(GlanceModifier.height(8.dp))
                            StatRow(label, value)
                        }
                    }
                }
            }
            else -> {
                // 2x2: header (felt + time ago), centred magnitude with depth, region footer.
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    A6Header(R.drawable.ph_wave_sine, fam.accentP, GempaLogic.label(q), labelInk, A6Fmt.agoShort(q.atMillis, now))
                    Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            MagHero(GempaLogic.mag(q), A6Type.fit(A6Type.hero(size.height.value), "M4,8", innerW), magInk)
                            A6Text("Dalam " + GempaLogic.depth(q), a6sp(A6Type.LABEL), A6Ink.ink2, align = TextAlign.Center)
                        }
                    }
                    A6Text(q.region, a6sp(A6Type.LABEL), A6Ink.ink, FontWeight.Bold)
                }
            }
        }
    }
}

/** "M" in body size next to the magnitude in hero size, bottoms aligned. */
@Composable
private fun MagHero(mag: String, heroSp: Float, color: ColorProvider) {
    Row(verticalAlignment = Alignment.Bottom) {
        A6Text("M", a6sp(A6Type.BODY, 1f), A6Ink.ink2, FontWeight.Bold, modifier = GlanceModifier.padding(bottom = (heroSp * 0.14f).dp))
        Spacer(GlanceModifier.width(2.dp))
        A6Text(mag, a6sp(heroSp, 1f), color, FontWeight.Bold)
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        A6Text(label, a6sp(A6Type.LABEL), A6Ink.ink2, modifier = GlanceModifier.defaultWeight())
        A6Text(value, a6sp(A6Type.LABEL), A6Ink.ink, FontWeight.Bold, align = TextAlign.End)
    }
}
