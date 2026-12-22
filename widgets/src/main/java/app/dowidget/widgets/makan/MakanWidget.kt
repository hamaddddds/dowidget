package app.dowidget.widgets.makan

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import app.dowidget.data.DoData
import app.dowidget.data.Settings
import app.dowidget.design.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.payung.kit.GBlock
import app.dowidget.widgets.payung.kit.GIcon
import app.dowidget.widgets.payung.kit.GInk
import app.dowidget.widgets.payung.kit.GText
import app.dowidget.widgets.payung.kit.Meals
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import app.dowidget.widgets.payung.kit.W5Layout
import app.dowidget.widgets.payung.kit.WCol
import app.dowidget.widgets.payung.kit.WCompact
import app.dowidget.widgets.payung.kit.WFooter
import app.dowidget.widgets.payung.kit.WFrame
import app.dowidget.widgets.payung.kit.WFrameRow
import app.dowidget.widgets.payung.kit.WHeader
import app.dowidget.widgets.payung.kit.WHero
import app.dowidget.widgets.payung.kit.WHeroText
import app.dowidget.widgets.payung.kit.accentInkP
import app.dowidget.widgets.payung.kit.accentP
import app.dowidget.widgets.payung.kit.boxP
import app.dowidget.widgets.payung.kit.groundP
import app.dowidget.widgets.payung.kit.gsp
import app.dowidget.widgets.payung.kit.loadSnapshot
import app.dowidget.widgets.payung.kit.onAccentP
import app.dowidget.widgets.payung.kit.openAppAction
import app.dowidget.widgets.payung.kit.rememberRoom
import app.dowidget.widgets.payung.kit.snapshotUpdates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Pengingat Makan: next meal and its time, three plates that tick, greeting with the nickname. SizeMode.Exact. */
class MakanWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        val initialSettings = MakanLogic.loadSettings(context)
        val settingsUpdates = MakanLogic.settingsUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            val settings by settingsUpdates.collectAsState(initial = initialSettings)
            MakanContent(Meals.state(settings.mealTimes, snap.mealsDoneToday, System.currentTimeMillis()), snap.profile.nickname)
        }
    }
}

class MakanWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MakanWidget()
}

/** Tap on a plate: ticks or unticks that meal, then redraws every Makan widget. */
class MarkMealAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val index = parameters[MakanLogic.keyIndex] ?: return
        val done = parameters[MakanLogic.keyDone] ?: true
        try { DoData.get(context).stores.markMeal(index, done) } catch (e: Exception) { return }
        if (done) MakanReminders.dismiss(context, index)
        MakanWidget().updateAll(context)
    }
}

internal object MakanLogic {
    val fam = W5Colors.Makan
    val keyIndex = ActionParameters.Key<Int>("meal_index")
    val keyDone = ActionParameters.Key<Boolean>("meal_done")
    val PLATE: Dp = 28.dp
    val PLATE_BIG: Dp = 36.dp

    suspend fun loadSettings(context: Context): Settings =
        try { withTimeoutOrNull(2_000) { DoData.get(context).stores.settings.first() } ?: Settings() } catch (e: Exception) { Settings() }

    fun settingsUpdates(context: Context): Flow<Settings> =
        try { DoData.get(context).stores.settings.catch { } } catch (e: Exception) { emptyFlow() }

    fun label(s: Meals.State): String = when {
        s.next == null -> "Hari ini"
        s.tomorrow -> "Besok " + s.next.name.lowercase()
        else -> s.next.name
    }

    fun hero(s: Meals.State): String = s.next?.let { W5Fmt.hm(it.minutes) } ?: "${s.doneCount}/${s.slots.size}"
    fun count(s: Meals.State): String = "${s.doneCount}/${s.slots.size}"
    fun allDone(s: Meals.State): Boolean = s.next == null
    fun shown(s: Meals.State): Int = minOf(3, s.slots.size)

    /** Plate look: 0 = done (solid accent + check), 1 = the meal due now (accent ring), 2 = later / missed (box). */
    fun plateKind(s: Meals.State, k: Int): Int = when {
        s.done[k] -> 0
        s.next != null && s.next.index == s.slots[k].index && s.due -> 1
        else -> 2
    }

    /** Hero band in a column with header + plates footer. */
    fun band(innerH: Dp): Dp = innerH - W5Layout.HEADER_H - PLATE - W5Layout.GAP * 2

    /** 4x4: time band and greeting band share what is left after header and the plates-with-times row. */
    fun tallBand(innerH: Dp): Dp = (innerH - W5Layout.HEADER_H - PLATE_BIG - 20.dp - W5Layout.GAP * 3) / 2

    /** Hero size; the all-done state puts a check icon before "3/3". */
    fun heroSp(s: Meals.State, w: Dp, band: Dp): Float =
        W5Layout.heroSp(if (allDone(s)) w * 0.7f else w, band, hero(s).length)
}

