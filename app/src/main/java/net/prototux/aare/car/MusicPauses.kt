package net.prototux.aare.car

import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.AudioFocusStateTypeOuterClass.AudioFocusStateType
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.cancel
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.audio.MicTakeover
import net.prototux.aare.audio.PhoneAppsMic
import net.prototux.aare.audio.PhoneRecording

/**
 * When a [CarSession] pauses the phone's music and when it plays it again: the car taking the sound and
 * handing it back, a microphone listening (the car's, or a phone app's), a call, and the end of the session.
 */
internal class MusicPauses(shared: SessionShared, private val sound: SessionSound) : SessionPart(shared) {

    private val audioFocus get() = sound.audioFocus
    private val soundOutput get() = sound.soundOutput
    private var hushMedia by sound::hushMedia

    /** Pauses the music if the car plays it; whether it did. */
    fun pauseWhatFeedsTheCar(): Boolean {
        return pauseIfFeedingCar(media, feedingCar = sound.feedsMusic, mayPlayOn = leftToPlayer)
    }

    /** A car app has the car's mic (an assistant listening) and Settings.pauseForCarMic is on, main thread. */
    private var carMicOpen = false
    /** A phone app records speech, as [recordings] last saw it (main thread). */
    private var phoneRecording = false
    /** Whether the last active voice source uses the short [CAR_MIC_HOLD_MS] resume hold (car mic or wake word, vs 5 s for phone recordings). */
    private var lastMicWasCar = false
    /**
     * The phone's assistant is in a conversation ("Hey Google"): Android hides the wake word's own
     * mic session from other apps, but the audio mode is public (Android 12+, no permission). Main thread.
     */
    private var assistantTalking = false
    private var wakeWordModeRegistered = false
    private val wakeWordModeListener by lazy {
        AudioManager.OnModeChangedListener { mode ->
            if (closed) return@OnModeChangedListener
            val talking = isWakeWordMode(mode)
            if (talking == assistantTalking) return@OnModeChangedListener
            assistantTalking = talking
            if (talking) DiagLog.add("car audio: the phone's assistant is listening (wake word)")
            onMicStateChanged()
        }
    }
    private val unhush = Runnable { hushMedia = false }
    /** Music or a video AARE paused because a mic opened: it plays on once the mic stays closed. */
    var pausedForRecording = false
    /** The phone's music was going to its own speaker when [pausedForRecording] paused it (main). */
    private var speakerAtRecordingPause = false
    /** When a mic opens and when it closes, a moment's break (a recording moving to the car's mic) not counted. */
    private val recordingPause = MicTakeover(holdMs = RECORDING_DONE_HOLD_MS)
    private val recordingDone = Runnable {
        if (closed) return@Runnable
        if (recordingPause.onTick(SystemClock.uptimeMillis()) == MicTakeover.Action.CLOSE) {
            runtime.voiceEnded()
            main.post(resumeAfterRecording)
        }
        scheduleRecordingDone()
    }

    /** Plays on what a mic paused, once no call or assistant answer runs on the phone. */
    private val resumeAfterRecording: Runnable = Runnable {
        if (closed || !pausedForRecording) return@Runnable
        // An assistant's spoken answer or a call still going: music now would talk over it. The call
        // state counts on its own too: a call an assistant just placed (or one ringing) can show
        // there before the audio mode leaves normal, and music played then is lost under the call.
        val mode = context.getSystemService(android.media.AudioManager::class.java)?.mode
        val callOn = Calls.state(context) != android.telephony.TelephonyManager.CALL_STATE_IDLE
        if (callOn || (mode != null && mode != android.media.AudioManager.MODE_NORMAL)) {
            // A call (ringing, on the phone or an app's): the full-screen visualizer stays closed after it.
            if (callOn || mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
                mode == android.media.AudioManager.MODE_RINGTONE
            ) runtime.voiceCancelled()
            main.postDelayed(resumeAfterRecording, CALL_CHECK_MS)
            return@Runnable
        }
        // A phone assistant's session: its answer may follow the recording; the session gives the music back at its end.
        if (runtime.phoneAssistantRunning) { main.postDelayed(resumeAfterRecording, CALL_CHECK_MS); return@Runnable }
        pausedForRecording = false
        hushMedia = false
        main.removeCallbacks(unhush)
        // The car's Bluetooth went while the app recorded (walked away, car off): it would play on the phone.
        if (!mayResumeAfterMic(speakerAtRecordingPause, mediaOnPhoneSpeaker(context.getSystemService(android.media.AudioManager::class.java)))) {
            DiagLog.add("car audio: the recording ended, but the phone's sound now goes to its own speaker; not playing again")
            return@Runnable
        }
        // Already playing (the driver pressed play), or the car's focus loss paused it and its focus answer brings it back.
        if (!pausedByCar && media.playback.value?.playWanted != true) media.playPause()
    }

