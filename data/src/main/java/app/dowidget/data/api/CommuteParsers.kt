package app.dowidget.data.api

import app.dowidget.data.internal.DoJson
import app.dowidget.data.internal.Jakarta
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** One departure of a trip at one station. [min] is minutes since midnight as the API gives it (0..1439). */
@Serializable
internal data class TtEntry(
    val trip: String,
    val min: Int,
    val line: String,          // "KCI:C"
    val boundFor: String,
    val via: String? = null,
    val platform: String? = null,
)

internal class ApiParseException(message: String) : Exception(message)

/** Pure parsers (no Android), tested against recorded responses in src/test/resources/fixtures. */
internal object CommuteParsers {

    fun <T> envelope(text: String, serializer: KSerializer<T>): T {
        val env = DoJson.decodeFromString(ApiEnvelope.serializer(serializer), text)
        return env.data ?: throw ApiParseException("No data (status ${env.status}): ${env.error}")
    }

    fun stations(text: String): List<StationDto> = envelope(text, ListSerializer(StationDto.serializer()))
    fun station(text: String): StationDto = envelope(text, StationDto.serializer())
    fun fare(text: String): FareResultDto = envelope(text, FareResultDto.serializer())
    fun transfers(text: String): List<TransferDto> = envelope(text, ListSerializer(TransferDto.serializer()))
    fun density(text: String): DensityDto = envelope(text, DensityDto.serializer())
    fun headway(text: String): List<HeadwayDto> = envelope(text, ListSerializer(HeadwayDto.serializer()))
    fun operators(text: String): List<OperatorDto> = envelope(text, ListSerializer(OperatorDto.serializer()))

    /** `/stations/{op}/{code}/timetable` (flat). [operator] prefixes the bare lineCode ("C" -> "KCI:C"). */
    fun timetableFlat(text: String, operator: String): List<TtEntry> =
        envelope(text, ListSerializer(ScheduleDto.serializer())).mapNotNull { s ->
            val trip = s.tripNumber ?: return@mapNotNull null
            val min = Jakarta.parseClock(s.estimatedDeparture) ?: return@mapNotNull null
            TtEntry(trip, min, lineKey(operator, s.lineCode), s.boundFor, null, null)
        }.sortedBy { it.min }

    /** `/stations/{op}/{code}/timetable/grouped` with or without compact=1. Gives platform codes too. */
    fun timetableGrouped(text: String): List<TtEntry> {
        val lines = envelope(text, ListSerializer(GroupedLineDto.serializer()))
        val out = ArrayList<TtEntry>()
        for (line in lines) {
            for (group in line.timetable) {
                for (dest in group.destinations) {
                    for (el in dest.schedules) {
                        val pair: Pair<String, Int>? = when (el) {
                            is JsonArray -> {
                                val trip = (el.getOrNull(0) as? JsonPrimitive)?.contentOrNull
                                val min = (el.getOrNull(1) as? JsonPrimitive)?.intOrNull
                                if (trip != null && min != null) trip to min else null
                            }
                            is JsonObject -> {
                                val trip = (el["tripNumber"] as? JsonPrimitive)?.contentOrNull
                                val dep = (el["estimatedDeparture"] as? JsonPrimitive)?.contentOrNull
                                val min = dep?.let { Jakarta.parseClock(it) }
                                if (trip != null && min != null) trip to min else null
                            }
                            else -> null
                        }
                        if (pair != null) {
                            out += TtEntry(pair.first, pair.second, line.line, dest.boundFor, dest.via, group.platformCode)
                        }
                    }
                }
            }
        }
        out.sortBy { it.min }
        return out
    }

    private fun lineKey(operator: String, lineCode: String): String =
        if (lineCode.contains(':')) lineCode else "$operator:$lineCode"

    /** "#25B8EB" -> 0xFF25B8EB. */
    fun parseColor(hex: String?, fallback: Long): Long {
        val h = hex?.trim()?.removePrefix("#") ?: return fallback
        if (h.length != 6) return fallback
        val rgb = h.toLongOrNull(16) ?: return fallback
        return 0xFF000000L or rgb
    }
}
