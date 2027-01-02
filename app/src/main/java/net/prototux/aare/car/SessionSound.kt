package net.prototux.aare.car

import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.AudioPolicySource
import net.prototux.aare.audio.CaptureMethod
import net.prototux.aare.audio.CaptureMethods
import net.prototux.aare.audio.CaptureOrder
import net.prototux.aare.audio.CaptureRecovery
import net.prototux.aare.audio.CaptureReplan
import net.prototux.aare.audio.CaptureRestartLimiter
import net.prototux.aare.audio.CaptureStatus
import net.prototux.aare.audio.CarAudioOut
import net.prototux.aare.audio.ForcedOutput
import net.prototux.aare.audio.OutputSource
import net.prototux.aare.audio.PcmSource
import net.prototux.aare.audio.PhoneMute
import net.prototux.aare.audio.PlaybackCaptureSource
import net.prototux.aare.audio.PolicySource
import net.prototux.aare.audio.RootAudio
import net.prototux.aare.audio.ShellAudio
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.audio.StartSilence
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.CarSpeakerListener
import net.prototux.aare.link.SoundStream
import net.prototux.aare.link.pcm.PcmFormat
import net.prototux.aare.media.PlaybackInfo
import net.prototux.aare.player.CarPlayerAudio
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.settings.SoundPrefs
import net.prototux.aare.tts.CarVoice

/**
 * The phone's sound to the car in a [CarSession]: which capture feeds which of the car's channels, what
 * happens when one stops, AARE's own video player on the music channel, and the car's audio focus.
 * Where the sound plays instead is [soundOutput]. What pauses the music is in [MusicPauses].
 */
internal class SessionSound(shared: SessionShared, focus: CarSoundFocus) : SessionPart(shared) {

    val audio = ArrayList<CarSpeaker>()

    /**
     * The car channel a kind of audio goes to: the first one the car lists. Some cars offer two of
     * a kind (the Ford Mustang Mach-E has two media and two guidance channels, #74). Feeding both
     * made their captures stop each other (Shizuku records once for the whole phone, and an output
     * replaced by the second channel releases that recording), so the car only got silence.
     */
    fun isPrimary(channel: CarSpeaker) = audio.firstOrNull { it.stream == channel.stream } === channel

    private val audioOuts = java.util.concurrent.ConcurrentHashMap<SoundStream, CarAudioOut>()
    /** The car's audio focus for the music and navigation voice streams. */
    val audioFocus = CarAudioFocus(focus, object : CarAudioFocus.Scheduler {
            override fun at(timeMs: Long, task: Runnable) { main.postAtTime(task, timeMs) }
            override fun cancel(task: Runnable) = main.removeCallbacks(task)
        }, keepMusicMs = { CarAudioFocus.keepMs(vehicleOverride?.keepMusicFocusSeconds, silenceMs(guidance = false)) },
        alwaysAskForPrompts = { vehicleOverride?.askFocusForPrompts == true }, clock = SystemClock::uptimeMillis)
    /** The car's media sound is faded out ([CarAudioOut]'s hush) while a mic opens; read on the audio thread. */
    @Volatile var hushMedia = false

    /** Where this session's sound plays, set before the car's channels open: a change counts from the next connection. */
    @Volatile var soundOutput = SoundOutput.CAR
    private var forcedOutput: ForcedOutput? = null

