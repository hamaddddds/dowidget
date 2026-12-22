package app.dowidget.data.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.dowidget.data.CardScan
import app.dowidget.data.Defaults
import app.dowidget.data.Profile
import app.dowidget.data.Route
import app.dowidget.data.Settings
import app.dowidget.data.Stores
import app.dowidget.data.TripLog
import app.dowidget.data.internal.DoJson
import app.dowidget.data.internal.Jakarta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
internal data class MealsDay(val dateIso: String, val done: List<Boolean>)

/**
 * DataStore-backed stores, one JSON blob per key. Updates run inside DataStore.edit, so they are atomic.
 * [onChanged] runs after every write (widgets refresh); [onRouteChanged] after setRoute (sync starts).
 */
internal class StoresImpl(
    context: Context,
    private val tripLog: TripLog,
    private val clock: () -> Long,
    private val onChanged: () -> Unit,
    private val onRouteChanged: () -> Unit,
) : Stores {
    private val store: DataStore<Preferences> = context.doPrefs()

    private val kProfile = stringPreferencesKey("profile")
    private val kSettings = stringPreferencesKey("settings")
    private val kRoute = stringPreferencesKey("route")
    private val kCard = stringPreferencesKey("last_card")
    private val kMeals = stringPreferencesKey("meals_today")

    private val data: Flow<Preferences> = store.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    private fun <T> decode(text: String?, ser: KSerializer<T>): T? =
        if (text == null) null else try { DoJson.decodeFromString(ser, text) } catch (e: Exception) { null }

    override val profile: Flow<Profile> = data.map { decode(it[kProfile], Profile.serializer()) ?: Profile() }.distinctUntilChanged()
    override val settings: Flow<Settings> = data.map { decode(it[kSettings], Settings.serializer()) ?: Settings() }.distinctUntilChanged()
    override val route: Flow<Route> = data.map { decode(it[kRoute], Route.serializer()) ?: Defaults.route }.distinctUntilChanged()
    override val lastCard: Flow<CardScan?> = data.map { decode(it[kCard], CardScan.serializer()) }.distinctUntilChanged()

    /** Raw meal state; use [mealsDone] for today's values (resets when the Jakarta date changes). */
    internal val mealsRaw: Flow<MealsDay?> = data.map { decode(it[kMeals], MealsDay.serializer()) }.distinctUntilChanged()

    internal suspend fun mealsDone(now: Long): List<Boolean> {
        val count = settings.first().mealTimes.size.coerceAtLeast(1)
        val day = mealsRaw.first()
        val today = Jakarta.dateIso(now)
        val done = if (day != null && day.dateIso == today) day.done else emptyList()
        return List(count) { done.getOrElse(it) { false } }
    }

    override suspend fun updateProfile(f: (Profile) -> Profile) {
        store.edit { p ->
            val cur = decode(p[kProfile], Profile.serializer()) ?: Profile()
            p[kProfile] = DoJson.encodeToString(Profile.serializer(), f(cur))
        }
        onChanged()
    }

    override suspend fun updateSettings(f: (Settings) -> Settings) {
        store.edit { p ->
            val cur = decode(p[kSettings], Settings.serializer()) ?: Settings()
            p[kSettings] = DoJson.encodeToString(Settings.serializer(), f(cur))
        }
        onChanged()
    }

    override suspend fun setRoute(route: Route) {
        store.edit { p -> p[kRoute] = DoJson.encodeToString(Route.serializer(), route) }
        onChanged()
        onRouteChanged()
    }

    override suspend fun saveCard(scan: CardScan) {
        store.edit { p -> p[kCard] = DoJson.encodeToString(CardScan.serializer(), scan) }
        tripLog.recordCard(scan)
        onChanged()
    }

    override suspend fun markMeal(index: Int, done: Boolean) {
        if (index < 0) return
        val today = Jakarta.dateIso(clock())
        store.edit { p ->
            val cur = decode(p[kMeals], MealsDay.serializer())?.takeIf { it.dateIso == today }?.done ?: emptyList()
            val list = MutableList(maxOf(cur.size, index + 1)) { cur.getOrElse(it) { false } }
            list[index] = done
            p[kMeals] = DoJson.encodeToString(MealsDay.serializer(), MealsDay(today, list))
        }
        onChanged()
    }
}
