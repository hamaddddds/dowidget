package app.dowidget.data

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

// Shared data contract. Agent 2 implements it; app and widgets only use what is declared here.
// Changing a signature needs the main session's OK.

@Serializable
data class Station(
    val id: String,          // "KCI-KRI"
    val code: String,        // "KRI"
    val name: String,        // "Kranji"
    val operator: String,    // "KCI", "MRTJ", "LRTJ", "KAI"
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

@Serializable
data class Route(val from: Station, val to: Station)

@Serializable
data class Departure(
    val tripNumber: String,
    val line: String,          // "Cikarang Line"
    val lineColor: Long,       // ARGB, e.g. 0xFF25B8EB
    val headsign: String,      // "Kampung Bandan"
    val departAtMillis: Long,  // at origin
    val arriveAtMillis: Long,  // at destination
    val platform: String?,
)

@Serializable
data class FareLeg(
    val line: String,
    val lineColor: Long,
    val fromName: String,
    val toName: String,
    val stops: Int,
    val platform: String?,
    val carPosition: Int?,     // best car for the exit, 1-based
    val exitHint: String?,     // "Pintu B"
    val isTransfer: Boolean = false,
    val transferMeters: Int = 0,
)

@Serializable
data class Fare(
    val totalRupiah: Int,
    val distanceMeters: Int,
    val transferCount: Int,
    val legs: List<FareLeg>,
)

/** One stop of a trip, for the line diagram and Mode Naik. */
@Serializable
data class TripStop(val stationName: String, val atMillis: Long)

@Serializable
data class RainOutlook(
    val chanceNowPct: Int,            // origin, next hour
    val chanceLaterPct: Int,          // destination, at usual return time
    val hourlyPct: List<Int>,         // next 12 hours, origin
    val bringUmbrella: Boolean,
)

@Serializable
data class AirQuality(val aqi: Int, val pm25: Double, val label: String)

@Serializable
data class Holiday(val dateIso: String, val name: String, val isCutiBersama: Boolean)

@Serializable
data class Quake(val magnitude: Double, val region: String, val depthKm: Int, val atMillis: Long, val felt: Boolean)

@Serializable
data class TjInfo(val halteName: String, val routes: List<String>, val headwayMinutes: Int?)

@Serializable
data class CardScan(
    val cardType: CardType,
    val balanceRupiah: Int,
    val atMillis: Long,
    val history: List<CardTrip>,
)

@Serializable
enum class CardType { KMT, EMONEY, BRIZZI, TAPCASH, FLAZZ, UNKNOWN }

@Serializable
data class CardTrip(val atMillis: Long, val amountRupiah: Int, val place: String?)

/** Result of reading a card over NFC. */
sealed interface CardReadResult {
    data class Ok(val scan: CardScan) : CardReadResult
    data class Unsupported(val message: String) : CardReadResult  // e.g. Flazz Gen 1
    data class Failed(val message: String) : CardReadResult
}

@Serializable
data class Profile(
    val nickname: String = "ham",      // "Panggilan", used in widget copy
    val name: String = "",
    val bio: String = "",
    val birthdayIso: String? = null,
    val bannerUri: String? = null,
    val avatarUri: String? = null,
    val accent: Long = 0xFF0A84FF,
)

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val reduceMotion: Boolean = false,
    val haptics: Boolean = true,
    val autoRefresh: Boolean = true,
    val autoReturnAfter15: Boolean = true,
    val notifyNaik: Boolean = true,
    val notifyMeals: Boolean = true,
    val notifyLastTrain: Boolean = true,
    val mealTimes: List<String> = listOf("07:00", "12:00", "19:00"),
    val ojekRupiah: Int = 15000,
    val ojekMinutes: Int = 8,
)

/** Snapshot every widget renders from. Written by the sync worker, read by widgets (never call the network from a widget). */
@Serializable
data class WidgetSnapshot(
    val route: Route,
    val departures: List<Departure>,       // next ones, first = next catchable
    val lastTrain: Departure?,
    val fare: Fare?,
    val tripStops: List<TripStop>,         // stops of departures[0]
    val densityLevel: Int?,                // 0..3, estimate
    val rain: RainOutlook?,
    val air: AirQuality?,
    val nextHoliday: Holiday?,
    val quake: Quake?,
    val tj: TjInfo?,
    val card: CardScan?,
    val weekFareRupiah: Int,               // Ongkos: this week
    val weekTrips: Int,
    val mealsDoneToday: List<Boolean>,     // per meal time
    val profile: Profile,
    val updatedAtMillis: Long,
)

interface StationRepository {
    suspend fun all(): List<Station>
    suspend fun search(query: String): List<Station>
    suspend fun nearest(lat: Double, lon: Double, n: Int = 3): List<Station>
}

interface TrainRepository {
    suspend fun departures(route: Route, nowMillis: Long, count: Int = 4): List<Departure>
    suspend fun lastTrain(route: Route, nowMillis: Long): Departure?
    suspend fun tripStops(departure: Departure, route: Route): List<TripStop>
}

interface FareRepository { suspend fun fare(route: Route): Fare? }

interface CardReader {
    /** Call from NfcAdapter.ReaderCallback.onTagDiscovered (background thread is fine). */
    suspend fun read(tag: android.nfc.Tag): CardReadResult
    /** Raw, human-readable dump of what the card answered (system codes, service codes, blocks), for testing on a real card. */
    suspend fun dump(tag: android.nfc.Tag): String
}

interface Stores {
    val profile: Flow<Profile>
    val settings: Flow<Settings>
    val route: Flow<Route>
    val lastCard: Flow<CardScan?>
    suspend fun updateProfile(f: (Profile) -> Profile)
    suspend fun updateSettings(f: (Settings) -> Settings)
    suspend fun setRoute(route: Route)
    suspend fun saveCard(scan: CardScan)
    suspend fun markMeal(index: Int, done: Boolean)
}

interface SnapshotSource {
    val snapshot: Flow<WidgetSnapshot>
    suspend fun current(): WidgetSnapshot
    /** Fetch everything, store it, then update all widgets via [onUpdated]. */
    suspend fun refresh()
}

/** Default route, shown until the user picks one. */
object Defaults {
    val kranji = Station("KCI-KRI", "KRI", "Kranji", "KCI", -6.2244, 106.9796)
    val sudirman = Station("KCI-SUD", "SUD", "Sudirman", "KCI", -6.2026, 106.8231)
    val route = Route(kranji, sudirman)
}
