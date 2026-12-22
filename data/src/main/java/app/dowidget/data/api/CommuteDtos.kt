package app.dowidget.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// Models for https://api.commute.shiorilabs.id (Commute by shiorilabs, data ODbL-1.0).
// Shapes checked against live responses on 2026-12-21/22; every field the app does not need is optional.

@Serializable
internal data class ApiEnvelope<T>(val status: Int = 0, val data: T? = null, val error: JsonElement? = null)

@Serializable
internal data class StationDto(
    val id: String,
    val name: String = "",
    val officialName: String? = null,
    val code: String = "",
    val operator: String = "",
    val regionCode: String? = null,
    val lines: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val score: Double = 0.0,
    val searchable: Boolean = true,
)

@Serializable
internal data class ScheduleDto(
    val id: String? = null,
    val stationId: String? = null,
    val tripNumber: String? = null,
    val estimatedDeparture: String = "",
    val estimatedArrival: String? = null,   // arrival at the trip's final stop (boundFor), not at this station
    val boundFor: String = "",
    val lineCode: String = "",
)

@Serializable
internal data class GroupedLineDto(val line: String = "", val timetable: List<GroupDto> = emptyList())

@Serializable
internal data class GroupDto(
    val key: String = "",
    val label: List<String> = emptyList(),
    val platformCode: String? = null,
    val destinations: List<DestinationDto> = emptyList(),
)

/** schedules holds `[tripNumber, minutesSinceMidnight]` tuples with compact=1, or Schedule objects without it. */
@Serializable
internal data class DestinationDto(
    val boundFor: String = "",
    val via: String? = null,
    val schedules: List<JsonElement> = emptyList(),
)

@Serializable
internal data class FareStationDto(
    val id: String = "",
    val name: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
internal data class FareLegDto(
    val type: String = "",                 // RIDE | TRANSFER
    val line: String? = null,              // "KCI:C"
    val operator: String? = null,
    val from: FareStationDto? = null,
    val to: FareStationDto? = null,
    val stationCount: Int = 0,             // stations including both ends
    val stops: List<FareStationDto> = emptyList(),
    val headsign: String? = null,
    val distanceM: Double = 0.0,
    val platformCode: String? = null,
    val carPosition: Int? = null,
    val carPositionFor: String? = null,    // "KCI-SUD:B" = exit B at Sudirman
    val fare: Double? = null,
    val corridorLabel: String? = null,
)

@Serializable
internal data class FareSegmentDto(
    val operator: String = "",
    val from: FareStationDto? = null,
    val to: FareStationDto? = null,
    val fare: Double? = null,
)

@Serializable
internal data class FareResultDto(
    val from: FareStationDto = FareStationDto(),
    val to: FareStationDto = FareStationDto(),
    val legs: List<FareLegDto> = emptyList(),
    val segments: List<FareSegmentDto> = emptyList(),
    val totalFare: Double? = null,
    val totalDistanceM: Double = 0.0,
    val transferCount: Int = 0,
)

@Serializable
internal data class ExitSignDto(val text: String = "", val kind: String? = null, val stationId: String? = null)

@Serializable
internal data class ExitDto(
    val id: String? = null,
    val ref: String? = null,
    val name: String? = null,
    val signs: List<ExitSignDto> = emptyList(),
)

@Serializable
internal data class TransferStationDto(
    val id: String? = null,
    val name: String = "",
    val officialName: String? = null,
    val code: String? = null,
    val operator: String? = null,
    val operatorName: String? = null,
    val lines: List<String> = emptyList(),
)

@Serializable
internal data class TransferDto(
    val id: String = "",
    val dataType: String = "",             // INTERNAL | EXTERNAL
    val distanceM: Double = 0.0,
    val notes: String? = null,
    val toStation: TransferStationDto = TransferStationDto(),
    val fromExit: ExitDto? = null,
    val toExit: ExitDto? = null,
)

@Serializable
internal data class DensityLevelDto(val min: Int = 0, val max: Int = 0)

@Serializable
internal data class DensityHourDto(val hour: Int = 0, val level: DensityLevelDto? = null)

@Serializable
internal data class DensityDto(val day: String = "", val hours: List<DensityHourDto> = emptyList())

@Serializable
internal data class HeadwayDto(
    val line: String = "",
    val headwayS: Double? = null,
    val source: String? = null,
    val scheduledS: Double? = null,
    val basis: String? = null,
)

@Serializable
internal data class LineDto(
    val name: String = "",
    val colorCode: String? = null,
    val lineCode: String = "",
    val mode: String? = null,
    val searchable: Boolean = true,
)

@Serializable
internal data class OperatorDto(
    val code: String = "",
    val name: String = "",
    val mode: String? = null,
    val lines: List<LineDto> = emptyList(),
)
