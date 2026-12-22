package app.dowidget.data.repo

import app.dowidget.data.Fare
import app.dowidget.data.FareLeg
import app.dowidget.data.Station
import app.dowidget.data.api.FareResultDto
import app.dowidget.data.api.StationDto

internal object Mappers {
    const val TRANSFER_COLOR = 0xFF8E8E93

    fun station(s: StationDto): Station = Station(
        id = s.id,
        code = s.code.ifBlank { s.id.substringAfter('-') },
        name = s.name.ifBlank { s.officialName ?: s.id },
        operator = s.operator.ifBlank { s.id.substringBefore('-') },
        lat = s.latitude ?: 0.0,
        lon = s.longitude ?: 0.0,
    )

    /** FareLeg.stops = stations after boarding (stationCount - 1). exitHint "Pintu B" from carPositionFor "KCI-SUD:B". */
    fun fare(dto: FareResultDto, lines: (String?) -> LineInfo): Fare {
        val legs = dto.legs.map { leg ->
            if (leg.type.equals("TRANSFER", ignoreCase = true)) {
                FareLeg(
                    line = "Transit",
                    lineColor = TRANSFER_COLOR,
                    fromName = leg.from?.name.orEmpty(),
                    toName = leg.to?.name.orEmpty(),
                    stops = 0,
                    platform = null,
                    carPosition = null,
                    exitHint = null,
                    isTransfer = true,
                    transferMeters = leg.distanceM.toInt(),
                )
            } else {
                val info = lines(leg.line)
                FareLeg(
                    line = info.name,
                    lineColor = info.color,
                    fromName = leg.from?.name.orEmpty(),
                    toName = leg.to?.name.orEmpty(),
                    stops = (leg.stationCount - 1).coerceAtLeast(0),
                    platform = leg.platformCode,
                    carPosition = leg.carPosition,
                    exitHint = leg.carPositionFor?.substringAfterLast(':', "")?.takeIf { it.isNotBlank() }?.let { "Pintu $it" },
                )
            }
        }
        val total = dto.totalFare ?: dto.segments.sumOf { it.fare ?: 0.0 }
        return Fare(
            totalRupiah = total.toInt(),
            distanceMeters = dto.totalDistanceM.toInt(),
            transferCount = dto.transferCount,
            legs = legs,
        )
    }
}
