package app.dowidget.widgets.stack

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.fillMaxSize
import app.dowidget.data.DoData
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.R
import app.dowidget.widgets.WidgetSize
import app.dowidget.widgets.dpSize
import app.dowidget.widgets.krl.KrlFmt
import app.dowidget.widgets.krl.KrlMode
import app.dowidget.widgets.krl.KrlTicker
import app.dowidget.widgets.krl.KrlUi
import app.dowidget.widgets.krl.krlUi
import app.dowidget.widgets.krl.loadSettings
import app.dowidget.widgets.krl.loadSnapshot
import app.dowidget.widgets.krl.openAppIntent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tumpuk: DoWidget's own widget stack for launchers that cannot stack widgets (Samsung One UI can; most others can't).
 *
 * Android 12+: a classic StackView (swipe up/down, the launcher auto-advances it via autoAdvanceViewId) filled with
 * RemoteCollectionItems, so no RemoteViewsService is needed. Below 12: a ViewFlipper that cycles every 5 s
 * (collection adapters do not bind reliably when nested inside Glance's own views there).
 * With "Kurangi gerak" on, the still layouts are used: no auto-advance, no auto-flip.
 *
 * Cards: KRL (live countdown), Bawa Payung?, Pengingat Makan; each a plain RemoteViews card in the DoWidget look.
 * The app pins this widget through [TumpukPinReceiver].
 */
class TumpukWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(WidgetSize.S2x2.dpSize, WidgetSize.S4x2.dpSize))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = loadSnapshot(context)
        val firstSettings = loadSettings(context)
        KrlTicker.schedule(context, first, System.currentTimeMillis())
        val snapshots: Flow<WidgetSnapshot> = safeFlow { DoData.get(context).snapshots.snapshot }
        val settingsFlow: Flow<Settings> = safeFlow { DoData.get(context).stores.settings }
        provideContent {
            val snap by remember { snapshots }.collectAsState(initial = first)
            val settings by remember { settingsFlow }.collectAsState(initial = firstSettings)
            val tick = currentState<Preferences>()[KrlTicker.Tick] ?: 0L
            val now = maxOf(System.currentTimeMillis(), tick)
            val ctx = LocalContext.current
            LaunchedEffect(snap.updatedAtMillis, now / 60_000L) {
                KrlTicker.schedule(ctx, snap, System.currentTimeMillis())
            }
            val wide = LocalSize.current.width >= 250.dp
            AndroidRemoteViews(TumpukViews.build(ctx, snap, settings, wide, now), GlanceModifier.fillMaxSize())
        }
    }

    private inline fun <T> safeFlow(make: () -> Flow<T>): Flow<T> =
        try {
            make().catch { }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            emptyFlow()
        }
}

/** Kept a GlanceAppWidgetReceiver: the app pins Tumpuk with requestPinGlanceAppWidget. */
class TumpukPinReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TumpukWidget()
}

internal object TumpukViews {

