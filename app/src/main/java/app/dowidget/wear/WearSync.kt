package app.dowidget.wear

import android.content.Context
import android.util.Log
import app.dowidget.data.Departure
import app.dowidget.data.DoData
import app.dowidget.data.Samples
import app.dowidget.data.TripStop
import app.dowidget.data.WidgetSnapshot
import app.dowidget.data.watch.WatchCodec
import app.dowidget.data.watch.WatchHooks
import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchPaths
import app.dowidget.data.watch.naikFor
import app.dowidget.data.watch.toWatchState
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phone -> watch sync over the Wear Data Layer. The phone only writes; the watch app reads (see WatchContract).
 *
 * - [WatchPaths.STATE]: written after every fresh snapshot (wraps [DoData.onSnapshotUpdated], previous callback
 *   first) and on profile nickname changes, at most once per [DEBOUNCE_MS] (trailing write keeps the latest).
 *   A new KMT scan skips the debounce. Identical content (ignoring sentAt) is not written again, also across
 *   process restarts, so widget wake-ups do not churn the Data Layer.
 * - [WatchPaths.NAIK]: written when Mode Naik starts or stops on the phone (via [WatchHooks]).
 *
 * Never crashes: a phone without Play services or the Wear OS / Galaxy Wearable app just logs and stops trying
 * for this process. Nothing visual on the phone changes.
 */
