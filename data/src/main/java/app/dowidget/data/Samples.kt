package app.dowidget.data

/** STUB: Agent 2 replaces the body. Pure, no network: a lively demo snapshot for previews and first launch. */
object Samples {
    fun snapshot(nowMillis: Long): WidgetSnapshot = WidgetSnapshot(
        route = Defaults.route, departures = emptyList(), lastTrain = null, fare = null, tripStops = emptyList(),
        densityLevel = null, rain = null, air = null, nextHoliday = null, quake = null, tj = null, card = null,
        weekFareRupiah = 0, weekTrips = 0, mealsDoneToday = listOf(false, false, false), profile = Profile(),
        updatedAtMillis = nowMillis,
    )
}
