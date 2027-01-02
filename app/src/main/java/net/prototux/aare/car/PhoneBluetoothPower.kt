package net.prototux.aare.car

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.privileged.FixedRun
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.ShizukuHelper
import net.prototux.aare.privileged.runFixed
import net.prototux.aare.service.ServiceNotifications
import java.util.concurrent.Executors

/**
 * Turns the phone's Bluetooth on when a car that takes calls through it (it lists a Bluetooth
 * service) connects, if the user chose so (`Settings.calls.bluetoothOnInCar`), and off again after the
 * drive if AARE turned it on (`Settings.calls.bluetoothOffAfterCar`). Without Bluetooth the car can't
 * connect hands-free, so calls stay on the phone, and nothing said why. Once it's on, [onTurnedOn]
 * (main thread) asks the car to connect.
 *
 * Since Android 13 an app may turn Bluetooth on only by asking the user. So: through Shizuku or
 * root when AARE may already use them, else a notification whose tap shows Android's own "turn on
 * Bluetooth?" prompt. Only once, at the start: Bluetooth turned off during the drive was turned off
 * by the user, and AARE only shows that notification.
 */
class PhoneBluetoothPower(private val context: Context, private val settings: Settings, private val onTurnedOn: () -> Unit) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    @Volatile private var stopped = false

    /** Main thread, once per session. Watches Bluetooth until [stop]; does nothing on a phone without it. */
    fun start() {
        val a = adapter ?: return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (stopped) return
                when (intent?.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_ON -> {
                        DiagLog.add("car bluetooth: the phone's Bluetooth is on")
                        cancelNotice()
                        onTurnedOn()
                    }
                    BluetoothAdapter.STATE_OFF -> {
                        DiagLog.add("car bluetooth: the phone's Bluetooth was turned off during the session")
                        // Turned on again after this, it's the user who did.
                        settings.calls.bluetoothTurnedOn = false
                        showNotice()
                    }
                }
            }
        }
        receiver = r
        // A protected system broadcast: delivered whatever the export flag.
        runCatching { ContextCompat.registerReceiver(context, r, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED) }
            .onFailure { Log.w(TAG, "register", it) }
        // After the last session's off, if that one is still to run: a quick reconnect ends on.
        worker.execute { if (!stopped && !a.isEnabled) turnOn() }
    }

    /** Main thread: the session ended. */
    fun stop() {
        stopped = true
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        cancelNotice()
        if (adapter != null) worker.execute(::afterSession)
    }

    /** Worker thread. */
    private fun turnOn() {
        DiagLog.add("car bluetooth: the phone's Bluetooth is off, so calls stay on the phone")
        if (airplaneMode()) {
            DiagLog.add("car bluetooth: airplane mode is on, so AARE leaves it off")
        } else {
            // Saved before it's done: if AARE ends right after, the next session still knows.
            settings.calls.bluetoothTurnedOn = true
            if (switch(true) && waitUntilOn()) return
            settings.calls.bluetoothTurnedOn = false
        }
        main.post { if (!stopped && adapter?.isEnabled != true) showNotice() }
    }

    /** Worker thread: off again after the drive, when AARE turned it on and the user chose so. */
    private fun afterSession() {
        when (afterDrive(ours = settings.calls.bluetoothTurnedOn, chosen = settings.calls.bluetoothOffAfterCar, enabled = adapter?.isEnabled == true, inCall = inCall())) {
            AfterDrive.TURN_OFF -> if (switch(false)) settings.calls.bluetoothTurnedOn = false
            AfterDrive.FORGET -> settings.calls.bluetoothTurnedOn = false
            AfterDrive.LEAVE -> {}
        }
    }

    /** Runs the command through Shizuku, else root; whether it did. Logs how, and what went wrong. */
    private fun switch(on: Boolean): Boolean {
        val state = Privileged.now(context)
        val (how, error) = when {
            state.bluetoothPairing -> "Shizuku" to viaShizuku(on)
            state.audioRoot -> "root" to runAsRoot(on)
            else -> return false
        }
        DiagLog.add("car bluetooth: turning Bluetooth ${if (on) "on" else "off"} through $how" + if (error == null) "" else " didn't work ($error)")
        return error == null
    }

    private fun waitUntilOn(): Boolean {
        repeat((WAIT_MS / WAIT_STEP_MS).toInt()) {
            if (adapter?.isEnabled == true) return true
            if (stopped) return true // it was asked for; what comes on after the session is undone by afterSession
            Thread.sleep(WAIT_STEP_MS)
        }
        DiagLog.add("car bluetooth: still off after ${WAIT_MS / 1000} s")
        return adapter?.isEnabled == true
    }

    /**
     * Asks the Bluetooth helper ([ShellBluetoothService]) once. A binding, and so a process, of its
     * own: ending it doesn't end the one that answers the car's pairing.
     */
    private fun viaShizuku(on: Boolean): String? {
        val binding = HelperBinding(ShizukuHelper(
            ShizukuHelper.args(context, ShellBluetoothService::class.java, "bluetooth_power"), IShellBluetooth.Stub::asInterface))
        return try {
            val helper = binding.connect(HELPER_MS) ?: return "the helper didn't start"
            runCatching { if (on) helper.enableBluetooth() else helper.disableBluetooth() }.getOrElse { "helper: ${it.message}" }
        } finally {
            binding.release()
        }
    }

    private fun airplaneMode() =
        android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0

    private fun inCall() = context.getSystemService(AudioManager::class.java)?.mode
        .let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }

    private fun cancelNotice() { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }

    private fun showNotice() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(ServiceNotifications.CHANNEL,
                context.getString(R.string.notif_channel_connection), NotificationManager.IMPORTANCE_LOW))
        }
        // Android's prompt needs BLUETOOTH_CONNECT from Android 12; without it, the Bluetooth settings.
        val canAsk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val open = if (canAsk) Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE) else Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
        val tap = PendingIntent.getActivity(context, NOTIFICATION_ID, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = context.getString(R.string.notif_bluetooth_off_text)
        val n = androidx.core.app.NotificationCompat.Builder(context, ServiceNotifications.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_bluetooth_off_title))
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }.onFailure { Log.w(TAG, "notify", it) }
    }

    /** What the end of a drive does with the phone's Bluetooth. */
    internal enum class AfterDrive { TURN_OFF, LEAVE, FORGET }

    companion object {
        private const val TAG = "AareBtPower"
        private const val NOTIFICATION_ID = 0xB7
        private const val WAIT_MS = 10_000L
        private const val WAIT_STEP_MS = 250L
        private const val HELPER_MS = 8_000L
        private const val COMMAND_MS = 10_000L

        /** Shared by every session, so the last one's off and the next one's on keep their order. */
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "aare-bt-power").apply { isDaemon = true } }

        /**
         * [ours]: AARE turned Bluetooth on and nobody turned it off since. [chosen]: off again after
         * the drive. A call going on may be on it: left alone, and the next drive's end decides.
         */
        internal fun afterDrive(ours: Boolean, chosen: Boolean, enabled: Boolean, inCall: Boolean): AfterDrive = when {
            !ours -> AfterDrive.LEAVE
            !chosen || !enabled -> AfterDrive.FORGET
            inCall -> AfterDrive.LEAVE
            else -> AfterDrive.TURN_OFF
        }

        /** The fixed commands: `cmd bluetooth_manager` is Android 13's, `svc bluetooth` covers Android 12. */
        internal fun commands(on: Boolean): List<List<String>> = (if (on) "enable" else "disable").let {
            listOf(listOf("cmd", "bluetooth_manager", it), listOf("svc", "bluetooth", it))
        }

        /** In the Shizuku helper: the first of [commands] that works. Null when one did, else what went wrong. */
        internal fun runAsShell(on: Boolean, run: (List<String>) -> FixedRun = { runFixed(it, COMMAND_MS) }): String? {
            var last: FixedRun? = null
            for (argv in commands(on)) { val r = run(argv); if (r.ok) return null; last = r }
            return last?.let { "${it.outcome} ${it.output}".trim() }
        }

        private fun runAsRoot(on: Boolean): String? =
            runAsShell(on) { runFixed(listOf("su", "-c", it.joinToString(" ")), COMMAND_MS) }
    }
}
