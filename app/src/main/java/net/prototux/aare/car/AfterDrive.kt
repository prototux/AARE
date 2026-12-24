package net.prototux.aare.car

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import net.prototux.aare.DiagLog
import net.prototux.aare.notify.CarNotificationListener

/**
 * The phone's sound for some minutes after a drive, for the connection log: where it goes, how
 * loud, and what plays, a line each time that changes ("after the car: …"). A phone that stays
 * silent after the car may still send its sound to the car's Bluetooth, be muted, or have an app
 * that only says it plays: this tells which. Only reads. Main thread.
 */
internal object AfterDrive {
    private val main = Handler(Looper.getMainLooper())
    private var check: Runnable? = null

    /** The car went: follows the phone's sound from now on, in place of what an earlier drive left. */
    fun start(context: Context) {
        stop()
        val app = context.applicationContext
        val began = SystemClock.elapsedRealtime()
        var last: String? = null
        check = object : Runnable {
            override fun run() {
                val after = SystemClock.elapsedRealtime() - began
                val now = runCatching { read(app).line() }.getOrElse { "can't tell the phone's sound (${it.message})" }
                if (now != last) DiagLog.add("after the car, ${after / 1000} s: $now")
                last = now
                if (after < FOR_MS) main.postDelayed(this, EVERY_MS)
            }
        }.also { main.postDelayed(it, FIRST_MS) }
    }

    /** A new drive begins. */
    fun stop() {
        check?.let(main::removeCallbacks)
        check = null
    }

    /** The phone's sound as it is now. */
    data class Sound(
        /** Where music goes: [AudioDeviceInfo] types. */
        val outputs: List<Int>,
        val volume: Int,
        val maxVolume: Int,
        val muted: Boolean,
        /** A Bluetooth output is connected, used or not. */
        val bluetooth: Boolean,
        /** [AudioManager.getMode]. */
        val mode: Int,
        /** Something is heard, or would be at a higher volume. */
        val active: Boolean,
        /** The media sessions that play or could: package and [PlaybackState] state. */
        val apps: List<Pair<String, Int>>,
    ) {
        fun line(): String = listOfNotNull(
            "sound goes to " + outputs.map(::outputName).distinct().ifEmpty { listOf("nowhere known") }.joinToString(" and "),
            "volume $volume/$maxVolume" + if (muted) " MUTED" else "",
            if (bluetooth) "Bluetooth audio connected" else "no Bluetooth audio",
            when (mode) {
                AudioManager.MODE_NORMAL -> null
                AudioManager.MODE_RINGTONE -> "ringing"
                AudioManager.MODE_IN_CALL -> "in a call"
                AudioManager.MODE_IN_COMMUNICATION -> "in an app's call"
                else -> "audio mode $mode"
            },
            if (active) "sound is playing" else "nothing sounds",
            apps.joinToString { (app, state) -> "$app ${stateName(state)}" }.ifEmpty { "no app has media" },
        ).joinToString("; ")
    }

    private fun read(context: Context): Sound {
        val am = context.getSystemService(AudioManager::class.java)
        val all = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        // Before Android 13 the route itself isn't told: the outputs that are there.
        val route = if (Build.VERSION.SDK_INT >= 33) am.getAudioDevicesForAttributes(music).map { it.type } else all
        val sessions = runCatching {
            context.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(context, CarNotificationListener::class.java))
        }.getOrDefault(emptyList())
        return Sound(
            outputs = route, volume = am.getStreamVolume(AudioManager.STREAM_MUSIC), maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            muted = am.isStreamMute(AudioManager.STREAM_MUSIC), bluetooth = all.any { it in BLUETOOTH }, mode = am.mode, active = am.isMusicActive,
            apps = sessions.filter { it.packageName != context.packageName }
                .mapNotNull { c -> c.playbackState?.state?.takeIf { it != PlaybackState.STATE_NONE && it != PlaybackState.STATE_STOPPED }?.let { c.packageName to it } }
                .take(MAX_APPS),
        )
    }

    private fun outputName(type: Int) = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "the phone's speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "the phone's earpiece"
        in BLUETOOTH -> "Bluetooth"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "a capture"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "headphones"
        else -> "output type $type"
    }

    private fun stateName(state: Int) = when (state) {
        PlaybackState.STATE_PLAYING -> "plays"
        PlaybackState.STATE_PAUSED -> "paused"
        PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> "loads"
        PlaybackState.STATE_ERROR -> "has an error"
        else -> "in state $state"
    }

    @Suppress("InlinedApi") // plain ints: older phones never report them
    private val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID)

    /** The car's Bluetooth goes a moment after its session does. */
    private const val FIRST_MS = 1_000L
    private const val EVERY_MS = 3_000L
    private const val FOR_MS = 5 * 60_000L
    private const val MAX_APPS = 4
}
