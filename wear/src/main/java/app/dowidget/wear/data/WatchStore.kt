package app.dowidget.wear.data

import android.content.Context
import android.content.SharedPreferences
import app.dowidget.data.watch.WatchCodec
import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The watch's own copy of what the phone sent (or what the watch fetched itself). One process-wide instance:
 * app, tile and complications all read the same flows, so they never disagree.
 *
 * Usage: `WatchStore.get(context).state` / `.current()`. [get] loads from disk on first call
 * (WearApp.onCreate calls it, so services can use it straight away).
 */
object WatchStore {
    private const val PREFS = "dowidget_watch"
    private const val KEY_STATE = "state"
    private const val KEY_NAIK = "naik"

    @Volatile private var prefs: SharedPreferences? = null
    private val mutex = Mutex()

    private val _state = MutableStateFlow<WatchState?>(null)
    private val _naik = MutableStateFlow<WatchNaik?>(null)

    val state: StateFlow<WatchState?> = _state.asStateFlow()
    val naik: StateFlow<WatchNaik?> = _naik.asStateFlow()

    fun get(context: Context): WatchStore {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    _state.value = WatchCodec.decodeState(p.getString(KEY_STATE, null))
                    _naik.value = WatchCodec.decodeNaik(p.getString(KEY_NAIK, null))
                    prefs = p
                }
            }
        }
        return this
    }

    /** Latest state, or null when nothing came yet. Safe from a TileService or complication service. */
    suspend fun current(): WatchState? = _state.value

    suspend fun currentNaik(): WatchNaik? = _naik.value

    suspend fun saveState(s: WatchState) {
        update { s }
    }

    suspend fun saveNaik(n: WatchNaik?) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                prefs?.edit()?.apply {
                    if (n == null) remove(KEY_NAIK) else putString(KEY_NAIK, WatchCodec.encode(n))
                }?.commit()
            }
            _naik.value = n
        }
    }

    /**
     * Read-modify-write under one lock (phone data and the watch's own refresh can land at the same time).
     * Return null from [transform] to keep the current value. Returns the stored value.
     */
    suspend fun update(transform: (WatchState?) -> WatchState?): WatchState? = mutex.withLock {
        val cur = _state.value
        val next = transform(cur) ?: return@withLock cur
        if (next != cur) {
            withContext(Dispatchers.IO) {
                prefs?.edit()?.putString(KEY_STATE, WatchCodec.encode(next))?.commit()
            }
            _state.value = next
        }
        next
    }
}
