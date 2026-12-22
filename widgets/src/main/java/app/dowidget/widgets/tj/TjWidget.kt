package app.dowidget.widgets.tj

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
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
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
import app.dowidget.data.TjInfo
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.R
import app.dowidget.widgets.ResponsiveSizes
import app.dowidget.widgets.bucketFor
import app.dowidget.widgets.payung.kit.GCompact
import app.dowidget.widgets.payung.kit.GEmpty
import app.dowidget.widgets.payung.kit.GFrame
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GPill
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.TjColors
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.isCompact
import app.dowidget.widgets.payung.kit.isWide
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** TransJakarta: connecting halte, solid corridor badges, "tiap ~6 mnt". */
class TjWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            TjGlance(snap)
        }
    }
}

class TjWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TjWidget()
}

internal object TjLogic {
    val fam = W5Colors.Tj
    const val EMPTY = "Halte belum ada"

    /** Badges that fit a row of [maxSlots], with a "+n" overflow badge as the last slot when needed. */
    fun badges(routes: List<String>, maxSlots: Int, maxChars: Int): List<String> {
        val clean = routes.map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var chars = 0
        for ((i, r) in clean.withIndex()) {
            val remaining = clean.size - i
            val slotsLeft = maxSlots - out.size
            val fitsAll = remaining <= slotsLeft && chars + r.length <= maxChars
            if (fitsAll || (slotsLeft > 1 && chars + r.length + 2 <= maxChars)) {
                out.add(r); chars += r.length
            } else {
                out.add("+$remaining"); break
            }
        }
        return out
    }

    fun headway(t: TjInfo): String = t.headwayMinutes?.toString() ?: "–"
    fun busesIn30(t: TjInfo): Int = t.headwayMinutes?.takeIf { it > 0 }?.let { (30 / it).coerceIn(1, 6) } ?: 0
    fun isOverflow(b: String) = b.startsWith("+")
}

@Composable
private fun TjGlance(snap: WidgetSnapshot) {
    val fam = TjLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "tj")
    val t = snap.tj
    if (t == null) {
        GEmpty(bucket, fam, click, R.drawable.ph_bus, TjLogic.EMPTY)
        return
    }
    if (bucket.isCompact()) {
        GCompact(
            bucket, fam.groundP, click, R.drawable.ph_bus, fam.accentP, fam.onAccentP,
            t.headwayMinutes?.let { "~$it mnt" } ?: t.halteName, t.halteName,
        )
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GIcon(R.drawable.ph_bus, 16.dp, fam.accentP)
                    Spacer(GlanceModifier.width(6.dp))
                    GText(t.halteName, gsp(13f), GInk.ink, FontWeight.Bold)
                }
                Spacer(GlanceModifier.height(8.dp))
                GBadgeRow(TjLogic.badges(t.routes, if (wide) 2 else 3, if (wide) 5 else 6))
                Spacer(GlanceModifier.defaultWeight())
                Row(verticalAlignment = Alignment.Bottom) {
                    GText("tiap ~", gsp(12f), GInk.ink2, modifier = GlanceModifier.padding(bottom = 6.dp))
                    GText(TjLogic.headway(t), gsp(32f, 1f), GInk.ink, FontWeight.Bold)
                    Spacer(GlanceModifier.width(3.dp))
                    GText("mnt", gsp(12f), GInk.ink2, modifier = GlanceModifier.padding(bottom = 6.dp))
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    GText("Rute di sini", gsp(12f), GInk.ink2)
                    Spacer(GlanceModifier.height(6.dp))
                    val all = TjLogic.badges(t.routes, 6, 14)
                    GBadgeRow(all.take(3))
                    if (all.size > 3) {
                        Spacer(GlanceModifier.height(4.dp))
                        GBadgeRow(all.drop(3))
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    val n = TjLogic.busesIn30(t)
                    if (n > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // max 6 icons + 2 more children: stays under Glance's 10-children limit
                            repeat(n) { GIcon(R.drawable.ph_bus, 14.dp, fam.accentP) }
                            Spacer(GlanceModifier.width(5.dp))
                            GText("/30 mnt", gsp(11f), GInk.ink2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GBadgeRow(badges: List<String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for ((i, b) in badges.withIndex()) {
            if (TjLogic.isOverflow(b)) {
                GPill(b, TjLogic.fam.boxP, GInk.ink, 12f, 7.dp)
            } else {
                GPill(b, cp(TjColors.bg(b)), cp(TjColors.fg(b)), 12f, 7.dp)
            }
            if (i < badges.size - 1) Spacer(GlanceModifier.width(4.dp))
        }
    }
}