    fun build(context: Context, snap: WidgetSnapshot, settings: Settings, wide: Boolean, now: Long): RemoteViews {
        val cards = listOf(
            krlCard(context, krlUi(snap, now), wide),
            payungCard(context, snap, wide),
            makanCard(context, snap, settings, wide),
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stack(context, cards, settings.reduceMotion)
        else flipper(context, cards, settings.reduceMotion)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun stack(context: Context, cards: List<RemoteViews>, reduce: Boolean): RemoteViews {
        val layout = if (reduce) R.layout.tumpuk_stack_still else R.layout.tumpuk_stack
        val stackId = if (reduce) R.id.tumpuk_stack_still else R.id.tumpuk_stack
        val rv = RemoteViews(context.packageName, layout)
        val items = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(cards.size)
        cards.forEachIndexed { i, card ->
            card.setOnClickFillInIntent(R.id.tumpuk_card_root, Intent().putExtra(EXTRA_CARD, i))
            items.addItem((i + 1).toLong(), card)
        }
        rv.setRemoteAdapter(stackId, items.build())
        rv.setPendingIntentTemplate(
            stackId,
            PendingIntent.getActivity(
                context, 4201, openAppIntent(context, "tumpuk"),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        return rv
    }

    private fun flipper(context: Context, cards: List<RemoteViews>, reduce: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, if (reduce) R.layout.tumpuk_flipper_still else R.layout.tumpuk_flipper_auto)
        val open = PendingIntent.getActivity(
            context, 4202, openAppIntent(context, "tumpuk"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.removeAllViews(R.id.tumpuk_flipper)
        for (card in cards) {
            card.setOnClickPendingIntent(R.id.tumpuk_card_root, open)
            rv.addView(R.id.tumpuk_flipper, card)
        }
        return rv
    }

    // ------------------------------------------------------------ cards

    fun krlCard(context: Context, ui: KrlUi, wide: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.tumpuk_card_krl)
        rv.setTextViewText(R.id.tk_krl_to, ui.toName)
        val next = ui.next
        if (ui.mode == KrlMode.Countdown && next != null) {
            rv.setViewVisibility(R.id.tk_krl_chrono, View.VISIBLE)
            rv.setViewVisibility(R.id.tk_krl_hero, View.GONE)
            val base = SystemClock.elapsedRealtime() + (next.departAtMillis - System.currentTimeMillis())
            rv.setChronometer(R.id.tk_krl_chrono, base, "%s", true)
            rv.setChronometerCountDown(R.id.tk_krl_chrono, true)
        } else {
            rv.setViewVisibility(R.id.tk_krl_chrono, View.GONE)
            rv.setViewVisibility(R.id.tk_krl_hero, View.VISIBLE)
            rv.setTextViewText(R.id.tk_krl_hero, ui.heroText)
        }
        rv.setTextViewText(R.id.tk_krl_sub, ui.caption)
        rv.setViewVisibility(R.id.tk_krl_side, if (wide) View.VISIBLE else View.GONE)
        val later = ui.later.joinToString("\n") { KrlFmt.clock(it.departAtMillis) }
        rv.setTextViewText(R.id.tk_krl_next, later.ifEmpty { "Ini yang\nterakhir" })
        rv.setContentDescription(R.id.tumpuk_card_root, "KRL ke ${ui.toName}, ${ui.caption}")
        return rv
    }

    fun payungCard(context: Context, snap: WidgetSnapshot, wide: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.tumpuk_card_payung)
        val c = payungCopy(snap)
        rv.setTextViewText(R.id.tk_pay_verdict, c.verdict)
        rv.setTextViewText(R.id.tk_pay_hero, c.hero)
        rv.setTextViewText(R.id.tk_pay_sub, c.sub)
        rv.setViewVisibility(R.id.tk_pay_sub, if (wide) View.GONE else View.VISIBLE)
        rv.setViewVisibility(R.id.tk_pay_side, if (wide) View.VISIBLE else View.GONE)
        rv.setTextViewText(R.id.tk_pay_a_label, c.aLabel)
        rv.setTextViewText(R.id.tk_pay_a, c.a)
        rv.setTextViewText(R.id.tk_pay_b_label, c.bLabel)
        rv.setTextViewText(R.id.tk_pay_b, c.b)
        rv.setContentDescription(R.id.tumpuk_card_root, "Payung: ${c.verdict}, ${c.sub}")
        return rv
    }

    fun makanCard(context: Context, snap: WidgetSnapshot, settings: Settings, wide: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.tumpuk_card_makan)
        val m = makanCopy(snap, settings)
        rv.setTextViewText(R.id.tk_mk_word, m.word)
        rv.setTextViewText(R.id.tk_mk_hero, m.hero)
        rv.setTextViewText(R.id.tk_mk_line, m.line)
        rv.setViewVisibility(R.id.tk_mk_plates, if (wide) View.GONE else View.VISIBLE)
        rv.setViewVisibility(R.id.tk_mk_side, if (wide) View.VISIBLE else View.GONE)
        val plates = intArrayOf(R.id.tk_mk_p0, R.id.tk_mk_p1, R.id.tk_mk_p2)
        val sideIcons = intArrayOf(R.id.tk_mk_s0, R.id.tk_mk_s1, R.id.tk_mk_s2)
        val sideTexts = intArrayOf(R.id.tk_mk_t0, R.id.tk_mk_t1, R.id.tk_mk_t2)
        for (i in 0 until 3) {
            val meal = m.meals.getOrNull(i)
            if (meal == null) {
                rv.setViewVisibility(plates[i], View.GONE)
                rv.setViewVisibility(sideIcons[i], View.GONE)
                rv.setViewVisibility(sideTexts[i], View.GONE)
                continue
            }
            val res = when {
                meal.done -> R.drawable.tumpuk_plate_on
                i == m.next -> R.drawable.tumpuk_plate_next
                else -> R.drawable.tumpuk_plate_off
            }
            rv.setImageViewResource(plates[i], res)
            rv.setImageViewResource(sideIcons[i], res)
            rv.setTextViewText(sideTexts[i], "${meal.time}  ${meal.word}")
        }
        rv.setContentDescription(R.id.tumpuk_card_root, "${m.word} ${m.hero}, ${m.line}")
        return rv
    }

    const val EXTRA_CARD = "app.dowidget.extra.TUMPUK_CARD"
}

// ---------------------------------------------------------------- copy (shared with TumpukPreview)

internal class PayungCopy(
    val verdict: String, val hero: String, val sub: String,
    val aLabel: String, val a: String, val bLabel: String, val b: String,
    val hasData: Boolean, val bring: Boolean,
)

internal fun payungCopy(snap: WidgetSnapshot): PayungCopy {
    val rain = snap.rain
    val from = snap.route.from.name
    val to = snap.route.to.name
    if (rain == null) {
        return PayungCopy("Belum ada data", "\u2013", "Buka DoWidget", "$from, sekarang", "\u2013", "$to, pulang", "\u2013", false, false)
    }
    val hi = maxOf(rain.chanceNowPct, rain.chanceLaterPct).coerceIn(0, 100)
    val nick = snap.profile.nickname.trim()
    val verdict = when {
        rain.bringUmbrella -> "Bawa payung"
        nick.isNotEmpty() -> "Aman, $nick"
        else -> "Aman"
    }
    return PayungCopy(
        verdict = verdict,
        hero = "$hi%",
        sub = "Pergi ${rain.chanceNowPct}% \u00B7 Pulang ${rain.chanceLaterPct}%",
        aLabel = "$from, sekarang",
        a = "${rain.chanceNowPct}%",
        bLabel = "$to, pulang",
        b = "${rain.chanceLaterPct}%",
        hasData = true,
        bring = rain.bringUmbrella,
    )
}

internal class Meal(val time: String, val word: String, val done: Boolean)

internal class MakanCopy(val word: String, val hero: String, val line: String, val meals: List<Meal>, val next: Int?)

internal fun makanCopy(snap: WidgetSnapshot, settings: Settings): MakanCopy {
    val times = settings.mealTimes.take(3)
    val meals = times.mapIndexed { i, t ->
        Meal(time = t.replace(':', '.'), word = mealWord(t), done = snap.mealsDoneToday.getOrElse(i) { false })
    }
    val next = meals.indexOfFirst { !it.done }.takeIf { it >= 0 }
    val nick = snap.profile.nickname.trim()
    val line = when {
        next == null && nick.isNotEmpty() -> "Kenyang, $nick"
        next == null -> "Kenyang"
        nick.isNotEmpty() -> "$nick, jangan skip"
        else -> "Jangan skip ya"
    }
    return MakanCopy(
        word = next?.let { meals[it].word } ?: "Makan",
        hero = next?.let { meals[it].time } ?: "Beres",
        line = line,
        meals = meals,
        next = next,
    )
}

private fun mealWord(time: String): String {
    val h = time.substringBefore(':').trim().toIntOrNull() ?: return "Makan"
    return when {
        h < 10 -> "Sarapan"
        h < 16 -> "Makan siang"
        else -> "Makan malam"
    }
}
