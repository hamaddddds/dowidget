package app.dowidget.data.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchContractTest {
    private val now = 1797916800000L

    @Test fun stateRoundTrips() {
        val s = WatchSamples.state(now)
        assertEquals(s, WatchCodec.decodeState(WatchCodec.encode(s)))
    }

    @Test fun naikRoundTripsAndAlertsAtStopBeforeLast() {
        val n = WatchSamples.naik(now)
        assertEquals(n, WatchCodec.decodeNaik(WatchCodec.encode(n)))
        assertEquals(n.stops[n.stops.size - 2].at, n.alertAt)
    }

    @Test fun badJsonIsNull() {
        assertNull(WatchCodec.decodeState("{nope"))
        assertNull(WatchCodec.decodeNaik(null))
    }

    @Test fun unknownKeysIgnored() {
        val raw = WatchCodec.encode(WatchSamples.state(now)).dropLast(1) + ",\"future\":1}"
        assertEquals("SUD", WatchCodec.decodeState(raw)?.toCode)
    }
}