object WearSync {
    private const val TAG = "WearSync"
    private const val DEBOUNCE_MS = 10_000L
    /** A process start pushes once only if nothing went out for this long (widget wake-ups are frequent). */
    private const val START_PUSH_GAP_MS = 30 * 60_000L
    private const val PUT_TIMEOUT_MS = 15_000L
    private const val PREFS = "dowidget_wear"
    private const val K_LAST_AT = "last_push_at"
    private const val K_LAST_HASH = "last_hash"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w(TAG, "wear sync failed", e) },
    )
    private val installed = AtomicBoolean(false)
    private val stateSignal = Channel<Unit>(Channel.CONFLATED)
    /** Conflated: only the newest Mode Naik state matters; one consumer keeps start/stop in order. */
    private val naikQueue = Channel<WatchNaik>(Channel.CONFLATED)
    private val stateLock = Mutex()

    @Volatile private var app: Context? = null
    @Volatile private var disabled = false
    @Volatile private var lastPushAt = 0L

    /** Call once from Application.onCreate, after DoData.onSnapshotUpdated is set. Cheap on the main thread. */
    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        try {
            val appCtx = context.applicationContext
            app = appCtx

            val previous = DoData.onSnapshotUpdated
            DoData.onSnapshotUpdated = { ctx ->
                try {
                    previous?.invoke(ctx)
                } finally {
                    requestState(urgent = false)
                }
            }
            WatchHooks.onNaikStart = { ctx, departure, stops -> onNaikStart(ctx, departure, stops) }
            WatchHooks.onNaikStop = { _ -> onNaikStop() }

            scope.launch { stateWorker(appCtx) }
            scope.launch { naikWorker(appCtx) }
            scope.launch { watchStores(appCtx) }
            scope.launch {
                val last = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_LAST_AT, 0L)
                if (System.currentTimeMillis() - last > START_PUSH_GAP_MS) requestState(urgent = false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "install failed", e)
        }
    }

    // ------------------------------------------------------------ state

    private fun requestState(urgent: Boolean) {
        if (disabled) return
        val ctx = app ?: return
        if (urgent) scope.launch { pushState(ctx) } else stateSignal.trySend(Unit)
    }

    private suspend fun stateWorker(ctx: Context) {
        for (ignored in stateSignal) {
            val wait = lastPushAt + DEBOUNCE_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait.coerceAtMost(DEBOUNCE_MS))
            pushState(ctx)
        }
    }

    /** Card scans push at once; nickname changes go through the debounce. Other profile fields are not on the watch. */
    private suspend fun watchStores(ctx: Context) {
        val stores = try {
            DoData.get(ctx).stores
        } catch (e: Exception) {
            Log.w(TAG, "stores not available", e)
            return
        }
        coroutineScope {
            launch {
                stores.lastCard
                    .map { card -> card?.let { it.atMillis to it.balanceRupiah } }
                    .distinctUntilChanged()
                    .drop(1)
                    .catch { e -> Log.w(TAG, "card flow failed", e) }
                    .collect { requestState(urgent = true) }
            }
            launch {
                stores.profile
                    .map { it.nickname }
                    .distinctUntilChanged()
                    .drop(1)
                    .catch { e -> Log.w(TAG, "profile flow failed", e) }
                    .collect { requestState(urgent = false) }
            }
        }
    }

    private suspend fun pushState(ctx: Context) {
        if (disabled) return
        stateLock.withLock {
            try {
                val snap = DoData.get(ctx).snapshots.current()
                if (!hasRealData(snap)) {
                    // Never synced (or the snapshot build failed): the phone widgets show demo data, but the
                    // watch should rather say "Buka DoWidget di HP" than show made-up trains.
                    return@withLock
                }
                val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val hash = WatchCodec.encode(snap.toWatchState(sentAt = 0L)).hashCode()
                if (prefs.contains(K_LAST_HASH) && prefs.getInt(K_LAST_HASH, 0) == hash) return@withLock

                val now = System.currentTimeMillis()
                val json = WatchCodec.encode(snap.toWatchState(sentAt = now))
                if (put(ctx, WatchPaths.STATE, json)) {
                    lastPushAt = now
                    prefs.edit().putLong(K_LAST_AT, now).putInt(K_LAST_HASH, hash).apply()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "state push failed", e)
            }
        }
    }

    /**
     * False for the demo snapshot (SnapshotSourceImpl falls back to [Samples.snapshot] when the route was never
     * synced or the build failed) and for a never-synced custom route (no trains, no fare, no last train).
     */
    private fun hasRealData(s: WidgetSnapshot): Boolean {
        if (s.departures.isEmpty() && s.fare == null && s.lastTrain == null) return false
        if (s.departures.isNotEmpty() && s.departures == Samples.snapshot(s.updatedAtMillis).departures) return false
        return true
    }

    // ------------------------------------------------------------ Mode Naik

    private fun onNaikStart(ctx: Context, departure: Departure, stops: List<TripStop>) {
        try {
            if (disabled) return
            // NaikNotifier's trip ends at the last stop: that is where they get off.
            val toName = stops.lastOrNull()?.stationName ?: return
            naikQueue.trySend(naikFor(departure, stops, toName, System.currentTimeMillis()))
        } catch (e: Exception) {
            Log.w(TAG, "naik start hook failed", e)
        }
    }

    private fun onNaikStop() {
        try {
            if (disabled) return
            naikQueue.trySend(WatchNaik(active = false, sentAt = System.currentTimeMillis()))
        } catch (e: Exception) {
            Log.w(TAG, "naik stop hook failed", e)
        }
    }

    private suspend fun naikWorker(ctx: Context) {
        for (naik in naikQueue) {
            try {
                put(ctx, WatchPaths.NAIK, WatchCodec.encode(naik))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "naik push failed", e)
            }
        }
    }

    // ------------------------------------------------------------ Data Layer

    /** One urgent DataItem write. True when Play services accepted it. */
    private suspend fun put(ctx: Context, path: String, json: String): Boolean {
        if (disabled) return false
        return try {
            val request = PutDataMapRequest.create(path)
                .apply { dataMap.putString(WatchPaths.KEY_JSON, json) }
                .asPutDataRequest()
                .setUrgent()
            val item = withTimeoutOrNull(PUT_TIMEOUT_MS) {
                Wearable.getDataClient(ctx).putDataItem(request).await()
            }
            if (item == null) Log.w(TAG, "put $path timed out")
            item != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.statusCode == CommonStatusCodes.API_NOT_CONNECTED) {
                // No Wearable API on this phone (no Wear OS / Galaxy Wearable app): stop trying until next start.
                disabled = true
                Log.i(TAG, "Wearable API not available; watch sync off for this process")
            } else {
                Log.w(TAG, "put $path failed: ${e.statusCode}", e)
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "put $path failed", e)
            false
        }
    }
}
