package net.prototux.aare.host

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyGateTest {
    private val gate = ReplyGate()

    @Test
    fun aTokenIsCurrentUntilClose() {
        val token = gate.open()
        assertTrue(gate.isCurrent(token))
        assertTrue(gate.isCurrent(gate.current))
        gate.close()
        assertFalse(gate.isCurrent(token))
    }

    @Test
    fun afterCloseAndANewOpenTheOldTokenIsStale() {
        val old = gate.open()
        gate.close()
        val new = gate.open()
        assertFalse(gate.isCurrent(old))
        assertTrue(gate.isCurrent(new))
    }

    /** A connect without a cleanup before it: the gate alone ends the earlier session. */
    @Test
    fun aSecondOpenWithoutCloseMakesTheFirstTokenStale() {
        val first = gate.open()
        val second = gate.open()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun closeTwiceIsHarmless() {
        gate.open()
        gate.close()
        gate.close()
        assertNull(gate.current)
        assertTrue(gate.isCurrent(gate.open()))
    }

    @Test
    fun noSessionMeansNoCurrentToken() {
        assertNull(gate.current)
        assertFalse(gate.isCurrent(gate.current))
        gate.close()
        assertFalse(gate.isCurrent(null))
    }

    /** The resize restart: the old session's last call fails once the new one is connecting. */
    @Test
    fun restartOldSessionsFailureArrivesAfterTheNewConnectIsDropped() {
        gate.open()
        val lastCallOfOldSession = gate.current
        gate.close() // cleanup()
        val newSession = gate.open() // connect()
        assertFalse(gate.isCurrent(lastCallOfOldSession))
        assertTrue(gate.isCurrent(newSession))
    }

    /** The app answers its handshake after the wait ran out and the driver tried again. */
    @Test
    fun timeoutRetryOldHandshakeSuccessArrivesIsDropped() {
        val handshake = gate.open()
        gate.close() // the timeout failed the attempt
        assertFalse(gate.isCurrent(handshake)) // an answer before the retry
        val retry = gate.open()
        assertFalse(gate.isCurrent(handshake)) // and after it
        assertTrue(gate.isCurrent(retry))
    }
}
