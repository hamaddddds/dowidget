package app.dowidget.widgets.tj

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import app.dowidget.data.TjInfo
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.TjColors
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.WCol
import app.dowidget.widgets.payung.kit.WCompact
import app.dowidget.widgets.payung.kit.WEmpty
import app.dowidget.widgets.payung.kit.WFooter
import app.dowidget.widgets.payung.kit.WFrame
import app.dowidget.widgets.payung.kit.WFrameRow
import app.dowidget.widgets.payung.kit.WHeader
import app.dowidget.widgets.payung.kit.WHero
import app.dowidget.widgets.payung.kit.WHeroText
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.cp
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.rememberRoom
import app.dowidget.widgets.payung.kit.snapshotUpdates

/** TransJakarta: connecting halte, solid corridor badges, "tiap ~6 mnt" and buses per half hour. SizeMode.Exact. */
class TjWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            TjContent(snap.tj)
        }
    }
}

class TjWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TjWidget()
}

internal object TjLogic {
    val fam = W5Colors.Tj
    const val TITLE = "TransJakarta"
    const val EMPTY = "Halte belum ada"
    const val EMPTY_CHIP = "Atur rute"
    val BADGE_H: Dp = 24.dp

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

    /** Badges for one row of width [w]: 13 sp bold is about 8 dp a character, a badge adds 16 dp padding + 4 dp gap. */
    fun badgesFor(routes: List<String>, w: Dp, maxSlots: Int = 5): List<String> {
        val slots = (w.value / 38f).toInt().coerceIn(2, maxSlots)
        val chars = ((w.value - slots * 20f) / 8f).toInt().coerceAtLeast(slots)
        return badges(routes, slots, chars)
    }

    /** Two rows of badges for width [w] (4x2 right column, 4x4). */
    fun badgeRows(routes: List<String>, w: Dp): List<List<String>> {
        val first = badgesFor(routes, w)
        if (first.none { isOverflow(it) }) return listOf(first)
        val shown = first.dropLast(1)
        val rest = routes.map { it.trim() }.filter { it.isNotEmpty() }.drop(shown.size)
        return listOf(shown, badgesFor(rest, w))
    }

    fun headway(t: TjInfo): String = t.headwayMinutes?.toString() ?: "–"
    fun compactValue(t: TjInfo): String = t.headwayMinutes?.let { "~$it mnt" } ?: t.halteName
    fun busesIn30(t: TjInfo): Int = t.headwayMinutes?.takeIf { it > 0 }?.let { (30 / it).coerceIn(1, 6) } ?: 0
    fun isOverflow(b: String) = b.startsWith("+")

