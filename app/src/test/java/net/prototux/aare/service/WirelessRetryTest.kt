package net.prototux.aare.service

import java.io.IOException
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.transport.wireless.WirelessException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The longer wireless retries and the Bluetooth checks stay with `changingWifi` screens; every other car keeps the usual ones. */
class WirelessRetryTest {
    private val unreachable = WirelessException("nothing took the Bluetooth connection", IOException("refused"), serviceUnreachable = true)
    private val silent = WirelessException("bootstrap failed", WirelessBootstrapException("hung up", whileNegotiating = true))

    @Test fun aCarThatHungUpWhileNegotiatingIsNotReadyForEveryCar() {
        assertTrue(wirelessCarNotReady(silent, changingWifi = false))
        assertTrue(wirelessCarNotReady(silent, changingWifi = true))
    }

    @Test fun nothingTakingTheBluetoothConnectionIsRetriedOnlyForAChangingWifiScreen() {
        assertFalse(wirelessCarNotReady(unreachable, changingWifi = false))
        assertTrue(wirelessCarNotReady(unreachable, changingWifi = true))
    }

    @Test fun otherFailuresAreNotRetried() {
        assertFalse(wirelessCarNotReady(WirelessException("lost the head unit's network"), changingWifi = true))
    }

    @Test fun otherCarsKeepTheUsualBudgetWithoutABluetoothCheck() {
        assertEquals(ProjectionService.WIRELESS_RETRIES, wirelessRetryBudget(changingWifi = false) { error("not asked for other cars") })
    }

    @Test fun aChangingWifiScreenGetsLongerOnlyWhileConnectedOverBluetooth() {
        assertEquals(ProjectionService.WIRELESS_RETRIES_WHILE_CONNECTED, wirelessRetryBudget(changingWifi = true) { true })
        assertEquals(ProjectionService.WIRELESS_RETRIES, wirelessRetryBudget(changingWifi = true) { false })
    }

    @Test fun aReconnectEndsWithoutBluetoothOnlyForAChangingWifiScreen() {
        assertTrue(reconnectEndsWithoutBluetooth(changingWifi = true) { false })
        assertFalse(reconnectEndsWithoutBluetooth(changingWifi = true) { true })
        // Adapters may drop Bluetooth once Wi-Fi is up and still reconnect: not even asked.
        assertFalse(reconnectEndsWithoutBluetooth(changingWifi = false) { error("not asked for other cars") })
    }
}
