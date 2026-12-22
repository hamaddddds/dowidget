package app.dowidget.data.repo

import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.CommuteParsers
import app.dowidget.data.api.OperatorDto
import app.dowidget.data.internal.DiskCache
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
internal data class LineInfo(val key: String, val name: String, val color: Long)

/** "KCI:C" -> name and color, from /operators (cached a week) with a bundled fallback for rail lines. */
internal class LineDirectory(private val api: CommuteApi, private val cache: DiskCache, private val clock: () -> Long) {
    @Volatile private var map: Map<String, LineInfo> = FALLBACK
    @Volatile private var loaded = false

    suspend fun load(allowNetwork: Boolean) {
        if (!allowNetwork && loaded) return
        loaded = true
        val cached = cache.read(NAME, ListSerializer(LineInfo.serializer()))
        if (cached != null) map = FALLBACK + cached.data.associateBy { it.key }
        val stale = cached == null || clock() - cached.savedAt > 7 * DAY
        if (allowNetwork && stale) {
            try {
                val list = fromOperators(api.operators())
                cache.write(NAME, ListSerializer(LineInfo.serializer()), list, clock())
                map = FALLBACK + list.associateBy { it.key }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // keep cached or bundled
            }
        }
    }

    fun get(key: String?): LineInfo {
        if (key == null) return UNKNOWN
        return map[key] ?: LineInfo(key, key.substringAfter(':'), UNKNOWN.color)
    }

    companion object {
        private const val NAME = "lines"
        private const val DAY = 86_400_000L
        val UNKNOWN = LineInfo("", "Kereta", 0xFF8E8E93)

        fun fromOperators(ops: List<OperatorDto>): List<LineInfo> = ops.flatMap { op ->
            op.lines.map { l -> LineInfo("${op.code}:${l.lineCode}", l.name, CommuteParsers.parseColor(l.colorCode, UNKNOWN.color)) }
        }

        /** From /operators on 2026-12-21. */
        val FALLBACK: Map<String, LineInfo> = listOf(
            LineInfo("KCI:C", "Lin Cikarang", 0xFF25B8EB),
            LineInfo("KCI:B", "Lin Bogor", 0xFFEE3D43),
            LineInfo("KCI:R", "Lin Rangkasbitung", 0xFF96C83E),
            LineInfo("KCI:T", "Lin Tangerang", 0xFFC15F28),
            LineInfo("KCI:TP", "Lin Tanjung Priok", 0xFFED4F98),
            LineInfo("KCI:A", "Lin Soekarno-Hatta", 0xFF262262),
            LineInfo("MRTJ:M", "Lin Utara Selatan", 0xFFCA2A51),
            LineInfo("LRTJ:S", "Lin Selatan", 0xFFF26324),
            LineInfo("LRTJBDB:BK", "Lin Bekasi", 0xFF006838),
            LineInfo("LRTJBDB:CB", "Lin Cibubur", 0xFF21409A),
            LineInfo("APCGK:KLB", "Lin Kalayang Bandara", 0xFF6D6E71),
        ).associateBy { it.key }
    }
}