    fun chooseSoundOutput(car: String) {
        val own = runCatching { KnownHeadUnits(context).soundOutput(car) }.getOrNull()
        soundOutput = own ?: settings.sound.soundOutput
        if (soundOutput.throughCar) return
        DiagLog.add("sound output: ${soundOutput.id}${if (own != null) " (this car's choice)" else ""}")
        main.post { if (!closed && forcedOutput == null) forcedOutput = ForcedOutput(context, soundOutput).also { it.start() } }
    }

    val audioListener = object : CarSpeakerListener {
        override fun onReady(speaker: CarSpeaker) {
            val format = speaker.format ?: return
            val type = speaker.stream
            if (type != SoundStream.MEDIA && type != SoundStream.GUIDANCE) return
            if (!isPrimary(speaker)) return
            // Navigation voice through AARE's voice engine doesn't depend on capturing the phone's sound.
            val wanted = settings.sound.carAudio || (type == SoundStream.GUIDANCE && settings.sound.carVoice)
            DiagLog.add("car audio: car offers ${type.name.lowercase()} at ${format.sampleRate} Hz x ${format.channels}${if (wanted) "" else " (not used: car audio is off)"}")
            main.post {
                if (closed) return@post
                readyAudio += speaker
                // AARE's own video player needs no capture: its sound takes the media channel while it's playing.
                if (type == SoundStream.MEDIA) {
                    mediaChannel = speaker
                    CarPlayerAudio.mediaFormat = PcmFormat(format.sampleRate, format.channels)
                    CarPlayerAudio.listener = playerAudioListener
                    if (CarPlayerAudio.wantsChannel) { startPlayerAudio(speaker); return@post }
                }
                if (!wanted) return@post
                startAudio(speaker)
            }
        }
        override fun onUnderflow(speaker: CarSpeaker) { if (isPrimary(speaker)) audioOuts[speaker.stream]?.onUnderflow() }
    }

    /** Capture methods that failed in this session: the next best one is used instead. */
    private val failedCapture = HashSet<CaptureMethod>()
    /**
     * Capture methods whose source has started in this session (main thread). Per method, not per
     * channel, and kept when the capture consent is taken back.
     */
    private val workedCapture = HashSet<CaptureMethod>()
    /** Audio channels the car has set up (main thread): restarted when the capture consent changes. */
    private val readyAudio = HashSet<CarSpeaker>()
    /** The method each running [CarAudioOut] uses (main thread). */
    private val audioMethods = HashMap<SoundStream, CaptureMethod>()

    /**
     * The screen-capture consent was given or taken back (from [ProjectionService]). The car may
     * have set up its audio channels before the user gave it: start, or restart, the media stream
     * with what's best now, instead of staying silent until the next connection.
     */
    fun onCaptureConsentChanged() = main.post {
        consentSeen()
        if (closed || !settings.sound.carAudio) return@post
        failedCapture -= CaptureMethod.PLAYBACK_CAPTURE
        // A screen capture that ended with its consent starts here, not a second time after its delay
        // (its limiter keeps the restart counted). Media only, as the loop: screen capture feeds no other channel.
        cancelRestart(CaptureMethod.PLAYBACK_CAPTURE)
        for (ch in readyAudio) {
            if (ch.stream != SoundStream.MEDIA) continue
            // Another method's restart is about to start this channel, with what's best then.
            if (pendingRestarts.values.any { ch in it.channels }) continue
            val method = audioMethods[ch.stream]
            // Better methods (root, Shizuku) don't need the consent: leave them running.
            if (audioOuts[ch.stream] != null && method != CaptureMethod.PLAYBACK_CAPTURE) continue
            DiagLog.add("car audio: screen-capture consent ${if (projection() != null) "given" else "gone"}, restarting media")
            // Stop the old stream first: with no method left, startAudio returns without replacing it.
            audioOuts.remove(ch.stream)?.stop()
            audioMethods.remove(ch.stream)
            if (projection() == null) publishCapture(active = null)
            startAudio(ch)
        }
        updatePhoneMute()
        giveBackUnused()
    }

    /** What the phone offered, and the forced method, when [replanAudio] last looked (main thread). */
    private var replanSeen: Pair<CaptureOrder.Env, CaptureMethod?>? = null
    private var privilegedWatch: AutoCloseable? = null
    private val captureSettings = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == SoundPrefs.CAR_AUDIO_KEY || key == SoundPrefs.CAPTURE_METHOD_KEY) main.post { replanAudio() }
    }

    /** [onCaptureConsentChanged] plans with the consent itself: [replanAudio] mustn't take it for news later, and try a failed screen capture again. */
    private fun consentSeen() {
        if (closed) return
        replanSeen = replanSeen?.let { (env, forced) -> env.copy(playbackCapture = CaptureMethods.env(context, projection() != null).playbackCapture) to forced }
    }

    /**
     * What can start a silent car's capture during the drive, besides [onCaptureConsentChanged]:
     * Shizuku starting or allowing AARE, root granted, and the car audio settings. Events only, no timer.
     */
    fun watchCaptureMeans() {
        settings.registerListener(captureSettings)
        privilegedWatch = Privileged.watch(context)
        // Posted, never inline: startAudio reads the state itself, and a change it finds must not start a second capture inside it.
        scope.launch { Privileged.state.collect { main.post { replanAudio() } } }
    }

