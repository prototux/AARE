package net.prototux.aare.aap.wireless

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SdpThrottleTest {
    private val throttle = SdpThrottle()

    private fun SdpThrottle.shouldQuery(bonded: Boolean, hasAaUuid: Boolean, cachedUuidsEmpty: Boolean, lastQueriedAtMs: Long?, nowMs: Long) =
        shouldQuery(bonded, hasAaUuid, cachedUuidsEmpty, connected = true, anotherOffersIt = true, lastQueriedAtMs = lastQueriedAtMs, nowMs = nowMs)

    @Test
    fun aCarThatListsTheServiceLateIsAskedEachTimeItConnects() {
        val t0 = 1_000_000_000L
        fun asked(connected: Boolean, anotherOffersIt: Boolean, bonded: Boolean = true, hasAaUuid: Boolean = false) = throttle.shouldQuery(
            bonded, hasAaUuid, cachedUuidsEmpty = false, connected = connected, anotherOffersIt = anotherOffersIt, lastQueriedAtMs = t0, nowMs = t0 + 96_000)
        assertTrue("no other device offers it: 96 s later is fine (#676)", asked(connected = true, anotherOffersIt = false))
        assertFalse("next to an adapter: once a day", asked(connected = true, anotherOffersIt = true))
        assertFalse("out of reach: once a day", asked(connected = false, anotherOffersIt = false))
        assertFalse(asked(connected = true, anotherOffersIt = false, bonded = false))
        assertFalse("nothing to ask", asked(connected = true, anotherOffersIt = false, hasAaUuid = true))
    }

    @Test
    fun sdpQueryThrottledForCarNativeBluetooth() {
        val t0 = 1_000_000_000L
        val oneHourLater = t0 + 60 * 60 * 1_000L
        val twentyFiveHoursLater = t0 + 25 * 60 * 60 * 1_000L

        // Unbonded or already known AA head unit never triggers SDP.
        assertFalse(throttle.shouldQuery(bonded = false, hasAaUuid = false, cachedUuidsEmpty = true, lastQueriedAtMs = null, nowMs = t0))
        assertFalse(throttle.shouldQuery(bonded = true, hasAaUuid = true, cachedUuidsEmpty = false, lastQueriedAtMs = null, nowMs = t0))

        // Bonded device with null/empty cached UUIDs is queried.
        assertTrue(throttle.shouldQuery(bonded = true, hasAaUuid = false, cachedUuidsEmpty = true, lastQueriedAtMs = t0, nowMs = oneHourLater))

        // Car's native BT (non-empty cached UUIDs without AA_UUID): queried once initially, then skipped for 24 h.
        assertTrue(throttle.shouldQuery(bonded = true, hasAaUuid = false, cachedUuidsEmpty = false, lastQueriedAtMs = null, nowMs = t0))
        assertFalse(throttle.shouldQuery(bonded = true, hasAaUuid = false, cachedUuidsEmpty = false, lastQueriedAtMs = t0, nowMs = oneHourLater))
        assertTrue(throttle.shouldQuery(bonded = true, hasAaUuid = false, cachedUuidsEmpty = false, lastQueriedAtMs = t0, nowMs = twentyFiveHoursLater))
    }
}
