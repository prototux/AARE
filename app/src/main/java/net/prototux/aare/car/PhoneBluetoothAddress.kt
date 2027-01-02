package net.prototux.aare.car

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.RemoteException
import net.prototux.aare.Settings
import net.prototux.aare.privileged.FixedRun
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.PrivilegedCommand
import net.prototux.aare.privileged.ShizukuHelper
import net.prototux.aare.privileged.runFixed

/** The phone's own Bluetooth address, which cars know it by. */
internal object PhoneBluetoothAddress {
    private val FORM = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
    /** What Android tells apps instead. */
    private const val PLACEHOLDER = "02:00:00:00:00:00"
    private const val HELPER_MS = 8_000L
    /** The root manager may ask the user first. */
    private const val ROOT_MS = 10_000L

    /**
     * Null if unknown. Prefer the user-set value; else try to read it (Android hides it from apps on
     * most devices, returning null or the placeholder).
     */
    @SuppressLint("MissingPermission", "HardwareIds") // checked right before
    fun find(context: Context, settings: Settings): String? {
        val set = settings.link.phoneBluetoothAddress.trim()
        val fromSecure = runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, "bluetooth_address")
        }.getOrNull()
        val fromAdapter = runCatching {
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
                context.getSystemService(BluetoothManager::class.java)?.adapter?.address else null
        }.getOrNull()
        return listOf(set, fromSecure, fromAdapter).firstOrNull(::isReal)
    }

    /**
     * Like [find], else read once through Shizuku or root and kept. Not simply part of [find]: what that returns is told to
     * every car, and cars that work without it shouldn't start pairing because of an update. Not on the main thread, see [ask].
     */
    fun own(context: Context, settings: Settings): String? = find(context, settings)
        ?: settings.link.phoneBluetoothAddressRead.takeIf(::isReal)
        ?: ask(context)?.also { settings.link.phoneBluetoothAddressRead = it }

    /** Through Shizuku or root, where AARE may use them already. Blocks for some seconds at worst: not on the main thread. */
    private fun ask(context: Context): String? {
        val rights = Privileged.now(context)
        return when {
            !rights.phoneAddress -> null
            rights.shizukuReady -> viaShizuku(context)
            else -> answer(runFixed(listOf("su", "-c", PrivilegedCommand.BluetoothAddress.argv.joinToString(" ")), ROOT_MS))
        }
    }

    private fun viaShizuku(context: Context): String? {
        val binding = HelperBinding(ShizukuHelper(ShizukuHelper.args(context, ShellBluetoothService::class.java, "bluetooth_address"), IShellBluetooth.Stub::asInterface))
        return try { binding.connect(HELPER_MS)?.phoneAddress()?.takeIf(::isReal) } catch (_: RemoteException) { null } finally { binding.release() }
    }

    /** What [PrivilegedCommand.BluetoothAddress] read, or null for anything but an address. */
    fun answer(run: FixedRun): String? = run.output.trim().uppercase().takeIf { run.ok && isReal(it) }

    fun isReal(address: String?): Boolean = !address.isNullOrBlank() && address != PLACEHOLDER && address.matches(FORM)
}