    /** Starts the capture on a silent media channel when [CaptureReplan] says what changed allows it (main thread). */
    private fun replanAudio() {
        if (closed) return
        val media = mediaChannel
        val now = CaptureMethods.env(context, projection() != null) to settings.sound.forcedCaptureMethod
        val before = replanSeen ?: now
        replanSeen = now
        // A stream of the video player that failed is left silent, and a split method's restart starts the other channel again.
        val nothingPlaying = media?.format != null && awaitsStart(media) && !CarPlayerAudio.wantsChannel &&
            pendingRestarts.values.none { it.both || media in it.channels }
        val replan = CaptureReplan.decide(closed, nothingPlaying, before.first, now.first, settings.sound.carAudio, before.second, now.second, failedCapture)
        failedCapture -= replan.clear
        if (!replan.plan || media == null) return
        DiagLog.add("car audio: ${replan.what}, starting the capture")
        startAudio(media)
        // A split method took the music: navigation voice goes to its own channel, as at connection.
        if (audioMethods[media.stream] !in CaptureOrder.POLICY) return
        readyAudio.firstOrNull { g -> g.stream == SoundStream.GUIDANCE && mayCapture(g) && audioMethods[g.stream] == null &&
            pendingRestarts.values.none { g in it.channels } }?.let(::startAudio)
    }

    /**
     * Phone audio to one car channel, with the best capture method available. Android Auto's own
     * method (audio policy) feeds music and navigation voice to their own channels; the others
     * only have one mixed stream, which goes to the media channel. When no audio-policy method
     * covers navigation guidance (and the car has its own guidance channel), AARE's voice engine
     * takes it instead.
     */
    private fun startAudio(channel: CarSpeaker) {
        if (closed) return
        val format = channel.format ?: return
        val guidance = channel.stream == SoundStream.GUIDANCE
        val singleChannel = vehicleOverride?.singleChannelCapture == true
        val p = projection()
        val best = if (settings.sound.carAudio) CaptureMethods.best(context, p, failedCapture) else null
        val method = when (val plan = CaptureOrder.plan(best, guidance, singleChannel)) {
            CaptureOrder.Plan.Skip -> {
                if (guidance && settings.sound.carVoice && !singleChannel) {
                    startOut(channel, CarVoice.Source(PcmFormat(format.sampleRate, format.channels)), null)
                }
                return
            }
            CaptureOrder.Plan.NoMethod -> {
                publishCapture(active = null)
                // Screen capture is all that's left, and Android only asks for it on the phone.
                val onlyCapture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && p == null && !CaptureMethods.env(context, false).let { it.root || it.shizuku || it.privileged }
                runtime.notice(context.getString(R.string.audio_settings_title),
                    context.getString(if (onlyCapture) R.string.audio_notice_allow_capture else R.string.audio_notice_setup_hint))
                return
            }
            is CaptureOrder.Plan.Capture -> plan.method
        }
        // The music channel's method is the one the car audio screen shows.
        if (!guidance) publishCapture(active = method)
        val rate = format.sampleRate
        val ch = format.channels
        val source: PcmSource = when (method) {
            CaptureMethod.AUDIO_POLICY, CaptureMethod.SHIZUKU_POLICY, CaptureMethod.ROOT_POLICY -> {
                val usages = CaptureOrder.policyUsages(guidance, singleChannel,
                    carHasGuidance = audio.any { it.stream == SoundStream.GUIDANCE })
                when (method) {
                    CaptureMethod.AUDIO_POLICY -> AudioPolicySource(context, usages, rate, ch, captureVolume())
                    CaptureMethod.SHIZUKU_POLICY -> PolicySource(context, ShellAudio, usages, rate, ch, captureVolume())
                    else -> PolicySource(context, RootAudio, usages, rate, ch, captureVolume())
                }
            }
            CaptureMethod.SHIZUKU -> {
                // Shizuku when root is refused, or root's own method already failed here.
                val helper = when (CaptureOrder.mixedHelper(CaptureMethods.env(context, p != null), failedCapture)) {
                    CaptureOrder.MixedHelper.ROOT -> RootAudio
                    else -> ShellAudio
                }
                OutputSource(context, helper, rate, ch)
            }
            CaptureMethod.PLAYBACK_CAPTURE -> PlaybackCaptureSource(p ?: return, rate, ch)
        }
        DiagLog.add(if (guidance) "car audio, navigation channel (${rate} Hz, $ch ch): ${method.label}" else "car audio: ${method.label}")
        startOut(channel, source, method)
    }