    /** Hero band for a column with header + footer row. */
    fun band(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - BADGE_H - W5Layout.GAP * 2

    /** "tiap ~" goes before the number only when the column is wide enough. */
    fun showPrefix(w: Dp): Boolean = w >= 150.dp

    /** Hero size for the headway number; "mnt" (and "tiap ~") sit beside it. */
    fun heroSp(t: TjInfo, w: Dp, band: Dp): Float =
        W5Layout.heroSp(w - (if (showPrefix(w)) 84.dp else 40.dp), band, headway(t).length.coerceAtLeast(2))

    /** 4x4: headway band and badge band share what is left after header and buses row. */
    fun tallBand(innerH: Dp): Dp = (innerH - W5Layout.HEADER_H - BADGE_H - W5Layout.GAP * 3) / 2
}

@Composable
internal fun TjContent(t: TjInfo?) {
    val fam = TjLogic.fam
    val context = LocalContext.current
    val room = rememberRoom()
    val bucket = room.bucket
    val inner = room.inner
    val click = openAppAction(context, "tj")
    if (t == null) {
        WEmpty(bucket, room.size, fam, click, R.drawable.ph_bus, TjLogic.TITLE, TjLogic.EMPTY, TjLogic.EMPTY_CHIP)
        return
    }
    when (bucket) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> WCompact(
            bucket, room.size, fam.groundP, click, R.drawable.ph_bus, fam.accentP, fam.onAccentP,
            TjLogic.compactValue(t), t.halteName,
            trailing = {
                Spacer(GlanceModifier.defaultWeight())
                BadgeRow(TjLogic.badgesFor(t.routes, inner.width * 0.4f, 3))
            },
        )
        WidgetSize.S2x2 -> WFrame(fam.groundP, click, bucket) {
            WHeader(R.drawable.ph_bus, fam.accentP, t.halteName, GInk.ink)
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { HeadwayHero(t, inner.width, TjLogic.band(inner.height)) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WFooter(align = Alignment.CenterHorizontally) { BadgeRow(TjLogic.badgesFor(t.routes, inner.width)) }
        }
        WidgetSize.S4x2 -> {
            val colW = (inner.width - 14.dp) / 2
            WFrameRow(fam.groundP, click, bucket) {
                WCol {
                    WHeader(R.drawable.ph_bus, fam.accentP, t.halteName, GInk.ink)
                    Spacer(GlanceModifier.height(W5Layout.GAP))
                    WHero { HeadwayHero(t, colW, TjLogic.band(inner.height)) }
                    Spacer(GlanceModifier.height(W5Layout.GAP))
                    BusesRow(t)
                }
                Spacer(GlanceModifier.width(14.dp))
                WCol { RoutesColumn(t, colW) }
            }
        }
        WidgetSize.S4x4 -> WFrame(fam.groundP, click, bucket) {
            val band = TjLogic.tallBand(inner.height)
            WHeader(R.drawable.ph_bus, fam.accentP, t.halteName, GInk.ink)
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { HeadwayHero(t, inner.width, band) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { BadgeGrid(TjLogic.badgeRows(t.routes, inner.width)) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            BusesRow(t)
        }
    }
}

/** "tiap ~ 6 mnt": the number is the hero, sized from the band. */
@Composable
private fun HeadwayHero(t: TjInfo, w: Dp, band: Dp) {
    val sp = TjLogic.heroSp(t, w, band)
    val drop = (sp * 0.16f).dp
    val small = gsp(W5Layout.SMALL)
    Row(verticalAlignment = Alignment.Bottom) {
        if (TjLogic.showPrefix(w)) {
            GText("tiap ~", small, GInk.ink2, FontWeight.Medium, GlanceModifier.padding(bottom = drop))
            Spacer(GlanceModifier.width(4.dp))
        }
        WHeroText(TjLogic.headway(t), sp, GInk.ink)
        Spacer(GlanceModifier.width(4.dp))
        GText("mnt", small, GInk.ink2, FontWeight.Medium, GlanceModifier.padding(bottom = drop))
    }
}

/** Right column of 4x2: "Rute di sini" header, badge grid centred in the rest. */
@Composable
private fun ColumnScope.RoutesColumn(t: TjInfo, w: Dp) {
    WHeader(R.drawable.ph_path, TjLogic.fam.accentP, "Rute di sini")
    Spacer(GlanceModifier.height(W5Layout.GAP))
    WHero { BadgeGrid(TjLogic.badgeRows(t.routes, w)) }
}

@Composable
private fun BadgeGrid(rows: List<List<String>>) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        for ((i, row) in rows.withIndex()) {
            if (i > 0) Spacer(GlanceModifier.height(6.dp))
            BadgeRow(row)
        }
    }
}

@Composable
internal fun BadgeRow(badges: List<String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for ((i, b) in badges.take(5).withIndex()) {
            if (i > 0) Spacer(GlanceModifier.width(4.dp))
            Badge(b)
        }
    }
}

@Composable
private fun Badge(b: String) {
    val over = TjLogic.isOverflow(b)
    Box(
        modifier = GlanceModifier.height(TjLogic.BADGE_H).cornerRadius(12.dp)
            .background(if (over) TjLogic.fam.boxP else cp(TjColors.bg(b))).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        GText(b, gsp(W5Layout.SMALL, 1.1f), if (over) GInk.ink else cp(TjColors.fg(b)), FontWeight.Bold)
    }
}

/** Buses in the next half hour as icons + "/30 mnt" (at most 6 icons: stays under Glance's 10 children). */
@Composable
private fun BusesRow(t: TjInfo) {
    val n = TjLogic.busesIn30(t)
    Row(modifier = GlanceModifier.height(TjLogic.BADGE_H), verticalAlignment = Alignment.CenterVertically) {
        if (n == 0) {
            GText("Jadwal belum ada", gsp(W5Layout.SMALL), GInk.ink2, FontWeight.Medium)
        } else {
            for (i in 0 until n) GIcon(R.drawable.ph_bus, 16.dp, TjLogic.fam.accentP)
            Spacer(GlanceModifier.width(6.dp))
            GText("/30 mnt", gsp(W5Layout.SMALL), GInk.ink2, FontWeight.Medium)
        }
    }
}
