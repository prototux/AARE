package net.prototux.aare.transport

import net.prototux.aare.transport.wireless.WirelessReconnect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WirelessReconnectTest {
    private val drop = IOException("read failed")

    @Test
    fun aFailureIsADropUnlessSomeoneEndedOrRefusedIt() {
        assertTrue(WirelessReconnect.linkDropped(drop, goodbye = false, refused = false))
        assertFalse("a bye-bye from either side", WirelessReconnect.linkDropped(null, goodbye = false, refused = false))
        assertFalse("the car's goodbye before the car screen", WirelessReconnect.linkDropped(drop, goodbye = true, refused = false))
        assertFalse("a refused certificate", WirelessReconnect.linkDropped(drop, goodbye = false, refused = true))
    }

    /** A car that closes every session before the car screen gets the five attempts once, not for ever. */
    @Test
    fun aCarThatNeverGetsToTheCarScreenIsGivenUpOn() {
        var used = 0
        val waits = mutableListOf<Long>()
        while (waits.size < 20) {
            used = WirelessReconnect.usedAfter(sessionMs = 15_000, onCarScreen = false, used = used)
            waits += WirelessReconnect.delayBefore(used + 1) ?: break
            used++
        }
        assertEquals(listOf(3_000L, 6_000L, 9_000L, 12_000L, 15_000L), waits)
    }

    @Test
    fun reconnectsOnlyWhileTheCarIsStillThere() {
        assertTrue(WirelessReconnect.shouldReconnect(linkDropped = true, userEnded = false, wirelessEnabled = true, bonded = true, bluetoothDisconnected = false))
        assertFalse(WirelessReconnect.shouldReconnect(linkDropped = false, userEnded = false, wirelessEnabled = true, bonded = true, bluetoothDisconnected = false))
        assertFalse(WirelessReconnect.shouldReconnect(linkDropped = true, userEnded = true, wirelessEnabled = true, bonded = true, bluetoothDisconnected = false))
        assertFalse(WirelessReconnect.shouldReconnect(linkDropped = true, userEnded = false, wirelessEnabled = false, bonded = true, bluetoothDisconnected = false))
        assertFalse("unpaired", WirelessReconnect.shouldReconnect(linkDropped = true, userEnded = false, wirelessEnabled = true, bonded = false, bluetoothDisconnected = false))
        assertFalse("ignition off", WirelessReconnect.shouldReconnect(linkDropped = true, userEnded = false, wirelessEnabled = true, bonded = true, bluetoothDisconnected = true))
    }

    @Test
    fun bluetoothDisconnectsAroundTheDropEndIt() {
        val droppedAt = 100_000L
        assertFalse("never disconnected", WirelessReconnect.bluetoothWentDown(null, droppedAt))
        assertTrue("just before the drop", WirelessReconnect.bluetoothWentDown(droppedAt - 5_000, droppedAt))
        assertTrue("after it", WirelessReconnect.bluetoothWentDown(droppedAt + 9_000, droppedAt))
        assertFalse("an adapter that hung up its Bluetooth after the bootstrap",
            WirelessReconnect.bluetoothWentDown(droppedAt - WirelessReconnect.BLUETOOTH_DROP_WINDOW_MS - 1, droppedAt))
    }

    @Test
    fun fiveAttemptsWithGrowingWaits() {
        assertEquals(listOf(3_000L, 6_000L, 9_000L, 12_000L, 15_000L), (1..5).map { WirelessReconnect.delayBefore(it) })
        assertNull(WirelessReconnect.delayBefore(6))
        assertNull(WirelessReconnect.delayBefore(0))
    }

    /** The waits of a whole series in which each attempt takes 10 s and fails, to a car whose Bluetooth [connected] tells at each time. */
    private fun waits(mayPass: Boolean = true, connected: (Long) -> Boolean?): List<Long> {
        var now = 0L
        val waits = mutableListOf<Long>()
        while (waits.size < 100) {
            val wait = WirelessReconnect.delayBefore(waits.size + 1) ?: WirelessReconnect.delayWhileThere(connected(now), mayPass, now) ?: break
            waits += wait
            now += wait + 10_000
        }
        return waits
    }

    @Test
    fun aCarThatIsStillThereIsDialledForTenMinutes() {
        val waits = waits { true }
        assertEquals(setOf(WirelessReconnect.THERE_EVERY_MS), waits.drop(5).toSet())
        assertTrue("${waits.size} attempts", waits.size in 15..30)
    }

    @Test
    fun withItsBluetoothDownTheBudgetIsAll() {
        assertEquals(5, waits { false }.size)
        assertEquals("nor when Android won't say", 5, waits { null }.size)
        assertEquals("gone after two minutes", 6, waits { it < 120_000 }.size)
    }

    /** The driver said no to the car's Wi-Fi, or the session was refused: asking on and on helps nobody. */
    @Test
    fun aFailureThatStaysEndsWithTheBudget() = assertEquals(5, waits(mayPass = false) { true }.size)

    @Test
    fun aCarNobodyAnswersInIsGoneOnceItsBluetoothIsDownToo() {
        assertTrue(WirelessReconnect.gone(unreachable = true, connected = false, overWifiToo = false))
        assertFalse("switched on, only busy", WirelessReconnect.gone(unreachable = true, connected = true, overWifiToo = false))
        assertFalse("Android won't say", WirelessReconnect.gone(unreachable = true, connected = null, overWifiToo = false))
        assertFalse("an adapter that hangs up after the setup took the dial", WirelessReconnect.gone(unreachable = false, connected = false, overWifiToo = false))
        assertFalse("its Wi-Fi may be next", WirelessReconnect.gone(unreachable = true, connected = false, overWifiToo = true))
    }

    @Test
    fun aSessionThatRanAWhileStartsAFreshBudget() {
        assertEquals(0, WirelessReconnect.usedAfter(sessionMs = 5 * 60_000, onCarScreen = true, used = 3))
        assertEquals("a link that drops again at once keeps counting", 3, WirelessReconnect.usedAfter(sessionMs = 10_000, onCarScreen = true, used = 3))
        assertEquals("one that only took long to fail too", 3, WirelessReconnect.usedAfter(sessionMs = 60_000, onCarScreen = false, used = 3))
        assertEquals(0, WirelessReconnect.usedAfter(sessionMs = 10_000, onCarScreen = true, used = 0))
    }
}
