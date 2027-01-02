package net.prototux.aare.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarProfileTest {
    @Test fun onlyAConnectedHandsFreeOrMusicCounts() {
        assertEquals(CarProfile.HANDS_FREE, CarProfile.connected(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTED))
        assertEquals(CarProfile.MUSIC, CarProfile.connected(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, BluetoothProfile.STATE_CONNECTED))
        for (state in listOf(BluetoothProfile.STATE_CONNECTING, BluetoothProfile.STATE_DISCONNECTING, BluetoothProfile.STATE_DISCONNECTED, -1)) {
            assertNull("$state", CarProfile.connected(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED, state))
        }
        assertNull(CarProfile.connected(BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothProfile.STATE_CONNECTED))
        assertNull(CarProfile.connected(null, BluetoothProfile.STATE_CONNECTED))
    }

    @Test fun theLogSaysWhatWasConnected() {
        assertEquals("neither hands-free nor music connected", CarProfile.describe(emptySet()))
        assertEquals("music connected", CarProfile.describe(setOf(CarProfile.MUSIC)))
        assertEquals("hands-free and music connected", CarProfile.describe(setOf(CarProfile.MUSIC, CarProfile.HANDS_FREE)))
        assertEquals("hands-free and music unknown", CarProfile.describe(null))
    }
}
