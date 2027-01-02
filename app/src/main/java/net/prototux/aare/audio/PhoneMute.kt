package net.prototux.aare.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import net.prototux.aare.DiagLog

/**
 * Keeps the phone's media volume at 0 while the car plays a copy of its sound.
 *
 * Screen-capture audio copies what apps play before the phone's volume is applied (checked in the
 * car: media volume 0 leaves the car's sound unchanged), but it can't stop the phone playing it
 * too. Muting the phone's media volume silences the original only. The volume to restore is saved
 * first, so a drive that never ended cleanly (the app killed while connected) is undone by
 * [recover] at the next start, like [net.prototux.aare.car.DrivingMode].
 *
 * Apps can refuse to be captured (the Claude app's read-aloud does): the car gets silence from
 * them, so while one plays the phone's volume is put back and they're heard from the phone rather
 * than not at all. Muted again shortly after it stops.
 */
class PhoneMute(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val prefs = state(context)

    private val main = Handler(Looper.getMainLooper())
    private var wanted = false
    private var heldOpen = false

    // Screen-capture audio is Android 10+ (API 29); keep AudioPlaybackCallback out of <init> on API 23-25.
    private val playback by lazy {
        @RequiresApi(Build.VERSION_CODES.Q)
        object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = update(configs)
        }
    }
    /** Whether the phone's media volume is meant to be muted now (main thread). */
    val on: Boolean get() = wanted

    private val muteAgain = Runnable { if (wanted && heldOpen) { heldOpen = false; mute() } }

    /**
     * Mutes ([on]) or restores the phone's media volume. Idempotent. Main thread. Restoring, the
     * volume rises back over [RAMP_MS], starting [restoreAfterMs] later, e.g. once a pause's
     * fade-out is over, which would otherwise play from the phone as the car goes. A session
     * muting meanwhile keeps it muted.
     */
    fun set(on: Boolean, restoreAfterMs: Long = 0L) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (on) cancelPendingRestore()
        if (on == wanted) { if (!on && pending == null) unmute(RESTORED); return }
        wanted = on
        if (on) {
            runCatching { am.registerAudioPlaybackCallback(playback, main) }
            update(runCatching { am.activePlaybackConfigurations }.getOrDefault(emptyList()))
        } else {
            runCatching { am.unregisterAudioPlaybackCallback(playback) }
            main.removeCallbacks(muteAgain)
            heldOpen = false
            if (mutedByAnother) return
            mutedBy = null
            // The session's end: the volume comes back over RAMP_MS rather than all at once.
            cancelPendingRestore()
            rampBack(am, prefs, restoreAfterMs)
        }
    }

    /** A newer session keeps the phone muted by now (a session can end after the next one began): the volume is its to put back. */
    private val mutedByAnother: Boolean get() = mutedBy.let { it != null && it !== this }

    /** Puts the volume back, unless it is another session's ([mutedByAnother]); true if it did. */
    private fun unmute(why: String?): Boolean {
        if (mutedByAnother) return false
        mutedBy = null
        return restore(am, prefs, why)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun update(configs: List<AudioPlaybackConfiguration>) {
        if (!wanted) return
        if (configs.any { blocksCapture(it.audioAttributes) }) {
            main.removeCallbacks(muteAgain)
            if (!heldOpen) {
                heldOpen = true
                if (unmute(null)) DiagLog.add("car audio: an app that can't be captured is playing, phone volume back on")
            }
        } else if (heldOpen) {
            // Not at once: a voice reading aloud can drop its player between sentences.
            main.removeCallbacks(muteAgain)
            main.postDelayed(muteAgain, MUTE_AGAIN_MS)
        } else {
            mute()
        }
    }

    private fun mute() {
        mutedBy = this
        if (prefs.contains(KEY_VOLUME)) return
        val v = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return
        // Already silent: nothing to undo later.
        if (v == 0) return
        // Saved first (commit, not apply): if the app dies now, the next start puts it back.
        prefs.edit().putInt(KEY_VOLUME, v).commit()
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
            .onSuccess { DiagLog.add("car audio: phone media volume muted while the car plays (was $v)") }
            .onFailure { prefs.edit().remove(KEY_VOLUME).apply(); DiagLog.add("car audio: can't mute the phone: ${it.message}") }
    }

    companion object {
        /** The session that muted the phone last, null once the volume is back (main thread). */
        private var mutedBy: PhoneMute? = null

        /**
         * The volume coming back after a session ([set] with restoreAfterMs, then [rampBack]).
         * Process-wide: the next session's PhoneMute cancels it ([cancelPendingRestore]).
         * [level]: the volume it set last (0 while it waits for the pause's fade-out).
         */
        private class Pending(val am: AudioManager, val prefs: SharedPreferences) {
            var level = 0
            lateinit var tick: Runnable
        }
        private var pending: Pending? = null
        private val restoreHandler = Handler(Looper.getMainLooper())

        /** What a session starting does to a restore under way, from the volume [current] and the one it set last. */
        internal enum class OnCancel {
            /** Still the 0 it was muted at: stays so, the saved level kept. */
            KEEP,
            /** Half way up: back to 0, the saved level kept. */
            MUTE,
            /** The user changed it meanwhile: their level is what this session saves and mutes. */
            FORGET,
        }

        internal fun onCancel(current: Int?, setLast: Int): OnCancel = when {
            current == null -> OnCancel.KEEP
            current != setLast -> OnCancel.FORGET
            setLast == 0 -> OnCancel.KEEP
            else -> OnCancel.MUTE
        }

        private fun cancelPendingRestore() {
            val p = pending ?: return
            pending = null
            restoreHandler.removeCallbacks(p.tick)
            when (onCancel(runCatching { p.am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull(), p.level)) {
                OnCancel.KEEP -> Unit
                OnCancel.MUTE -> runCatching { p.am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
                OnCancel.FORGET -> p.prefs.edit().remove(KEY_VOLUME).apply()
            }
        }

        /**
         * Puts the saved volume back a step at a time over [RAMP_MS], from [delayMs] on. Stops where
         * it is if the volume moves under it (the user's buttons win), like [restore].
         */
        private fun rampBack(am: AudioManager, prefs: SharedPreferences, delayMs: Long) {
            if (!prefs.contains(KEY_VOLUME)) return
            val target = prefs.getInt(KEY_VOLUME, 0)
            val stepMs = (RAMP_MS / target.coerceAtLeast(1)).coerceAtLeast(1)
            val p = Pending(am, prefs)
            p.tick = object : Runnable {
                override fun run() {
                    val now = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
                    val next = nextRampLevel(now, p.level, target)
                    if (next != null) runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0) }
                    if (next == null || next >= target) {
                        if (pending === p) pending = null
                        prefs.edit().remove(KEY_VOLUME).apply()
                        if (next != null) DiagLog.add(RESTORED)
                        return
                    }
                    p.level = next
                    restoreHandler.postDelayed(this, stepMs)
                }
            }
            pending = p
            restoreHandler.postDelayed(p.tick, delayMs)
        }

        /**
         * The ramp's next volume step towards [target], from the [expected] one it set last; null
         * to stop: the volume isn't the one it set (the user changed it, or it can't be read).
         */
        internal fun nextRampLevel(current: Int?, expected: Int, target: Int): Int? =
            if (current != expected) null else minOf(target, expected + 1)

        private const val KEY_VOLUME = "media_volume_before_car"
        private const val RESTORED = "car audio: phone media volume restored"
        private const val MUTE_AGAIN_MS = 1_500L
        /** How long the phone's volume takes to come back up when a session ends. */
        private const val RAMP_MS = 150L

        /** Media the car would get as silence: sound screen capture may take, from an app that refuses it. */
        @RequiresApi(Build.VERSION_CODES.Q)
        internal fun blocksCapture(a: AudioAttributes): Boolean =
            a.usage in CAPTURABLE_USAGES && a.allowedCapturePolicy != AudioAttributes.ALLOW_CAPTURE_BY_ALL

        private val CAPTURABLE_USAGES = setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)

        /** Puts back a media volume left muted by a drive that never ended. Never while a session runs. */
        fun recover(context: Context) {
            if (pending != null) return
            restore(context.getSystemService(AudioManager::class.java), state(context),
                "car audio: phone media volume left muted by an earlier drive, restored")
        }

        private fun state(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences("phone_mute", Context.MODE_PRIVATE)

        /** Puts the saved volume back; true if it did. */
        private fun restore(am: AudioManager, prefs: SharedPreferences, why: String?): Boolean {
            if (!prefs.contains(KEY_VOLUME)) return false
            val v = prefs.getInt(KEY_VOLUME, 0)
            prefs.edit().remove(KEY_VOLUME).apply()
            // Only if it's still the 0 we set: the user turning it up meanwhile wins.
            return runCatching {
                if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != 0) return@runCatching false
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                why?.let(DiagLog::add)
                true
            }.getOrDefault(false)
        }
    }
}