@Composable
internal fun MakanContent(s: Meals.State, nickname: String) {
    val fam = MakanLogic.fam
    val context = LocalContext.current
    val room = rememberRoom()
    val bucket = room.bucket
    val inner = room.inner
    val click = openAppAction(context, "makan")
    when (bucket) {
        WidgetSize.S1x1, WidgetSize.S2x1, WidgetSize.S4x1 -> WCompact(
            bucket, room.size, fam.groundP, click, R.drawable.ph_bowl_food, fam.accentP, fam.onAccentP,
            MakanLogic.hero(s), MakanLogic.label(s),
            valueColor = if (MakanLogic.allDone(s)) fam.accentInkP else GInk.ink,
            trailing = {
                Spacer(GlanceModifier.defaultWeight())
                for (k in 0 until MakanLogic.shown(s)) {
                    if (k > 0) Spacer(GlanceModifier.width(8.dp))
                    Plate(s, k, MakanLogic.PLATE)
                }
            },
        )
        WidgetSize.S2x2 -> WFrame(fam.groundP, click, bucket) { TimeColumn(s, inner.width, inner.height) }
        WidgetSize.S4x2 -> WFrameRow(fam.groundP, click, bucket) {
            WCol { TimeColumn(s, (inner.width - 14.dp) / 2, inner.height) }
            Spacer(GlanceModifier.width(14.dp))
            WCol { GreetingBox(s, nickname) }
        }
        WidgetSize.S4x4 -> WFrame(fam.groundP, click, bucket) {
            WHeader(R.drawable.ph_bowl_food, fam.accentP, MakanLogic.label(s), trailing = { Count(s) })
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero { TimeHero(s, inner.width, MakanLogic.tallBand(inner.height)) }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WHero {
                GText(
                    Meals.greeting(nickname, s), gsp(W5Layout.STAT), GInk.ink, FontWeight.Bold,
                    maxLines = 2, align = TextAlign.Center,
                )
            }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            WFooter {
                for (k in 0 until MakanLogic.shown(s)) {
                    Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Plate(s, k, MakanLogic.PLATE_BIG)
                        Spacer(GlanceModifier.height(4.dp))
                        GText(W5Fmt.hm(s.slots[k].minutes), gsp(W5Layout.SMALL), GInk.ink2, FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** Header (meal + count) / time hero / three plates spread across: the whole 2x2, or the left of 4x2. */
@Composable
private fun ColumnScope.TimeColumn(s: Meals.State, w: Dp, innerH: Dp) {
    WHeader(R.drawable.ph_bowl_food, MakanLogic.fam.accentP, MakanLogic.label(s), trailing = { Count(s) })
    Spacer(GlanceModifier.height(W5Layout.GAP))
    WHero { TimeHero(s, w, MakanLogic.band(innerH)) }
    Spacer(GlanceModifier.height(W5Layout.GAP))
    PlatesRow(s)
}

@Composable
private fun TimeHero(s: Meals.State, w: Dp, band: Dp) {
    val fam = MakanLogic.fam
    val sp = MakanLogic.heroSp(s, w, band)
    if (MakanLogic.allDone(s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GIcon(R.drawable.ph_check_circle, (sp * 0.9f).dp.coerceIn(18.dp, 52.dp), fam.accentP)
            Spacer(GlanceModifier.width(8.dp))
            WHeroText(MakanLogic.hero(s), sp, fam.accentInkP)
        }
    } else {
        WHeroText(MakanLogic.hero(s), sp, if (s.due) fam.accentInkP else GInk.ink)
    }
}

@Composable
private fun Count(s: Meals.State) {
    GText(MakanLogic.count(s), gsp(W5Layout.SMALL), MakanLogic.fam.accentInkP, FontWeight.Bold)
}

/** Plates spread evenly over the full width (each in an equal cell). */
@Composable
private fun PlatesRow(s: Meals.State) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (k in 0 until MakanLogic.shown(s)) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) { Plate(s, k, MakanLogic.PLATE) }
        }
    }
}

/** Right column of 4x2: tinted box with the greeting centred and the day's progress segments at the bottom. */
@Composable
private fun GreetingBox(s: Meals.State, nickname: String) {
    val fam = MakanLogic.fam
    Box(modifier = GlanceModifier.fillMaxSize().cornerRadius(14.dp).background(fam.boxP).padding(12.dp)) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            WHero(Alignment.CenterStart) {
                GText(Meals.greeting(nickname, s), gsp(W5Layout.STAT), GInk.ink, FontWeight.Bold, maxLines = 3)
            }
            Spacer(GlanceModifier.height(W5Layout.GAP))
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (k in 0 until MakanLogic.shown(s)) {
                    if (k > 0) Spacer(GlanceModifier.width(4.dp))
                    GBlock(null, 6.dp, if (s.done[k]) fam.accentP else fam.groundP, 3.dp, GlanceModifier.defaultWeight())
                }
                Spacer(GlanceModifier.width(8.dp))
                Count(s)
            }
        }
    }
}

@Composable
private fun Plate(s: Meals.State, k: Int, size: Dp) {
    val fam = MakanLogic.fam
    val done = s.done[k]
    val action = actionRunCallback<MarkMealAction>(
        actionParametersOf(MakanLogic.keyIndex to s.slots[k].index, MakanLogic.keyDone to !done),
    )
    val base = GlanceModifier.size(size).cornerRadius(size / 2)
    when (MakanLogic.plateKind(s, k)) {
        0 -> Box(modifier = base.background(fam.accentP).clickable(action), contentAlignment = Alignment.Center) {
            GIcon(R.drawable.ph_check, size * 0.57f, fam.onAccentP)
        }
        1 -> Box(modifier = base.background(fam.accentP).clickable(action), contentAlignment = Alignment.Center) {
            Box(modifier = GlanceModifier.size(size - 6.dp).cornerRadius((size - 6.dp) / 2).background(fam.groundP), contentAlignment = Alignment.Center) {
                GIcon(R.drawable.ph_fork_knife, size * 0.43f, fam.accentP)
            }
        }
        else -> Box(modifier = base.background(fam.boxP).clickable(action), contentAlignment = Alignment.Center) {
            GIcon(R.drawable.ph_fork_knife, size * 0.46f, GInk.ink2)
        }
    }
}
