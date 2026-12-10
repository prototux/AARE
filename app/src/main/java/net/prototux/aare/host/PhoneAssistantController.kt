package net.prototux.aare.host

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.audio.PhoneAppsMic
import net.prototux.aare.audio.PhoneRecording
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.privileged.Privileged

/** The phone assistant's session as the car screen shows it ([PhoneAssistantBar]). */
data class PhoneAssistantShown(val packageName: String, val label: String, val state: PhoneAssistantSession.State)

/**
 * A phone assistant (one without a car app) opened on the phone by the voice button, run as a
 * session like a car app's, for that session only and whatever the opt-in settings say:
 * - the music pauses: AARE holds transient exclusive audio focus with the assistant usage, as a
 *   voice reply does, so media apps pause, and gives it back at the end, so they play on. The
 *   assistant's own focus requests (to speak) go over it and come back to it;
 * - the assistant hears the car's microphone ([carMic], the car session's hook into
 *   CarMicForApps), when Shizuku or root allows it;
 * - the car screen shows a bar with its state and a stop ([PhoneAssistantShown], through [onShown]).
 * [PhoneAssistantSession] says when it is over, from the phone's recordings (Android 7+) and the
 * assistant's voice (Android 8+); with neither (Android 6) only its time limits and Stop end it.
 *
 * Main thread only.
 */
class PhoneAssistantController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onShown: (PhoneAssistantShown?) -> Unit,
) {
    /**
     * The car session's hook: the car's microphone for the phone's apps for this session (true), or
     * back to what the setting says (false). Null without a car (the preview).
     */
    var carMic: ((Boolean) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val machine = PhoneAssistantSession()
    private var packageName: String? = null
    private var label = ""
    /** The focus held: an AudioFocusRequest (Android 8+) or [focusListener] (before), or null. */
    private var focus: Any? = null
    private var watching = false
    private var lastState: PhoneAssistantSession.State? = null

    val running: Boolean get() = machine.running

    private val tick = Runnable { advance(machine.onTick(now())) }

    // Before Android 8 the focus request takes a listener; losing focus to the assistant is expected.
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }

    @Suppress("NewApi") // registered on Android 7+ only (watch)
    private val recordings by lazy {
        object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                if (machine.running) advance(machine.onRecording(recording(configs), now()))
            }
        }
    }

    @Suppress("NewApi") // registered on Android 8+ only (watch)
    private val playback by lazy {
        object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                if (machine.running) advance(machine.onSpeaking(speaking(configs), now()))
            }
        }
    }

    /**
     * The voice button opened [pkg] on the phone, or is about to: the session starts, or starts
     * again when one runs (the voice button asked again), keeping the focus and mic it holds.
     */
    fun start(pkg: String, label: String) {
        val again = machine.running
        packageName = pkg
        this.label = label
        machine.start(now())
        if (!again) {
            requestFocus()
            carMic?.invoke(true)
            watch()
            DiagLog.add("phone assistant: session of $pkg started (music paused: ${focus != null})")
        }
        lastState = null
        seed()
    }

    /** The driver stopped it (the bar's stop, Back, the voice button): the assistant is asked to close too. */
    fun stop() {
        if (!machine.running) return
        machine.stop()
        val pkg = packageName
        // The music waits for the assistant to close, so it doesn't play over its last words; the
        // helper may take a while, so not longer than HIDE_WAIT_MS.
        finish(keepFocus = pkg != null && Privileged.now(context).voiceSession)
        if (pkg == null || focus == null) return
        main.postDelayed({ releaseIfEnded() }, HIDE_WAIT_MS)
        scope.launch {
            val hidden = withContext(Dispatchers.IO) { AppLauncher.hideVoiceSession(context, pkg) }
            if (!hidden) DiagLog.add("phone assistant: $pkg couldn't be asked to close, only AARE's side ended")
            releaseIfEnded()
        }
    }

    /** It couldn't be opened after all: ends without asking it to close. */
    fun notOpened() {
        if (!machine.running) return
        machine.stop()
        DiagLog.add("phone assistant: not opened")
        finish(keepFocus = false)
    }

    /** The car or the car screen went: everything is let go. */
    fun disconnect() {
        if (!machine.running) { abandonFocus(); return }
        machine.disconnect()
        finish(keepFocus = false)
    }

    private fun advance(state: PhoneAssistantSession.State) {
        if (state == PhoneAssistantSession.State.ENDED) { finish(keepFocus = false); return }
        if (state != lastState) {
            lastState = state
            onShown(PhoneAssistantShown(packageName.orEmpty(), label, state))
        }
        main.removeCallbacks(tick)
        val at = machine.nextTick()
        if (at >= 0) main.postAtTime(tick, at)
    }

    /** What already records or plays when it starts (the assistant may have been quicker than the callbacks). */
    private fun seed() {
        val am = audio
        if (am != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { machine.onRecording(recording(am.activeRecordingConfigurations), now()) }
        }
        if (am != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { machine.onSpeaking(speaking(am.activePlaybackConfigurations), now()) }
        }
        advance(machine.onTick(now()))
    }

    private fun finish(keepFocus: Boolean) {
        main.removeCallbacks(tick)
        unwatch()
        if (!keepFocus) abandonFocus()
        carMic?.invoke(false)
        lastState = null
        onShown(null)
        DiagLog.add("phone assistant: session ended (${machine.end?.name?.lowercase() ?: "?"})")
    }

    /** After a stop's close request: the music plays on, unless a new session started meanwhile. */
    private fun releaseIfEnded() {
        if (!machine.running) abandonFocus()
    }

    private fun watch() {
        val am = audio ?: return
        if (watching) return
        watching = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { am.registerAudioRecordingCallback(recordings, main) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching { am.registerAudioPlaybackCallback(playback, main) }
    }

    private fun unwatch() {
        val am = audio ?: return
        if (!watching) return
        watching = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { am.unregisterAudioRecordingCallback(recordings) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching { am.unregisterAudioPlaybackCallback(playback) }
    }

    private fun requestFocus() {
        if (focus != null) return
        val am = audio ?: return
        val granted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .build()
                request.takeIf { am.requestAudioFocus(it) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }
            } else {
                @Suppress("DEPRECATION")
                focusListener.takeIf {
                    am.requestAudioFocus(it, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE) ==
                        AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }
            }
        }.getOrNull()
        // Refused (a call): the assistant runs anyway, the music is just not paused by AARE.
        focus = granted
    }

    private fun abandonFocus() {
        val held = focus ?: return
        focus = null
        val am = audio ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && held is AudioFocusRequest) am.abandonAudioFocusRequest(held)
            else @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener)
        }
    }

    private fun now() = SystemClock.uptimeMillis()

    companion object {
        /** Longest the music waits, after a stop, for the assistant to be closed. */
        private const val HIDE_WAIT_MS = 3_000L

        /** A voice recording of another app goes on (an assistant listening; AARE can't tell whose). */
        @Suppress("NewApi") // called with configurations from Android 7+ only
        private fun recording(configs: List<AudioRecordingConfiguration>): Boolean = PhoneAppsMic.anyTakesOver(
            configs.map { PhoneRecording(-1, it.clientAudioSource, Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it.isClientSilenced) },
            emptySet(),
        )

        /** The assistant's voice plays: Android lists only the streams that play to an app like AARE. */
        @Suppress("NewApi") // called with configurations from Android 8+ only
        private fun speaking(configs: List<AudioPlaybackConfiguration>): Boolean = configs.any {
            val a = it.audioAttributes
            PhoneAssistantSession.isAssistantSpeech(a.usage, a.contentType)
        }
    }
}
