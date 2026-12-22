package app.dowidget.widgets.makan

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import app.dowidget.data.DoData
import app.dowidget.data.Settings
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
import app.dowidget.widgets.payung.kit.Meals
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Pengingat Makan: next meal and its time, three plates that tick, greeting with the nickname. */
class MakanWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(ResponsiveSizes)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadSnapshot(context)
        val updates = snapshotUpdates(context)
        val initialSettings = MakanLogic.loadSettings(context)
        val settingsUpdates = MakanLogic.settingsUpdates(context)
        provideContent {
            val snap by updates.collectAsState(initial = initial)
            val settings by settingsUpdates.collectAsState(initial = initialSettings)
            MakanGlance(snap, settings.mealTimes)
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

    /** Plate look: 0 = done (solid accent + check), 1 = the meal due now (accent ring), 2 = later / missed (box). */
    fun plateKind(s: Meals.State, k: Int): Int = when {
        s.done[k] -> 0
        s.next != null && s.next.index == s.slots[k].index && s.due -> 1
        else -> 2
    }
}

@Composable
private fun MakanGlance(snap: WidgetSnapshot, times: List<String>) {
    val fam = MakanLogic.fam
    val context = LocalContext.current
    val bucket = bucketFor(LocalSize.current)
    val click = openAppAction(context, "makan")
    val s = Meals.state(times, snap.mealsDoneToday, System.currentTimeMillis())
    if (bucket.isCompact()) {
        GCompact(bucket, fam.groundP, click, R.drawable.ph_bowl_food, fam.accentP, fam.onAccentP,
            MakanLogic.hero(s), MakanLogic.label(s))
        return
    }
    val wide = bucket.isWide()
    GFrame(fam.groundP, click) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            Column(modifier = (if (wide) GlanceModifier.width(112.dp) else GlanceModifier.fillMaxWidth()).fillMaxHeight()) {
                GLabel(R.drawable.ph_bowl_food, fam.accentP, MakanLogic.label(s))
                Spacer(GlanceModifier.height(2.dp))
                GText(MakanLogic.hero(s), gsp(32f, 1f), if (s.next == null) fam.accentInkP else GInk.ink, FontWeight.Bold)
                Spacer(GlanceModifier.defaultWeight())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val n = minOf(3, s.slots.size)
                    for (k in 0 until n) {
                        GPlate(s, k)
                        if (k < n - 1) Spacer(GlanceModifier.width(7.dp))
                    }
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(14.dp))
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(14.dp).background(fam.boxP).padding(12.dp)) {
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        GText(Meals.greeting(snap.profile.nickname, s), gsp(15f), GInk.ink, FontWeight.Bold, maxLines = 2)
                        Spacer(GlanceModifier.defaultWeight())
                        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val n = minOf(3, s.slots.size)
                            for (k in 0 until n) {
                                GBlock(null, 6.dp, if (s.done[k]) fam.accentP else fam.groundP, 3.dp, GlanceModifier.defaultWeight())
                                if (k < n - 1) Spacer(GlanceModifier.width(4.dp))
                            }
                            Spacer(GlanceModifier.width(8.dp))
                            GText("${s.doneCount}/${s.slots.size}", gsp(12f), fam.accentInkP, FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GPlate(s: Meals.State, k: Int) {
    val fam = MakanLogic.fam
    val done = s.done[k]
    val action = actionRunCallback<MarkMealAction>(
        actionParametersOf(MakanLogic.keyIndex to s.slots[k].index, MakanLogic.keyDone to !done),
    )
    val base = GlanceModifier.size(28.dp).cornerRadius(14.dp)
    when (MakanLogic.plateKind(s, k)) {
        0 -> Box(modifier = base.background(fam.accentP).clickable(action), contentAlignment = Alignment.Center) {
            GIcon(R.drawable.ph_check, 16.dp, fam.onAccentP)
        }
        1 -> Box(modifier = base.background(fam.accentP).clickable(action), contentAlignment = Alignment.Center) {
            Box(modifier = GlanceModifier.size(22.dp).cornerRadius(11.dp).background(fam.groundP), contentAlignment = Alignment.Center) {
                GIcon(R.drawable.ph_fork_knife, 12.dp, fam.accentP)
            }
        }
        else -> Box(modifier = base.background(fam.boxP).clickable(action), contentAlignment = Alignment.Center) {
            GIcon(R.drawable.ph_fork_knife, 13.dp, GInk.ink2)
        }
    }
}
