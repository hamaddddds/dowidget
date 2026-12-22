package app.dowidget.widgets.stack

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import app.dowidget.data.DoData
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import app.dowidget.widgets.R
import app.dowidget.widgets.krl.KrlTicker
import app.dowidget.widgets.krl.loadSettings
import app.dowidget.widgets.krl.loadSnapshot
import app.dowidget.widgets.krl.openAppIntent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * Tumpuk: DoWidget's own widget stack for launchers that cannot stack widgets (Samsung One UI can; most others can't).
 *
 * SizeMode.Exact, so LocalSize is the real cell (e.g. 357 x 189 dp on Samsung) and every card fills it.
 * Each card is the Glance composable [TumpukCard] (TumpukCards.kt), composed to RemoteViews with GlanceRemoteViews
 * and put into:
 *  - Android 12+: a classic StackView (swipe up/down; the launcher auto-advances it via autoAdvanceViewId) fed
 *    with RemoteCollectionItems, so no RemoteViewsService is needed;
 *  - below 12: a ViewFlipper that cycles every 5 s.
 * With "Kurangi gerak" on, the still layouts are used (no auto-advance / auto-flip).
 * If the stack cannot be built, the Glance-only face draws the front card at full size.
 * The app pins this widget through [TumpukPinReceiver].
 */
class TumpukWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = loadSnapshot(context)
        val firstSettings = loadSettings(context)
        val startNow = System.currentTimeMillis()
        KrlTicker.schedule(context, first, startNow)
        // Build the stack for every size this widget is shown at before the first frame, so a new session
        // (a KRL tick may start one) never flashes the face or resets the stack position.
        val firstData = TumpukData(first, firstSettings, TumpukKind.forSettings(firstSettings), startNow)
        val sizes: List<DpSize> = try {
            GlanceAppWidgetManager(context).getAppWidgetSizes(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            emptyList()
        }
        val prebuilt: List<TumpukStack.Built> = sizes.distinct().take(4).mapNotNull { TumpukStack.build(context, firstData, it) }
        val snapshots: Flow<WidgetSnapshot> = safeFlow { DoData.get(context).snapshots.snapshot }
        val settingsFlow: Flow<Settings> = safeFlow { DoData.get(context).stores.settings }
        provideContent {
            val snap by remember { snapshots }.collectAsState(initial = first)
            val settings by remember { settingsFlow }.collectAsState(initial = firstSettings)
            val tick = currentState<Preferences>()[KrlTicker.Tick] ?: 0L
            val now = maxOf(System.currentTimeMillis(), tick)
            val ctx = LocalContext.current
            val size = LocalSize.current
            LaunchedEffect(snap.updatedAtMillis, now / 60_000L) {
                KrlTicker.schedule(ctx, snap, System.currentTimeMillis())
            }
            val data = TumpukData(snap, settings, TumpukKind.forSettings(settings), now)
            val key = TumpukStack.keyOf(data, size)
            val initial: TumpukStack.Built? = prebuilt.firstOrNull { it.matches(size) }
            val built by produceState(initial, key) {
                if (value?.key != key) {
                    val next = TumpukStack.build(ctx, data, size)
                    if (next != null) value = next
                }
            }
            TumpukContent(data, built?.views)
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

/**
 * The Tumpuk content: the live stack when [stack] is ready, otherwise the Glance-only face (front card at full
 * size + page marks). TumpukRender draws this with stack = null, so CI renders the real card composables.
 */
@Composable
internal fun TumpukContent(data: TumpukData, stack: RemoteViews? = null) {
    if (stack != null) {
        AndroidRemoteViews(stack, GlanceModifier.fillMaxSize())
    } else {
        val context = LocalContext.current
        val kinds = data.kinds.ifEmpty { TumpukKind.Default }
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .clickable(actionStartActivity(openAppIntent(context, "tumpuk"))),
            contentAlignment = Alignment.CenterEnd,
        ) {
            TumpukCard(kinds.first(), data)
            if (kinds.size > 1) TumpukPips(kinds.size, kinds.first())
        }
    }
}

/** Builds the StackView / ViewFlipper RemoteViews with one Glance-composed card per kind. */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
internal object TumpukStack {

    /** What a built stack was made from; a rebuild is skipped while it still matches. */
    data class Key(
        val updatedAt: Long,
        val minute: Long,
        val sizeW: Int,
        val sizeH: Int,
        val settings: Settings,
        val kinds: List<TumpukKind>,
        val snapHash: Int,
    )

    class Built(val key: Key, val size: DpSize, val views: RemoteViews) {
        fun matches(other: DpSize): Boolean =
            abs(size.width.value - other.width.value) < 1f && abs(size.height.value - other.height.value) < 1f
    }

    /** StackView draws its children at 90% of its own size (perspective shift), so cards are composed at that size. */
    private const val STACK_CHILD = 0.9f

    private val composer = GlanceRemoteViews()

    fun keyOf(data: TumpukData, size: DpSize): Key = Key(
        updatedAt = data.snap.updatedAtMillis,
        minute = data.now / 60_000L,
        sizeW = size.width.value.toInt(),
        sizeH = size.height.value.toInt(),
        settings = data.settings,
        kinds = data.kinds,
        snapHash = data.snap.hashCode(),
    )

    /** Null when anything fails: the caller then shows the face. */
    suspend fun build(context: Context, data: TumpukData, size: DpSize): Built? {
        val app = context.applicationContext
        return try {
            val kinds = data.kinds.ifEmpty { TumpukKind.Default }
            val stacked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val cardSize = if (stacked) DpSize(size.width * STACK_CHILD, size.height * STACK_CHILD) else size
            val cards = kinds.map { kind ->
                val rv = composer.compose(app, cardSize) { TumpukCard(kind, data) }.remoteViews
                Card(kind, rv, tumpukDescription(kind, data))
            }
            val views = if (stacked) stack(app, cards, data.settings.reduceMotion) else flipper(app, cards, data.settings.reduceMotion)
            Built(keyOf(data, size), size, views)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
    }

    private class Card(val kind: TumpukKind, val views: RemoteViews, val description: String)

    /** Frame holding one card. removeAllViews first, so a recycled item never keeps the previous card. */
    private fun item(context: Context, card: Card): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.tumpuk_item)
        rv.removeAllViews(R.id.tumpuk_card_root)
        rv.addView(R.id.tumpuk_card_root, card.views)
        rv.setContentDescription(R.id.tumpuk_card_root, card.description)
        return rv
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun stack(context: Context, cards: List<Card>, reduce: Boolean): RemoteViews {
        val layout = if (reduce) R.layout.tumpuk_stack_still else R.layout.tumpuk_stack
        val stackId = if (reduce) R.id.tumpuk_stack_still else R.id.tumpuk_stack
        val rv = RemoteViews(context.packageName, layout)
        val items = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(1)
        for (card in cards) {
            val item = item(context, card)
            item.setOnClickFillInIntent(R.id.tumpuk_card_root, Intent().putExtra(EXTRA_CARD, card.kind.id))
            items.addItem(card.kind.ordinal + 1L, item)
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

    private fun flipper(context: Context, cards: List<Card>, reduce: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, if (reduce) R.layout.tumpuk_flipper_still else R.layout.tumpuk_flipper_auto)
        val open = PendingIntent.getActivity(
            context, 4202, openAppIntent(context, "tumpuk"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.removeAllViews(R.id.tumpuk_flipper)
        for (card in cards) {
            val item = item(context, card)
            item.setOnClickPendingIntent(R.id.tumpuk_card_root, open)
            rv.addView(R.id.tumpuk_flipper, item)
        }
        return rv
    }

    /** Extra on the open-app intent: catalog id of the card that was tapped. */
    const val EXTRA_CARD = "app.dowidget.extra.TUMPUK_CARD"
}
