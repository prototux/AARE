package net.prototux.aare.car

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import net.prototux.aare.DiagLog
import net.prototux.aare.permissions.Capability
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.ShizukuHelper
import java.util.concurrent.Executors

/**
 * Opt-in (Settings.autoPairCarBluetooth): pairs the phone with the connected car's Bluetooth for
 * calls without Android's pairing dialog. The checks are [BluetoothPairing]'s (the car's passkey or
 * PIN against Android's pairing request, [PairingCheck]); this only adds what an app can't do
 * itself, through Shizuku ([ShellBluetoothService]): confirm a numeric comparison that matched
 * (setPairingConfirmation needs BLUETOOTH_PRIVILEGED), or enter the car's PIN when AARE's own
 * setPin was refused. Only [carAddress], the address the head unit announced on its Android Auto
 * Bluetooth channel. Every step is logged; on any failure the pairing goes on in Android's dialog
 * as it would without this.
 *
 * One instance per pairing; it ends itself when the bond is made or failed, after [TIMEOUT_MS],
 * or with [stop] (the session ended).
 */
internal class BluetoothAutoPair(context: Context, private val carAddress: String) : BluetoothPairing.Privileged {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    /** Binder calls block: one at a time, in order, off the main and AAP threads. */
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "aare-autopair").apply { isDaemon = true } }
    /** Removed when this pairing ends; its death ends the pairing like any other failure. */
    private val binding = HelperBinding(
        ShizukuHelper(ShizukuHelper.args(context, ShellBluetoothService::class.java, "bluetooth"), IShellBluetooth.Stub::asInterface, remove = true),
    ) { stop("the Shizuku Bluetooth helper stopped") }
    private var receiver: BroadcastReceiver? = null
    @Volatile private var stopped = false

    fun start() {
        main.post {
            if (stopped) return@post
            listen()
            main.postDelayed({ stop("no pairing within ${TIMEOUT_MS / 1000} s") }, TIMEOUT_MS)
            work {
                // The helper first: it must be there when Android's pairing request comes.
                bind() ?: return@work stop("the Shizuku Bluetooth helper didn't start")
                log("asking Bluetooth to pair with the car")
                startBond()?.let { stop("couldn't start pairing ($it)") }
            }
        }
    }

    override val active: Boolean get() = !stopped && binding.current != null

    /** The car's passkey matched Android's ([BluetoothPairing]): confirm it for the user. */
    override fun confirmPairing() = call("confirming the passkey the car showed") { it.confirmPairing(carAddress) }

    /** AARE couldn't enter the car's PIN itself: the shell enters it. */
    override fun setPin(pin: String) = call("entering the PIN the car sent") { it.setPin(carAddress, pin) }

    /** Ends this pairing helper; [why] is logged. Any thread, idempotent. */
    fun stop(why: String? = null) {
        if (stopped) return
        stopped = true
        why?.let { log("$it; leaving the pairing to Android") }
        main.post {
            main.removeCallbacksAndMessages(null)
            receiver?.let { runCatching { context.unregisterReceiver(it) } }
            receiver = null
        }
        work { binding.release() }
        worker.shutdown()
    }

    /**
     * Starts the bond with the app's own permission (BLUETOOTH_CONNECT; no shell needed). Null when
     * started, or when there is nothing to start: already paired, or the car started it itself.
     */
    @SuppressLint("MissingPermission") // checked first; any other SecurityException is returned as the error
    private fun startBond(): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !Capability.hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)) {
            return "AARE lacks the Bluetooth permission"
        }
        val device = context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(carAddress) ?: return "no Bluetooth adapter"
        when {
            device.bondState == BluetoothDevice.BOND_BONDED || device.bondState == BluetoothDevice.BOND_BONDING -> null
            device.createBond() -> null
            else -> "Bluetooth refused to start pairing"
        }
    }.getOrElse { it.toString() }

    private fun listen() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                // Never another device: only the car this session is connected to.
                if (!device.address.equals(carAddress, ignoreCase = true) || stopped) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                    BluetoothDevice.BOND_BONDED -> { log("paired with the car"); stop() }
                    BluetoothDevice.BOND_NONE -> if (intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1) == BluetoothDevice.BOND_BONDING) stop("pairing failed")
                }
            }
        }
        // Sent by the Bluetooth stack, which is not our uid: exported.
        runCatching { ContextCompat.registerReceiver(context, r, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED) }
            .onSuccess { receiver = r }
            .onFailure { stop("can't follow the pairing (${it.message})") }
    }

    private fun call(what: String, block: (IShellBluetooth) -> String?) {
        if (stopped) return
        work {
            val h = binding.current ?: return@work stop("the Shizuku Bluetooth helper isn't connected")
            log(what)
            runCatching { block(h) }.getOrElse { it.toString() }?.let { stop("Shizuku couldn't answer the pairing ($it)") }
        }
    }

    /** Runs [task] on the worker, unless [stop] already shut it down. */
    private fun work(task: () -> Unit) {
        runCatching { worker.execute(task) }
    }

    /** Binds the helper (on the worker thread: Shizuku answers on the main one). */
    private fun bind(): IShellBluetooth? = binding.connect(5_000)

    private fun log(line: String) = DiagLog.add("car bluetooth: $line ($carAddress)")

    private companion object {
        /** The car shows its pairing prompt for about this long. */
        const val TIMEOUT_MS = 60_000L
    }
}
