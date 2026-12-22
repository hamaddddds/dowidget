package app.dowidget.data.extras

import app.dowidget.data.AirQuality
import app.dowidget.data.Quake
import app.dowidget.data.api.getText
import app.dowidget.data.internal.DoJson
import io.ktor.client.HttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import java.util.Locale

@Serializable
internal data class OmHourly(
    val time: List<String> = emptyList(),
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?> = emptyList(),
)

@Serializable
internal data class OmForecast(val timezone: String? = null, val hourly: OmHourly = OmHourly())

@Serializable
internal data class OmAirCurrent(
    val time: String? = null,
    @SerialName("us_aqi") val usAqi: Double? = null,
    @SerialName("european_aqi") val europeanAqi: Double? = null,
    @SerialName("pm2_5") val pm25: Double? = null,
)

@Serializable
internal data class OmAir(val current: OmAirCurrent? = null)

@Serializable
internal data class BmkgGempa(
    @SerialName("Tanggal") val tanggal: String = "",
    @SerialName("Jam") val jam: String = "",
    @SerialName("DateTime") val dateTime: String = "",
    @SerialName("Coordinates") val coordinates: String = "",
    @SerialName("Magnitude") val magnitude: String = "",
    @SerialName("Kedalaman") val kedalaman: String = "",
    @SerialName("Wilayah") val wilayah: String = "",
    @SerialName("Potensi") val potensi: String = "",
    @SerialName("Dirasakan") val dirasakan: String = "",
)

@Serializable
internal data class BmkgInfo(val gempa: BmkgGempa? = null)

@Serializable
internal data class BmkgRoot(@SerialName("Infogempa") val infogempa: BmkgInfo? = null)

/** Hourly rain chance for one point: local Jakarta hour strings ("2026-12-22T07:00") and percents. */
@Serializable
internal data class RainSeries(val times: List<String>, val pct: List<Int?>)

internal object ExtrasParsers {
    fun forecast(text: String): RainSeries {
        val f = DoJson.decodeFromString(OmForecast.serializer(), text)
        return RainSeries(f.hourly.time, f.hourly.precipitationProbability)
    }

    fun air(text: String): AirQuality? {
        val c = DoJson.decodeFromString(OmAir.serializer(), text).current ?: return null
        val aqi = c.usAqi ?: return null
        val v = Math.round(aqi).toInt()
        return AirQuality(v, c.pm25 ?: 0.0, aqiLabel(v))
    }

    /** US AQI bands with Indonesian labels. */
    fun aqiLabel(aqi: Int): String = when {
        aqi <= 50 -> "Baik"
        aqi <= 100 -> "Sedang"
        aqi <= 150 -> "Tidak sehat buat sensitif"
        aqi <= 200 -> "Tidak sehat"
        aqi <= 300 -> "Sangat tidak sehat"
        else -> "Berbahaya"
    }

    fun quake(text: String): Quake? {
        val g = DoJson.decodeFromString(BmkgRoot.serializer(), text).infogempa?.gempa ?: return null
        val mag = g.magnitude.trim().replace(',', '.').toDoubleOrNull() ?: return null
        val depth = Regex("\\d+").find(g.kedalaman)?.value?.toIntOrNull() ?: 0
        val at = try {
            OffsetDateTime.parse(g.dateTime.trim()).toInstant().toEpochMilli()
        } catch (e: Exception) {
            0L
        }
        val felt = g.dirasakan.isNotBlank() && g.dirasakan.trim() != "-"
        return Quake(mag, cleanRegion(g.wilayah), depth, at, felt)
    }

    /** "Pusat gempa berada di laut 85 km BaratDaya Kab. Sukabumi" -> "85 km Barat Daya Kab. Sukabumi". */
    fun cleanRegion(w: String): String {
        // BMKG glues the compass words ("BaratDaya", "TimurLaut"); split them so the widget reads naturally.
        val t = w.trim().replace(Regex("(Barat|Timur)(Daya|Laut)"), "$1 $2")
        val lower = t.lowercase(Locale.ROOT)
        val prefixes = listOf("pusat gempa berada di laut ", "pusat gempa berada di darat ", "pusat gempa berada di ")
        for (p in prefixes) if (lower.startsWith(p)) return t.substring(p.length).trim()
        return t
    }
}

internal class ExtrasApi(private val http: HttpClient) {
    suspend fun rain(lat: Double, lon: Double): RainSeries = ExtrasParsers.forecast(
        http.getText(
            "https://api.open-meteo.com/v1/forecast",
            mapOf(
                "latitude" to lat.toString(), "longitude" to lon.toString(),
                "hourly" to "precipitation_probability", "timezone" to "Asia/Jakarta", "forecast_days" to "2",
            ),
        ),
    )

    suspend fun air(lat: Double, lon: Double): AirQuality? = ExtrasParsers.air(
        http.getText(
            "https://air-quality-api.open-meteo.com/v1/air-quality",
            mapOf(
                "latitude" to lat.toString(), "longitude" to lon.toString(),
                "current" to "us_aqi,european_aqi,pm2_5", "timezone" to "Asia/Jakarta",
            ),
        ),
    )

    suspend fun quake(): Quake? = ExtrasParsers.quake(http.getText("https://data.bmkg.go.id/DataMKG/TEWS/autogempa.json"))
}
