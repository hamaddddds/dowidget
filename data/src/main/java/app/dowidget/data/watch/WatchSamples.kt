package app.dowidget.data.watch

/** Fixed sample states for watch renders and tests. Nothing real: no card ID, made-up times. */
object WatchSamples {
    private const val MIN = 60_000L

    fun state(now: Long, firstInMin: Int = 7, card: Int? = 0, trains: Int = 6): WatchState {
        val first = now + firstInMin * MIN
        val list = (0 until trains).map { i ->
            val d = first + i * 11 * MIN
            WatchTrain(d, d + 33 * MIN, "2", "Kampung Bandan", "Cikarang Line", 0xFF25B8EB)
        }
        val stops = listOf("Kranji", "Klender Baru", "Klender", "Jatinegara", "Manggarai", "Sudirman")
            .mapIndexed { i, n -> WatchStop(n, first + i * 6 * MIN) }
        return WatchState(
            fromCode = "KRI", fromName = "Kranji", toCode = "SUD", toName = "Sudirman",
            trains = list, lastTrainAt = now + 10 * 60 * MIN, fareRupiah = 3000, car = 1, exitHint = "Pintu B",
            stops = stops, cardBalance = card, cardAt = card?.let { now - 30 * MIN },
            nickname = "ham", updatedAt = now - 2 * MIN, sentAt = now - 2 * MIN,
        )
    }

    fun naik(now: Long, alertInMin: Int = 4): WatchNaik {
        val stops = listOf("Kranji", "Klender", "Jatinegara", "Manggarai", "Sudirman")
            .mapIndexed { i, n -> WatchStop(n, now + (i - 3) * 6 * MIN + alertInMin * MIN) }
        return WatchNaik(true, "Sudirman", stops, stops[stops.size - 2].at, stops.last().at, now)
    }
}
