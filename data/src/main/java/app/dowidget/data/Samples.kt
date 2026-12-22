package app.dowidget.data

import app.dowidget.data.internal.Holidays
import app.dowidget.data.internal.Jakarta

/**
 * Pure, no network: a lively demo for Kranji -> Sudirman built from the clock, for previews and first launch.
 * Station names, trip numbers, platform, car position and the Rp3.000 fare are real (Commute API, Dec 2026);
 * times, weather, air, quake and card values are made up.
 */
object Samples {
    private const val CIKARANG_COLOR = 0xFF25B8EB
    private const val LINE = "Lin Cikarang"
    private const val MIN = 60_000L

    /** Kranji -> Sudirman stations of the real route and rough minutes from Kranji. */
    private val STOPS = listOf(
        "Kranji" to 0, "Cakung" to 4, "Klender Baru" to 8, "Buaran" to 11, "Klender" to 14,
        "Jatinegara" to 19, "Matraman" to 23, "Manggarai" to 27, "Sudirman" to 33,
    )
    private const val RIDE_MIN = 33

    fun snapshot(nowMillis: Long): WidgetSnapshot {
        val nowMinute = nowMillis - nowMillis % MIN
        val minuteOfDay = ((nowMillis / MIN) % 1440).toInt()
        val firstIn = 3 + minuteOfDay % 6              // 3..8 minutes away, changes with the clock
        val gaps = listOf(0, 12, 22, 36)                 // then every ~10 to 14 minutes
        val trips = listOf("5043" to "Kampung Bandan", "5523" to "Kampung Bandan", "5045" to "Angke", "5047" to "Angke")
        val departures = gaps.mapIndexed { i, g ->
            val dep = nowMinute + (firstIn + g) * MIN
            Departure(trips[i].first, LINE, CIKARANG_COLOR, trips[i].second, dep, dep + RIDE_MIN * MIN, "2")
        }

        // Real last Kranji train via Manggarai on weekdays: 5173 at 22:23.
        val sd = Jakarta.serviceDate(nowMillis)
        var lastDep = Jakarta.millisAt(sd, 22 * 60 + 23)
        if (lastDep < nowMillis) lastDep = Jakarta.millisAt(sd.plusDays(1), 22 * 60 + 23)
        val lastTrain = Departure("5173", LINE, CIKARANG_COLOR, "Kampung Bandan", lastDep, lastDep + 29 * MIN, "2")

        val first = departures.first()
        val tripStops = STOPS.map { (name, off) -> TripStop(name, first.departAtMillis + off * MIN) }

        val fare = Fare(
            totalRupiah = 3000,
            distanceMeters = 18_132,
            transferCount = 0,
            legs = listOf(FareLeg(LINE, CIKARANG_COLOR, "Kranji", "Sudirman", 8, "2", 1, "Pintu B")),
        )

        val hourly = listOf(20, 15, 10, 10, 15, 25, 35, 45, 60, 60, 50, 30)
        val rain = RainOutlook(chanceNowPct = 20, chanceLaterPct = 60, hourlyPct = hourly, bringUmbrella = true)

        val day = 86_400_000L
        val today = Jakarta.startOfDayMillis(Jakarta.date(nowMillis))
        val card = CardScan(
            cardType = CardType.KMT,
            balanceRupiah = 27_500,
            atMillis = nowMillis - 2 * 60 * MIN,
            history = listOf(
                CardTrip(today, -3000, "Sudirman"),
                CardTrip(today - day, -3000, "Kranji"),
                CardTrip(today - day, -3000, "Sudirman"),
            ),
        )

        return WidgetSnapshot(
            route = Defaults.route,
            departures = departures,
            lastTrain = lastTrain,
            fare = fare,
            tripStops = tripStops,
            densityLevel = 2,
            rain = rain,
            air = AirQuality(aqi = 92, pm25 = 31.5, label = "Sedang"),
            nextHoliday = Holidays.next(Jakarta.dateIso(nowMillis)),
            quake = Quake(4.8, "85 km Barat Daya Kab. Sukabumi", 10, nowMillis - 3 * 60 * MIN, true),
            tj = TjInfo("Dukuh Atas", listOf("1", "1B", "6B"), 6),
            card = card,
            weekFareRupiah = 18_000,
            weekTrips = 6,
            mealsDoneToday = listOf(true, false, false),
            profile = Profile(),
            updatedAtMillis = nowMillis,
        )
    }
}