    /** The rest this car needs between two music streams (vehicles.json `musicRestSeconds`). */
    private val musicRestMs get() = (vehicleOverride?.musicRestSeconds ?: 0).coerceIn(0, 30) * 1_000L

    /** The silence that closes a stream: longer for the music of a car that needs a rest after one, so most pauses need no new stream. */
    private fun silenceMs(guidance: Boolean) =
        if (!guidance && musicRestMs > 0) CarAudioOut.RESTING_CAR_SILENCE_MS else CarAudioOut.SILENCE_MS

    /** Runs [source] to [channel], replacing what ran there. [method] is null for AARE's voice engine. */
    private fun startOut(channel: CarSpeaker, source: PcmSource, method: CaptureMethod?) {
        val guidance = channel.stream == SoundStream.GUIDANCE
        audioOuts.remove(channel.stream)?.stop()
        // The phone-mute bookkeeping counts capture methods only: AARE's voice engine isn't one.
        if (method != null) audioMethods[channel.stream] = method else audioMethods.remove(channel.stream)
        if (method == null) {
            // Whether AARE is the phone's voice engine: otherwise this stream stays silent unless an
            // app picks AARE's engine itself, and the log shouldn't suggest prompts go through it.
            val engine = runCatching { android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.TTS_DEFAULT_SYNTH) }.getOrNull()
            DiagLog.add(if (engine == context.packageName) "car voice: navigation prompts from AARE's voice engine go to the car's guidance channel"
                else "car voice: ready on the car's guidance channel, but the phone's voice engine is ${engine ?: "unknown"}: only apps that pick AARE's engine themselves use it")
        }
        lateinit var out: CarAudioOut
        val silence = StartSilence.configured(wireless, guidance, headUnit?.protocol?.first,
            vehicleOverride?.wifiMediaStartSilence, vehicleOverride?.wifiGuidanceStartSilence)
        // A car that acks late delays the music instead of cutting it (holdThroughStalls):
        // capture streams only, as before AARE's voice engine had a stream of its own.
        out = CarAudioOut(source, channel, if (guidance) audioFocus.guidance else audioFocus.media, silence,
            silenceMs = if (method == null) CarAudioOut.VOICE_ENGINE_SILENCE_MS else silenceMs(guidance),
            holdThroughStalls = method != null, holdBeforeFirstAck = wireless, restMs = musicRestMs, onPlayingChanged = carSoundChanged, hushed = { hushMedia },
            // Android lowers the music for a prompt as it plays it. Screen capture copies it before that.
            lowered = { method == CaptureMethod.PLAYBACK_CAPTURE && audioFocus.promptOverMusic },
            playerState = { describePlayer(media.playback.value) }, onFailed = { ended ->
            main.post {
                // Only if it's still this stream's output: a late failure (a slow Shizuku bind
                // giving up after teardown, or after a replacement) must not start a capture
                // nothing would ever stop.
                if (closed || !audioOuts.remove(channel.stream, out)) return@post
                audioMethods.remove(channel.stream)
                updatePhoneMute()
                if (method == null) { DiagLog.add("car voice: the guidance stream stopped"); return@post }
                captureEnded(channel, method, ended, source.failure)
                giveBackUnused()
            }
        }, onStarted = { if (method != null) main.post { workedCapture += method; captureWorks(method) } })
        audioOuts[channel.stream] = out.also { it.start() }
        if (channel.stream == SoundStream.MEDIA) playerHasMedia = false
        updatePhoneMute()
    }

    /** [method]'s capture to [channel] ended by itself, for [why]: what [CaptureRecovery] says follows (main thread). */
    private fun captureEnded(channel: CarSpeaker, method: CaptureMethod, ended: CarAudioOut.Ended, why: String?) {
        val limiter = restartLimits.getOrPut(method) { CaptureRestartLimiter(SystemClock::elapsedRealtime) }
        val next = CaptureRecovery.decide(method, ended, hadWorked = method in workedCapture,
            forced = settings.sound.forcedCaptureMethod != null, restart = limiter.next(), restartPending = method in pendingRestarts)
        when (val action = next.action) {
            is CaptureRecovery.Action.Restart -> {
                limiter.record()
                DiagLog.add("car audio: ${method.label} stopped, starting it again (${action.attempt.number}/${CaptureRestartLimiter.MAX})")
                restartLater(channel, method, action)
            }
            // The waiting restart starts this channel too.
            CaptureRecovery.Action.Wait -> pendingRestarts[method]?.channels?.add(channel)
            is CaptureRecovery.Action.NextMethod -> {
                DiagLog.add("car audio: ${method.label} failed, trying the next method")
                leaveMethod(channel, method, action.moveOther, next.rememberRefusal, why)
            }
            // startAudio finds no method but the forced one, and tells the driver.
            is CaptureRecovery.Action.GiveUp -> {
                DiagLog.add("car audio: ${method.label} keeps stopping, and no other method is tried: it is the forced one")
                leaveMethod(channel, method, action.moveOther, next.rememberRefusal, why)
            }
        }
    }

    /** [method] is out for the rest of the session: [channel] starts with the next best one, if any. */
    private fun leaveMethod(channel: CarSpeaker, method: CaptureMethod, moveOther: Boolean, remember: Boolean, why: String?) {
        failedCapture += method
        if (remember) captureFailed(method, why)
        // A restart of the method still waiting (this channel was started and refused meanwhile)
        // has nothing to start again: its channels move now, not a second time after its delay.
        val waiting = cancelRestart(method)?.channels.orEmpty()
        startAudio(channel)
        waiting.filter { it.stream != channel.stream && awaitsStart(it) }.forEach(::startAudio)
        // Split capture gone: the other channel goes to the next method too (the mixed
        // stream needs the media channel alone, or nav voice would play twice).
        if (moveOther) restartOthers(waiting + channel)
    }

    /** Starts the running channels not in [done] again with what's best now, the video player's excepted. */
    private fun restartOthers(done: Set<CarSpeaker>) {
        audio.filter { other -> done.none { it.stream == other.stream } && mayCapture(other) && audioOuts.containsKey(other.stream) }.forEach { other ->
            audioOuts.remove(other.stream)?.stop()
            audioMethods.remove(other.stream)
            startAudio(other)
        }
    }

    /** Whether a capture may take [channel]: the car's first of its type, and not the video player's right now. */
    private fun mayCapture(channel: CarSpeaker) =
        isPrimary(channel) && !(channel.stream == SoundStream.MEDIA && playerHasMedia)

    /** Whether a waiting restart still has [channel] to start: nothing (a new offer from the car, the video player) took it meanwhile. */
    private fun awaitsStart(channel: CarSpeaker) = mayCapture(channel) && !audioOuts.containsKey(channel.stream)

    /** A restart of a method that died, waiting for its delay, with the channels that ended meanwhile. */
    private class PendingRestart(val task: Runnable, val both: Boolean) {
        val channels = LinkedHashSet<CarSpeaker>()
    }
    /** At most one waiting restart per method (main thread): a split method's two channels share it. */
    private val pendingRestarts = HashMap<CaptureMethod, PendingRestart>()
    private val restartLimits = HashMap<CaptureMethod, CaptureRestartLimiter>()

    private fun restartLater(channel: CarSpeaker, method: CaptureMethod, restart: CaptureRecovery.Action.Restart) {
        val pending = PendingRestart({ restartCapture(method) }, restart.both)
        pending.channels += channel
        pendingRestarts[method] = pending
        main.postDelayed(pending.task, restart.attempt.delayMs)
    }

    /**
     * The delay of [method]'s restart is over: the channels that ended start again, and for a
     * split method the other one too, as when it is left. startAudio takes what's best now: the
     * same method, unless it was refused or lost what it needs meanwhile.
     */
    private fun restartCapture(method: CaptureMethod) {
        val pending = pendingRestarts.remove(method) ?: return
        if (closed) return
        pending.channels.filter(::awaitsStart).forEach(::startAudio)
        if (pending.both) restartOthers(pending.channels)
        giveBackUnused()
    }

    /** Drops and returns [method]'s waiting restart, if any (main thread). */
    private fun cancelRestart(method: CaptureMethod): PendingRestart? =
        pendingRestarts.remove(method)?.also { main.removeCallbacks(it.task) }

    private val phoneMute = PhoneMute(context)

    /** Keeps the phone from pausing AARE while the car gets sound (vehicles.json keepAwakeSound; main thread). */
    val unlockFreezeGuard = net.prototux.aare.audio.UnlockFreezeGuard(main) { audioOuts.values.any { it.isPlaying } }
    /** Logs the pauses that happen anyway, on any phone. */
    val pauseWatch = PauseWatch { audioOuts.values.any { it.isPlaying } }
    /** A stream to the car opened or closed: from its own thread. */
    private val carSoundChanged: () -> Unit = { main.post { unlockFreezeGuard.soundChanged() } }

    /**
     * Screen-capture audio leaves the phone playing too: keep its media volume at 0 while the car
     * gets the copy (the copy is taken before the volume). Main thread.
     */
    fun updatePhoneMute() {
        val media = audioOuts[SoundStream.MEDIA] != null
        val copying = !closed && media && audioMethods[SoundStream.MEDIA] == CaptureMethod.PLAYBACK_CAPTURE
        // A video's sound taking the channel over from the capture: the phone stays muted. The music
        // the video pauses fades out meanwhile, and would be heard from the phone for a moment.
        val videoAfterCopy = !closed && media && playerHasMedia && phoneMute.on
        phoneMute.set((copying || videoAfterCopy) && settings.sound.mutePhoneWhileCapturing)
    }

    /** The car's media channel, once set up (main thread). */
    private var mediaChannel: CarSpeaker? = null
    /** True while [audioOuts] holds the video player's own stream on the media channel (main thread). */
    private var playerHasMedia = false

    /** AARE's video player started or stopped playing: its sound takes the media channel, or the capture comes back. */
    private val playerAudioListener: () -> Unit = {
        main.post {
            val ch = mediaChannel
            if (!closed && ch != null) {
                // Only switch when the owner changes: a repeat call mustn't restart the stream.
                if (CarPlayerAudio.wantsChannel) {
                    if (!playerHasMedia) startPlayerAudio(ch)
                } else if (playerHasMedia) {
                    audioOuts.remove(SoundStream.MEDIA)?.stop()
                    playerHasMedia = false
                    if (settings.sound.carAudio) {
                        DiagLog.add("car video: ${if (CarPlayerAudio.active) "not playing" else "closed"}, the capture has the media channel")
                        startAudio(ch)
                    }
                    // Unmuted unless the capture came back: it may not (car audio off, no consent),
                    // and the phone would stay muted with nothing in the car. After startAudio, so a
                    // capture back at once keeps the phone muted without a moment's unmute.
                    updatePhoneMute()
                    giveBackUnused()
                }
            }
        }
    }

    private fun startPlayerAudio(channel: CarSpeaker) {
        val format = channel.format ?: return
        audioOuts.remove(channel.stream)?.stop()
        // The capture's stream is gone; the phone stays muted if it was (updatePhoneMute).
        audioMethods.remove(channel.stream)
        playerHasMedia = true
        DiagLog.add("car video: the player's sound goes to the car's media channel (${format.sampleRate} Hz x ${format.channels})")
        val silence = StartSilence.configured(wireless, guidance = false, headUnit?.protocol?.first,
            vehicleOverride?.wifiMediaStartSilence, vehicleOverride?.wifiGuidanceStartSilence)
        lateinit var out: CarAudioOut
        out = CarAudioOut(CarPlayerAudio.Source(PcmFormat(format.sampleRate, format.channels)), channel, audioFocus.media, silence,
            silenceMs = silenceMs(guidance = false), restMs = musicRestMs, hushed = { hushMedia },
            // The player lowers itself for a prompt after this copy was taken.
            lowered = { audioFocus.promptOverMusic }, playerState = { describePlayer(media.playback.value) }, onFailed = { _ ->
            main.post {
                if (audioOuts.remove(channel.stream, out)) {
                    playerHasMedia = false
                    updatePhoneMute()
                    giveBackUnused()
                    DiagLog.add("car video: the player's sound stream stopped")
                }
            }
        }, onPlayingChanged = carSoundChanged)
        audioOuts[channel.stream] = out.also { it.start() }
        updatePhoneMute()
    }

    /** The car audio screen's view of this session (CaptureStatus.live), main thread. */
    private fun publishCapture(active: CaptureMethod?) {
        if (closed) return
        CaptureStatus.publish(owner = this) { it.copy(active = active) }
    }

    /** [method] failed for [why]: shown now, and remembered for this phone (main thread). */
    private fun captureFailed(method: CaptureMethod, why: String?) {
        CaptureStatus.publish(owner = this) { it.copy(failed = it.failed + (method to why)) }
        settings.sound.captureRefusals = settings.sound.captureRefusals + (method to CaptureStatus.Refusal(why, System.currentTimeMillis()))
    }

    /** [method] started: whatever this phone refused before, it works now (main thread). */
    private fun captureWorks(method: CaptureMethod) {
        val refused = settings.sound.captureRefusals
        if (method in refused) settings.sound.captureRefusals = refused - method
    }

    /**
     * The loop back's volume for a capture (Settings.sound.carAudioFullVolume). Full volume a killed
     * session left behind is put back when the setting is off, so off has no lasting effect.
     */
    private fun captureVolume(): Int = when {
        settings.sound.carAudioFullVolume && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            FullVolumeMarker.hold(owner = this)
            settings.sound.carAudioFullVolumeLeft = true
            net.prototux.aare.audio.AudioPolicyCapture.VOLUME_FULL
        }
        settings.sound.carAudioFullVolumeLeft -> net.prototux.aare.audio.AudioPolicyCapture.VOLUME_REPAIR
        else -> net.prototux.aare.audio.AudioPolicyCapture.VOLUME_AS_IS
    }

    /** The car gets the phone's music. A capture waiting for its restart still counts. */
    val feedsMusic: Boolean get() {
        val restarts = pendingRestarts.values.any { p -> p.channels.any { it.stream == SoundStream.MEDIA } }
        return audioOuts.containsKey(SoundStream.MEDIA) || restarts
    }

    /** No capture and no player has the car's music any more (consent taken back, a method that gave up): its focus isn't kept for them. */
    private fun giveBackUnused() { if (!feedsMusic) audioFocus.stopKeeping() }

    /** [fadingOut]: the music was just paused, its player still fades out. */
    fun stop(fadingOut: Boolean) {
        CaptureStatus.clear(owner = this)
        settings.unregisterListener(captureSettings)
        privilegedWatch?.close(); privilegedWatch = null
        audioFocus.close()
        pendingRestarts.values.forEach { main.removeCallbacks(it.task) }; pendingRestarts.clear()
        audioOuts.values.forEach { it.stop() }; audioOuts.clear()
        readyAudio.clear(); audioMethods.clear()
        unlockFreezeGuard.stop()
        pauseWatch.stop()
        // Muted until the pause's fade-out is over: that fade would otherwise play from the phone.
        phoneMute.set(false, restoreAfterMs = if (fadingOut) PAUSE_FADE_MS else 0L)
        playerHasMedia = false
        if (CarPlayerAudio.listener === playerAudioListener) { CarPlayerAudio.listener = null; CarPlayerAudio.mediaFormat = null }
        mediaChannel = null
        forcedOutput?.stop(); forcedOutput = null
        // The captures closed with the session (above): the loop back's volume is as it was,
        // unless a newer session's captures hold it at full volume.
        if (FullVolumeMarker.release(owner = this)) settings.sound.carAudioFullVolumeLeft = false
    }

    companion object {
        /** How long a player's pause takes to fade out, kept silent on the phone when a session ends (see teardown). */
        private const val PAUSE_FADE_MS = 1_000L
    }
}

/** What the phone's player says of itself, for the log of music that went silent. Not which app or song it is. */
internal fun describePlayer(info: PlaybackInfo?): String? = when {
    info == null -> null
    info.playing -> "its player says it plays"
    info.playWanted -> "its player is loading"
    else -> "its player is paused"
}
