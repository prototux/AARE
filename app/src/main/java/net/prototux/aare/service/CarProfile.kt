package net.prototux.aare.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile

/** What a car connects over its Bluetooth link once it has started: later than the link itself, and closer to when it takes a wireless setup. */
internal enum class CarProfile(val id: Int, val action: String, val label: String) {
    HANDS_FREE(BluetoothProfile.HEADSET, BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED, "hands-free"),
    MUSIC(BluetoothProfile.A2DP, BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, "music");

    companion object {
        /** The one a broadcast with [action] and [state] says has just connected, or null. */
        fun connected(action: String?, state: Int): CarProfile? =
            entries.firstOrNull { it.action == action && state == BluetoothProfile.STATE_CONNECTED }

        /** For the log: what was [up] when AARE dialled; null when Android didn't say. */
        fun describe(up: Set<CarProfile>?): String = when {
            up == null -> "hands-free and music unknown"
            up.isEmpty() -> "neither hands-free nor music connected"
            else -> entries.filter { it in up }.joinToString(" and ") { it.label } + " connected"
        }
    }
}