    /**
     * A mic opened or closed: a car app on the car's mic (an assistant, when [Settings.pauseForCarMic]
     * is on), or a phone app recording (when [Settings.pauseWhileRecording] is on). Not every car takes the audio for a voice
     * session, so the music pauses either way. The app's own pause takes a moment to reach the car
     * (its fade, then the capture's buffer), so the car's media sound fades out at once for
     * [HUSH_MS]: long enough for the pause to arrive, short enough not to cut an assistant's
     * answer. Main thread.
     */
    private fun onMicStateChanged() {
        val active = carMicOpen || phoneRecording || assistantTalking
        if (active) lastMicWasCar = (carMicOpen || assistantTalking) && !phoneRecording
        val holdMs = if (lastMicWasCar) CAR_MIC_HOLD_MS else RECORDING_DONE_HOLD_MS
        if (recordingPause.onRecording(active, SystemClock.uptimeMillis(), holdMs) == MicTakeover.Action.OPEN) {
            runtime.voiceStarted()
            media.forgetPress()
            main.removeCallbacks(resumeAfterRecording)
            if (!pausedForRecording && media.playback.value?.playWanted == true) {
                pausedForRecording = true
                speakerAtRecordingPause = mediaOnPhoneSpeaker(context.getSystemService(android.media.AudioManager::class.java))
            }
            if (pausedForRecording) {
                hushMedia = true
                main.removeCallbacks(unhush)
                main.postDelayed(unhush, HUSH_MS)
                val who = when {
                    carMicOpen -> "a car app"
                    assistantTalking -> "the phone's assistant"
                    else -> "the phone"
                }
                DiagLog.add("car audio: $who is listening, pausing the music")
                media.pause()
            }
        }
        scheduleRecordingDone()
    }

