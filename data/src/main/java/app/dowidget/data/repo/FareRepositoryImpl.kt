package app.dowidget.data.repo

import app.dowidget.data.Fare
import app.dowidget.data.FareRepository
import app.dowidget.data.Route
import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.FareResultDto
import app.dowidget.data.internal.DiskCache

/** Fares per station pair, cached 30 days (stale fare is kept if the API is down). */
internal class FareRepositoryImpl(
    private val api: CommuteApi,
    private val cache: DiskCache,
    private val lines: LineDirectory,
    private val clock: () -> Long,
) : FareRepository {

    private fun name(route: Route) = "fare_${route.from.id}_${route.to.id}"

    internal suspend fun result(route: Route, allowNetwork: Boolean): FareResultDto? {
        if (route.from.id == route.to.id) return null
        val cached = cache.read(name(route), FareResultDto.serializer())
        val fresh = cached != null && clock() - cached.savedAt < MAX_AGE
        if (allowNetwork && !fresh) {
            try {
                val dto = api.fare(route.from.id, route.to.id)
                cache.write(name(route), FareResultDto.serializer(), dto, clock())
                return dto
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // use stale
            }
        }
        return cached?.data
    }

    internal suspend fun fareInternal(route: Route, allowNetwork: Boolean): Fare? {
        val dto = result(route, allowNetwork) ?: return null
        return Mappers.fare(dto) { lines.get(it) }
    }

    override suspend fun fare(route: Route): Fare? {
        lines.load(allowNetwork = true)
        return fareInternal(route, allowNetwork = true)
    }

    companion object {
        private const val MAX_AGE = 30L * 86_400_000L
    }
}
