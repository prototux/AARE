package net.prototux.aare.car

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import net.prototux.aare.Settings

/** The phone's own Bluetooth address, which cars know it by. */
internal object PhoneBluetoothAddress {
    private val FORM = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
    /** What Android tells apps instead. */
    private const val PLACEHOLDER = "02:00:00:00:00:00"

    /**
     * Null if unknown. Prefer the user-set value; else try to read it (Android hides it from apps on
     * most devices, returning null or the placeholder).
     */
    @SuppressLint("MissingPermission", "HardwareIds") // checked right before
    fun find(context: Context, settings: Settings): String? {
        val set = settings.phoneBluetoothAddress.trim()
        val fromSecure = runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, "bluetooth_address")
        }.getOrNull()
        val fromAdapter = runCatching {
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
                context.getSystemService(BluetoothManager::class.java)?.adapter?.address else null
        }.getOrNull()
        return listOf(set, fromSecure, fromAdapter).firstOrNull(::isReal)
    }

    fun isReal(address: String?): Boolean = !address.isNullOrBlank() && address != PLACEHOLDER && address.matches(FORM)
}