    /**
     * A phone app records (a voice message, an assistant listening): what plays would talk over it,
     * so it pauses, and plays on once the app is done (Settings.pauseWhileRecording). Android tells
     * every app about recordings, without their apps' names, so this needs no Shizuku. AARE's own
     * phone microphone (the car app's voice input) counts too: the music pauses for it as well.
     * Android 6 tells nobody, and doesn't know the class: lazy, so it is never made there.
     */
    @Suppress("NewApi") // registered on Android 7+ only
    private val recordings by lazy {
        object : android.media.AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>) {
                if (closed) return
                phoneRecording = PhoneAppsMic.anyTakesOver(
                    configs.map { PhoneRecording(-1, it.clientAudioSource, Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it.isClientSilenced) },
                    emptySet(),
                )
                onMicStateChanged()
            }
        }
    }

    private fun scheduleRecordingDone() {
        main.removeCallbacks(recordingDone)
        val at = recordingPause.nextTick()
        if (at >= 0) main.postAtTime(recordingDone, at)
    }

    /** What the car says about its sound (reader thread). */
    fun onAudioFocus(notification: AudioFocusNotification) {
        // The car takes back a sound it doesn't get: to it, the phone's music over Bluetooth may be another source taking over.
        if (!soundOutput.throughCar) return
        val quirks = vehicleOverride
        audioFocus.onCarFocus(notification, mediaOnGainTransient = quirks?.mediaOnGainTransient == true,
            askAgainWhenRefused = quirks?.askAgainWhenRefused == true)
        val state = notification.focusState
        when {
            // The car keeps only navigation voice for now: pause the phone's music, unless a
            // vehicles.json rule says not to, and play it again on the next gain, like the other
            // pauses the car causes.
            notification.unsolicited && state == AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT_GUIDANCE_ONLY &&
                quirks?.pauseOnGuidanceOnly != false -> main.post {
                media.forgetPress()
                if (media.playback.value?.playWanted == true) {
                    pausedByCar = true
                    pausedForGuidance = true
                    media.pause()
                } else leftToPlayer = true
            }
            // The car took the audio (radio, a call...): pause the phone's media like Android Auto
            // does, and play again when a transient loss ends.
            notification.unsolicited && (state == AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS || state == AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT) -> main.post {
                // The car took the sound itself (its own prompt after the call...): it's left to the car.
                afterCall.cancel()
                media.forgetPress()
                val playing = media.playback.value?.playWanted == true
                val transient = state == AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT
                pausedByCar = waitsForCarAfterLoss(transient, playing, pausedForRecording, alreadyWaiting = pausedByCar)
                if (pausedByCar && pausedForRecording) DiagLog.add("audio focus: the car took the audio while a recording paused the music, waiting for it back")
                // A call on the phone, or an assistant listening over Bluetooth, which the car takes
                // for one: it plays on once that ends (see modeChanged), if chosen.
                pausedForCall = (transient && pausedForCall) ||
                    (settings.resumeAfterCall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && playing && phoneInCall())
                pausedForGuidance = false
                leftToPlayer = !pausesOnCarLoss(transient, playing)
                if (!leftToPlayer) media.pause()
                // Paused by AARE before: the rules above play it again, not the app.
                else if (!pausedByCar && media.playback.value != null) DiagLog.add("audio focus: the music is paused already, left to its app")
            }
            // Only the car handing focus back resumes: a gain answering our own request means
            // something else is playing now, and the old music must stay paused. Unless it answers
            // the request made when the phone's call ended, or came after a pause for navigation
            // voice: the car often hands the sound back by answering the prompt's own requests, and
            // the music would stay paused for the rest of the drive.
            state == AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN || state == AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_MEDIA_ONLY -> main.post {
                // The car handed the sound back: no ask after the call (a later loss is a new pause).
                afterCall.cancel()
                leftToPlayer = false
                if (pausedByCar || pausedForCall) {
                    val resume = pausedForCall || resumesAfterCarPause(notification.unsolicited, pausedForGuidance)
                    pausedByCar = false
                    pausedForCall = false
                    pausedForGuidance = false
                    // Still listening (car app or phone recording): the mic closing plays it instead.
                    if (defersGainToMic(resume, recordingPause.open, pausedForRecording)) {
                        if (!pausedForRecording) {
                            pausedForRecording = true
                            speakerAtRecordingPause = mediaOnPhoneSpeaker(context.getSystemService(android.media.AudioManager::class.java))
                        }
                    } else if (resume && media.playback.value?.playWanted != true) {
                        media.playPause()
                    }
                }
            }
        }
    }

    /**
     * Media paused by the car (an unsolicited transient loss, or the car keeping only navigation
     * voice), to resume on the car's next gain (main thread).
     */
    private var pausedByCar = false
    /** [pausedByCar] by the car keeping only navigation voice (main thread). */
    private var pausedForGuidance = false
    /** Media paused by a focus loss during a call on the phone, to resume once it ends (main thread, Settings.resumeAfterCall). */
    private var pausedForCall = false
    /**
     * The car took the sound while the player was paused already, maybe by Android for a call: not
     * paused again ([pausesOnCarLoss]), so it may play on by itself (main thread).
     */
    private var leftToPlayer = false

    private fun phoneInCall() = context.getSystemService(AudioManager::class.java)?.mode.let { it != null && it != AudioManager.MODE_NORMAL }

    /**
     * The phone's call ended (an assistant listening over Bluetooth counts as one): the car took
     * the media focus for it and doesn't hand it back by itself, so it is asked again. Releasing
     * first makes it switch back from the call, as a retry does. Only with Settings.resumeAfterCall.
     */
    // Lazy: the listener type is Android 12+, and it is only used there.
    private val modeChanged by lazy { AudioManager.OnModeChangedListener { mode ->
        afterCall.cancel()
        // Only what the car's loss paused: music merely playing on may have lost the car to its radio.
        if (closed || mode != AudioManager.MODE_NORMAL || audioFocus.mediaFocus || !(pausedForCall || pausedByCar)) return@OnModeChangedListener
        // The call may have begun just after the car's loss: what it paused plays on with the answer.
        pausedForCall = pausedForCall || pausedByCar
        afterCall.callEnded(vehicleOverride?.askAfterCallDelayMs ?: 0)
    } }

    private val afterCall = AfterCallAsk({ r, ms -> main.postDelayed(r, ms) }, { main.removeCallbacks(it) }) {
        // modeChanged made it pausedForCall: anything else paused the music after the call.
        if (!closed && !audioFocus.mediaFocus && pausedForCall) audioFocus.askAgainAfterCall()
    }

    /** A car app opened or closed the car's mic (main thread). Only with Settings.pauseForCarMic; read each time, so closing always clears it. */
    fun onCarMic(active: Boolean) {
        carMicOpen = active && settings.pauseForCarMic
        onMicStateChanged()
    }

    fun start() {
        if (settings.pauseWhileRecording) {
            val am = context.getSystemService(AudioManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) am?.registerAudioRecordingCallback(recordings, main)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am != null) {
                am.addOnModeChangedListener(context.mainExecutor, wakeWordModeListener)
                wakeWordModeRegistered = true
                // Only changes are reported: connecting mid-question counts too.
                val mode = am.mode
                main.post { wakeWordModeListener.onModeChanged(mode) }
            }
        }
        if (settings.resumeAfterCall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(AudioManager::class.java)?.addOnModeChangedListener(context.mainExecutor, modeChanged)
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.getSystemService(android.media.AudioManager::class.java)?.unregisterAudioRecordingCallback(recordings)
        }
        main.removeCallbacks(recordingDone)
        main.removeCallbacks(resumeAfterRecording)
        hushMedia = false
        main.removeCallbacks(unhush)
        // Throws when never added: a session that closed before it got that far, or with the setting off.
        afterCall.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { context.getSystemService(AudioManager::class.java)?.removeOnModeChangedListener(modeChanged) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wakeWordModeRegistered) {
            wakeWordModeRegistered = false
            runCatching { context.getSystemService(AudioManager::class.java)?.removeOnModeChangedListener(wakeWordModeListener) }
        }
    }

    companion object {
        /** How often a paused resume looks again whether the phone's call or assistant answer ended. */
        private const val CALL_CHECK_MS = 1_000L
        /** How long the phone's apps must stop recording before the music plays again: Claude's voice input reopens the mic within ~4 s. */
        private const val RECORDING_DONE_HOLD_MS = 5_000L
        /**
         * Wait after a car app closes the car's mic before playing again: long enough to skip a quick
         * reopen and for the assistant's spoken answer to start (one came ~1.5 s after its mic closed,
         * and 1.25 s let the music through for a moment), short enough not to drag when none comes.
         */
        private const val CAR_MIC_HOLD_MS = 3_000L
        /** How long the car's media sound stays faded out after a mic opens (see [onMicStateChanged]). */
        private const val HUSH_MS = 1_500L

        /**
         * Whether a gain plays the music the car paused again: the car handing the sound back on
         * its own does; a gain answering a request only after a pause for navigation voice.
         */
        fun resumesAfterCarPause(unsolicited: Boolean, pausedForGuidance: Boolean): Boolean = unsolicited || pausedForGuidance

        /**
         * Whether the car's loss leaves the music waiting for the car's gain. Voice typing over
         * Bluetooth pauses the music a moment before the car takes the audio for the phone's mic:
         * it was playing all the same, and without the wait the car never hands the audio back.
         * [alreadyWaiting]: the car had paused it before (a call during the car's own prompt) and
         * hasn't handed the audio back since.
         */
        fun waitsForCarAfterLoss(transient: Boolean, playing: Boolean, pausedForRecording: Boolean, alreadyWaiting: Boolean): Boolean =
            transient && (playing || pausedForRecording || alreadyWaiting)

        /**
         * Whether a car focus gain should defer resuming music to the mic-close path instead of
         * playing right away: true while a mic is still open or a mic-paused resume is pending.
         */
        fun defersGainToMic(resume: Boolean, micOpen: Boolean, pausedForRecording: Boolean): Boolean =
            resume && (micOpen || pausedForRecording)

        /**
         * Whether the car's loss pauses the player. On a call Android takes the sound from it first,
         * so it is paused when the car says so, and plays on by itself after the call. A pause sent
         * then counts as the user's: it stays silent after the call. A loss for good (the driver
         * chose the radio) still pauses it, or it would come back over the radio after a call.
         */
        fun pausesOnCarLoss(transient: Boolean, playing: Boolean): Boolean = playing || !transient
    }
}

/** Whether [mode] is the phone's assistant conversation mode ("Hey Google" wake word, Android 13+; older phones never report it). */
@Suppress("InlinedApi")
internal fun isWakeWordMode(mode: Int): Boolean = mode == AudioManager.MODE_ASSISTANT_CONVERSATION
