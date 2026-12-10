package net.prototux.aare.car

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import net.prototux.aare.DiagLog

/**
 * Puts a phone call on the car's Bluetooth hands-free link as soon as Android lists it
 * (Settings.callsToCar), and logs how long that takes (always, while connected).
 *
 * Call audio doesn't go through the projection link but over the car's own hands-free link (HFP/SCO).
 * Getting in the car on a call, the call can stay on the phone for a long time after the car's
 * hands-free device shows up, even once picked on the phone. With this on, when a call is off-hook
 * during the session (or already was when it started), the car's SCO device is asked for with
 * AudioManager.setCommunicationDevice the moment it becomes available, and once more a moment
 * later if the call isn't there yet (CallToCarPlan has the rules). The request is given back to
 * Android when the call or the session ends.
 *
 * Telecom owns a cellular call's route: this is a request it may override or ignore, and it is not
 * repeated once the call has been on the car and moved off it (the user's choice). With routing off
 * ([route] false, or CallSpeaker taking calls to the speaker) it only logs. Android 12+ only, where
 * setCommunicationDevice exists; on older versions [start] does nothing.
 */
class CallToCar(context: Context, private val route: Boolean, private val carAddress: () -> String?) {
    private val context = context.applicationContext
    private val audio = this.context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val plan = CallToCarPlan(route)
    private var started = false
    /** This class asked for a route during the current call, so it is the one to clear it. */
    private var asked = false
    private var deviceCallback: AudioDeviceCallback? = null
    private var deviceListener: AudioManager.OnCommunicationDeviceChangedListener? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_OFFHOOK -> callStarted(atSessionStart = false)
                TelephonyManager.EXTRA_STATE_IDLE -> callEnded(sessionEnded = false)
            }
        }
    }

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (started || audio == null) return
        started = true
        runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { Log.w(TAG, "no call-state broadcasts", it) }
        if (Calls.state(context) == TelephonyManager.CALL_STATE_OFFHOOK) callStarted(atSessionStart = true)
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { context.unregisterReceiver(receiver) }
        callEnded(sessionEnded = true)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun callStarted(atSessionStart: Boolean) {
        if (!started || plan.inCall) return
        apply(plan.offHook(SystemClock.elapsedRealtime(), atSessionStart))
        listen()
        check()
    }

    private fun callEnded(sessionEnded: Boolean) {
        main.removeCallbacksAndMessages(null)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        unlisten()
        apply(plan.end(SystemClock.elapsedRealtime(), sessionEnded))
        asked = false
    }

    /** Hears devices come and go and the call's device change, only while a call is on. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun listen() {
        val am = audio ?: return
        if (deviceCallback == null) {
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = check()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = check()
            }
            runCatching { am.registerAudioDeviceCallback(cb, main) }.onSuccess { deviceCallback = cb }
        }
        if (deviceListener == null) {
            val l = AudioManager.OnCommunicationDeviceChangedListener { check() }
            runCatching { am.addOnCommunicationDeviceChangedListener(ContextCompat.getMainExecutor(context), l) }.onSuccess { deviceListener = l }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun unlisten() {
        val am = audio ?: return
        deviceCallback?.let { cb -> runCatching { am.unregisterAudioDeviceCallback(cb) } }
        deviceListener?.let { l -> runCatching { am.removeOnCommunicationDeviceChangedListener(l) } }
        deviceCallback = null; deviceListener = null
    }

    /** Re-reads the devices and lets the plan decide (main thread). */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun check() {
        if (!started || !plan.inCall) return
        val (available, current) = devices() ?: return
        apply(plan.devices(SystemClock.elapsedRealtime(), available, current, carAddress()))
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun retry() {
        if (!started || !plan.inCall) return
        val (available, current) = devices() ?: return
        apply(plan.retry(available, current, carAddress()))
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun devices(): Pair<List<CallToCarPlan.Device>, CallToCarPlan.Device?>? {
        val am = audio ?: return null
        return runCatching { am.availableCommunicationDevices.map(::device) to am.communicationDevice?.let(::device) }
            .onFailure { Log.w(TAG, "devices", it) }.getOrNull()
    }

    private fun apply(steps: List<CallToCarPlan.Step>) {
        for (step in steps) when (step) {
            is CallToCarPlan.Step.Log -> DiagLog.add(step.line)
            is CallToCarPlan.Step.Request -> request(step)
            CallToCarPlan.Step.ScheduleRetry -> main.postDelayed(::retryOnS, CallToCarPlan.SETTLE_MS)
            CallToCarPlan.Step.Clear -> clear()
        }
    }

    private fun retryOnS() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) retry()
    }

    private fun request(step: CallToCarPlan.Step.Request) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val am = audio ?: return
        val target = runCatching { am.availableCommunicationDevices.firstOrNull { it.id == step.device.id } }.getOrNull()
        val ok = target != null && runCatching { am.setCommunicationDevice(target) }.getOrDefault(false)
        asked = asked || ok
        DiagLog.add("call to car: route to the car ${if (step.again) "asked again" else "requested"} +${plan.ms(SystemClock.elapsedRealtime())} ms" +
            if (ok) "" else " (Android refused)")
    }

    private fun clear() {
        if (!asked || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching { audio?.clearCommunicationDevice() }.onFailure { Log.w(TAG, "clear", it) }
    }

    private companion object {
        const val TAG = "AareCallToCar"

        @RequiresApi(Build.VERSION_CODES.S)
        fun device(d: AudioDeviceInfo) = CallToCarPlan.Device(d.id, d.type, d.address.orEmpty(), name(d))

        fun name(d: AudioDeviceInfo): String {
            val kind = when (d.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "car/Bluetooth hands-free"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "phone earpiece"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "phone speaker"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired headset"
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
                AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
                else -> "type ${d.type}"
            }
            val product = d.productName?.toString()?.takeIf { it.isNotBlank() }
            return if (product != null && d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) "$kind \"$product\"" else kind
        }
    }
}
