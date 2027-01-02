package net.prototux.aare.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.AttributionSource
import android.content.Context
import android.os.Build
import android.os.Parcel
import android.os.Process
import net.prototux.aare.privileged.HelperCaller
import net.prototux.aare.privileged.HiddenApi
import kotlin.system.exitProcess
import net.prototux.aare.privileged.PrivilegedCommand

/**
 * Runs in a process Shizuku starts with adb (shell) rights, which may answer a Bluetooth pairing
 * (setPairingConfirmation needs BLUETOOTH_PRIVILEGED, which apps can't hold) and turn Bluetooth on
 * and off without asking. Used by [BluetoothAutoPair] for the connected car only, and by
 * [PhoneBluetoothPower] at a drive's start and end; every failure is returned, not thrown, and the
 * app then leaves it to Android's own dialog.
 */
class ShellBluetoothService : IShellBluetooth.Stub {
    /** The only uid served ([HelperCaller]). */
    private val appUid: Int

    constructor() : this(null)

    /** Shizuku passes a Context (made for AARE's package) when the service has this constructor. */
    constructor(context: Context?) {
        appUid = HelperCaller.ofShizuku(context)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        HelperCaller.enforce(code, appUid, TAG)
        return super.onTransact(code, data, reply, flags)
    }

    // The shell holds the Bluetooth permissions; lint only sees AARE's manifest.
    @SuppressLint("MissingPermission")
    override fun confirmPairing(address: String): String? = withDevice(address) { device ->
        if (device.setPairingConfirmation(true)) null else "Bluetooth refused the confirmation"
    }

    @SuppressLint("MissingPermission")
    override fun setPin(address: String, pin: String): String? = withDevice(address) { device ->
        if (device.setPin(pin.toByteArray(Charsets.UTF_8))) null else "Bluetooth refused the PIN"
    }

    // Fixed commands, no input from the app.
    override fun enableBluetooth(): String? = PhoneBluetoothPower.runAsShell(on = true)

    override fun disableBluetooth(): String? = PhoneBluetoothPower.runAsShell(on = false)

    override fun phoneAddress(): String? = PhoneBluetoothAddress.answer(PrivilegedCommand.BluetoothAddress.run())

    override fun destroy() {
        exitProcess(0)
    }

    private inline fun withDevice(address: String, block: (BluetoothDevice) -> String?): String? = try {
        val adapter = shellAdapter() ?: return "no Bluetooth adapter"
        if (!BluetoothAdapter.checkBluetoothAddress(address)) return "invalid address"
        block(adapter.getRemoteDevice(address))
    } catch (e: Exception) {
        e.toString()
    }

    /**
     * An adapter whose calls are attributed to the shell, the uid running this process: the default
     * one would carry no package, or AARE's, and Bluetooth's permission checks would refuse it.
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun shellAdapter(): BluetoothAdapter? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                HiddenApi.exempt("Landroid/bluetooth/BluetoothAdapter;")
                val source = AttributionSource.Builder(Process.myUid()).setPackageName(SHELL_PACKAGE).build()
                return BluetoothAdapter::class.java.getMethod("createAdapter", AttributionSource::class.java).invoke(null, source) as BluetoothAdapter
            }
        }
        @Suppress("DEPRECATION")
        return BluetoothAdapter.getDefaultAdapter()
    }

    private companion object {
        const val TAG = "AareShellBluetooth"
        const val SHELL_PACKAGE = "com.android.shell"
    }
}
