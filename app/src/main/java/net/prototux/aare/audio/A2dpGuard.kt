package net.prototux.aare.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the phone's media route on Bluetooth while AARE is running.
 *
 * Any app with MODIFY_AUDIO_SETTINGS can call `AudioManager.setBluetoothA2dpOn(false)`, which sets
 * AudioSystem.FOR_MEDIA to FORCE_NO_BT_A2DP for the whole phone. Some music/radio apps do that on
 * purpose (usually to force their own sound out of the speaker). Once that happens, every other app —
 * including Waze's guidance stream — is stuck on the speaker even though the head unit is connected.
 *
 * This is deliberately a *route watchdog*, not a patch of a particular app: it works with any app
 * that flips the switch, and it needs no root, Shizuku or privileged permission. AARE already holds
 * MODIFY_AUDIO_SETTINGS, so it can put FOR_MEDIA back to FORCE_NONE. It only runs for the lifetime of
 * ProjectionService (a drive), and only when an A2DP output is actually present.
 */
object A2dpGuard {
    private const val CHECK_INTERVAL_MS = 2_000L

    private var job: Job? = null

    /** Starts watching; harmless if already started. [log] goes to the in-app connection log. */
    fun start(scope: CoroutineScope, context: Context, log: (String) -> Unit) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val am = app.getSystemService(AudioManager::class.java)
                if (am != null && hasA2dpOutput(am) && !isBluetoothA2dpOn(am)) {
                    val restored = runCatching {
                        @Suppress("DEPRECATION") am.setBluetoothA2dpOn(true)
                    }
                    log(if (restored.isSuccess)
                        "A2DP guard: Bluetooth media restored (another app disabled it)"
                    else
                        "A2DP guard: could not restore Bluetooth media: ${restored.exceptionOrNull()?.message}")
                }
                delay(CHECK_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** False exactly when FOR_MEDIA == FORCE_NO_BT_A2DP. */
    private fun isBluetoothA2dpOn(am: AudioManager): Boolean =
        runCatching { @Suppress("DEPRECATION") am.isBluetoothA2dpOn }.getOrDefault(true)

    private fun hasA2dpOutput(am: AudioManager): Boolean =
        runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        }.getOrDefault(false)
}
