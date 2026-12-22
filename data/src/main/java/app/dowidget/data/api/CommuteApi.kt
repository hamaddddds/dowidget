package app.dowidget.data.api

import io.ktor.client.HttpClient

/** Data: Commute by shiorilabs (ODbL). No key. Docs: https://data.commute.shiorilabs.id/docs */
internal class CommuteApi(private val http: HttpClient) {

    private fun split(stationId: String): Pair<String, String> {
        val i = stationId.indexOf('-')
        require(i > 0) { "Bad station id $stationId" }
        return stationId.substring(0, i) to stationId.substring(i + 1)
    }

    private fun stationPath(stationId: String): String {
        val (op, code) = split(stationId)
        return "$BASE/stations/$op/$code"
    }

    suspend fun stations(): List<StationDto> = CommuteParsers.stations(http.getText("$BASE/stations"))

    /** Searchable rail stations (TransJakarta has thousands of stops and is not a route choice). */
    suspend fun railStations(): List<StationDto> {
        val out = ArrayList<StationDto>()
        var lastError: Exception? = null
        for (op in RAIL_OPERATORS) {
            try {
                out += CommuteParsers.stations(http.getText("$BASE/stations/$op"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (out.isEmpty() && lastError != null) throw lastError
        return out
    }

    suspend fun timetableGrouped(stationId: String, day: String): List<TtEntry> =
        CommuteParsers.timetableGrouped(
            http.getText("${stationPath(stationId)}/timetable/grouped", mapOf("compact" to "1", "day" to day)),
        )

    suspend fun fare(fromId: String, toId: String): FareResultDto =
        CommuteParsers.fare(http.getText("$BASE/fares/$fromId/$toId"))

    suspend fun transfers(stationId: String): List<TransferDto> =
        CommuteParsers.transfers(http.getText("${stationPath(stationId)}/transfers"))

    suspend fun density(stationId: String, day: String): DensityDto =
        CommuteParsers.density(http.getText("${stationPath(stationId)}/density", mapOf("day" to day)))

    suspend fun headway(stationId: String, day: String, hour: Int): List<HeadwayDto> =
        CommuteParsers.headway(
            http.getText("${stationPath(stationId)}/headway", mapOf("day" to day, "hour" to hour.toString())),
        )

    suspend fun operators(): List<OperatorDto> = CommuteParsers.operators(http.getText("$BASE/operators"))

    companion object {
        const val BASE = "https://api.commute.shiorilabs.id"
        val RAIL_OPERATORS = listOf("KCI", "MRTJ", "LRTJ", "LRTJBDB", "APCGK")
    }
}
