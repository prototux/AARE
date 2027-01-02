package net.prototux.aare.audio

import android.os.Process
import android.os.SystemClock
import android.util.Log
import net.prototux.aare.DiagLog
import kotlin.math.abs
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.SoundStream

/**
 * Streams phone audio from a [PcmSource] to one of the car's audio channels (media or
 * navigation guidance).
 *
 * The car's stream is opened when sound starts and closed after a few seconds of silence. [Focus]
 * asks the car for the right audio focus around it, full focus for media, a transient ducking one for
 * guidance, and decides when the head unit gets it back for its own sources.
 * The stream starts once the car grants focus; the sound captured meanwhile (up to [MAX_QUEUED_MS]
 * of it) is kept and sent first, so a navigation prompt doesn't lose its first words.
 */
class CarAudioOut(
    private val source: PcmSource,
    private val channel: CarSpeaker,
    private val focus: Focus,
    /** Silent messages sent ahead of each stream, at most (see [StartSilence]). */
    private val startSilence: Int = 0,
    /** The capture ended by itself, and how (on the audio thread); not called after [stop]. */
    private val onFailed: (Ended) -> Unit = {},
    /** The source started (on the audio thread): its method works on this phone. */
    private val onStarted: () -> Unit = {},
    /** Silence that closes the car's stream: [SILENCE_MS], or [VOICE_ENGINE_SILENCE_MS] for AARE's own voice engine. */
    private val silenceMs: Long = SILENCE_MS,
    /** elapsedRealtime, and its nanoseconds for the stream's timestamps: replaced in tests. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val nanoClock: () -> Long = SystemClock::elapsedRealtimeNanos,
    /**
     * Captured music: when the car acks late, keep up to [STALL_BACKLOG_MS] for a while instead of
     * cutting (see [onQueued]). Off for prompts and AARE's player.
     */
    private val holdThroughStalls: Boolean = false,
    /**
     * Hold also before the car has acked anything of a stream: a wireless link can stall right at its
     * start. Over USB such a car may as well never ack, and is given up on as soon as before.
     */
    private val holdBeforeFirstAck: Boolean = false,
    /** [isPlaying] changed (on the audio thread). */
    private val onPlayingChanged: () -> Unit = {},
    /**
     * Fade the sound out now (media only): a mic opened, and the app's own pause takes a moment to
     * reach the car. Fades back in when it turns false.
     */
    private val hushed: () -> Boolean = { false },
    /** Play the sound at [UNDER_PROMPT] now (media only): a prompt plays over it, and nothing else lowers this copy of it. */
    private val lowered: () -> Boolean = { false },
    /** Media only: each stream comes in over [FADE_MS] instead of at full level (off in tests that read the samples back). */
    private val fadeIn: Boolean = true,
    /**
     * How long the car needs between the end of a music stream and the start of the next
     * (vehicles.json `musicRestSeconds`, 0 for most cars). Sound that comes sooner waits for it: not
     * heard, but the stream that follows is whole. See [SlowTake] for what such a car does otherwise.
     */
    private val restMs: Long = 0,
    /** Media only: what the phone's player says of itself, for the log of a stream that ends by silence; null without one. */
    private val playerState: () -> String? = { null },
) {
    /** How a capture ended by itself. */
    enum class Ended {
        /** The source's start() failed: it never gave any sound. */
        REFUSED_AT_START,
        /** The source started, then ended (its service or the audio server died). */
        DIED,
    }

    interface Focus {
        /** About to play (true) or done (false). */
        fun request(playing: Boolean)
        /** Whether the car currently lets us play. */
        val granted: Boolean
    }

    @Volatile private var running = false
    private var thread: Thread? = null
    /** Length of one message's audio, in ms (Android Auto's chunk size, see [chunkBytes]). */
    private val chunkMs: Double = channel.format?.let { 1000.0 * chunkBytes(it.sampleRate, it.channels) / (2 * it.channels) / it.sampleRate } ?: 20.0
    /** How many chunks hold [ms] of audio (at least one). */
    private fun chunksFor(ms: Int) = maxOf(1, Math.ceil(ms / chunkMs).toInt())
    private val queueLimit = chunksFor(MAX_QUEUED_MS)
    private val primeChunks = chunksFor(PRIME_MS)
    private val underflowBacklog = chunksFor(UNDERFLOW_BACKLOG_MS)
    private val guidance = channel.stream == SoundStream.GUIDANCE
    private val baseBacklog = if (guidance) queueLimit else chunksFor(LIVE_BACKLOG_MS)
    /** Until when (elapsedRealtime) to keep the larger backlog after the car reported an underflow. */
    @Volatile private var underflowUntil = 0L
    private val stallBacklog = chunksFor(STALL_BACKLOG_MS)
    /** Until when (elapsedRealtime) to keep [stallBacklog] after the link stalled (capture thread). */
    private var stallUntil = 0L
    /** A stall may start a hold: the queue has caught up since the last one (capture thread). */
    private var stallArmed = true
    /** How the car takes this stream's sound (capture thread). */
    private val take = SlowTake(chunkMs)
    /** The wait for the car's rest is in the connection log already (capture thread). */
    private var restNoted = false
    /** Whether we're actually feeding the car sound right now (read from [onUnderflow], written by the capture thread). */
    @Volatile private var playing = false
    /** Whether a stream to the car is open with sound in it (or within [silenceMs] of its last sound). */
    val isPlaying: Boolean get() = playing
    private fun setPlaying(on: Boolean) {
        if (playing == on) return
        playing = on
        onPlayingChanged()
    }
    /** When playback last stopped (elapsedRealtime): some head units underflow right after, not mid-stream. */
    @Volatile private var stoppedAtMs = 0L
    /**
     * Chunks kept when the car falls behind. Normally small to stay near real time; for a while
     * after an underflow, bigger, so a slow patch of acks doesn't turn into more gaps.
     */
    private val maxBacklog: Int
        get() {
            val now = clock()
            var max = baseBacklog
            if (now < underflowUntil) max = maxOf(max, underflowBacklog)
            if (now < stallUntil) max = maxOf(max, stallBacklog)
            return max
        }

    /** The car ran out of sound on this stream: trim less for [UNDERFLOW_HOLD_MS]. */
    fun onUnderflow() {
        val now = clock()
        // Some head units report one at every stream end rather than an actual gap: ignore it
        // while we're not playing, or just after we stopped, so it doesn't lag the next stream.
        if (!playing || now - stoppedAtMs < IGNORE_UNDERFLOW_AFTER_STOP_MS) return
        // Some head units report one at every stream end: log only the first of a burst.
        val quiet = now < underflowUntil
        underflowUntil = now + UNDERFLOW_HOLD_MS
        if (!quiet) DiagLog.add("car audio ($label): the car ran out of sound ${(now - startedAtMs) / 1000.0} s into the stream")
        if (!quiet) Log.i(TAG,"car audio underflow on ${channel.stream} (${channel.underflows} so far), keeping up to $underflowBacklog chunks")
    }

    /**
     * After sending what the car had room for, [queued] chunks are still waiting. More than the
     * live backlog: the car or the link to it stalled (its ack window stays full), so keep up to
     * [STALL_BACKLOG_MS] for [STALL_HOLD_MS], and a few slow seconds delay the music
     * instead of cutting it. One hold per stall: the next needs the queue to have caught up first
     * (down to half the live backlog), so a car that always keeps a backlog isn't kept late for good.
     * Only with [holdThroughStalls], and never for prompts (their backlog is already [MAX_QUEUED_MS]).
     */
    private fun onQueued(queued: Int, now: Long) {
        if (!holdThroughStalls || channel.stream == SoundStream.GUIDANCE) return
        if (queued <= baseBacklog / 2) { stallArmed = true; return }
        if (queued <= baseBacklog || !stallArmed) return
        if (!holdBeforeFirstAck && channel.streamAcks == 0) return
        stallArmed = false
        stallUntil = now + STALL_HOLD_MS
        DiagLog.add("car audio ($label): the link to the car is slow, holding up to $STALL_BACKLOG_MS ms for ${STALL_HOLD_MS / 1000} s (${channel.droppedChunks} chunks lost so far)")
    }

    /** Whether the car still needs its rest from the last stream, said once per wait. */
    private fun resting(): Boolean {
        if (guidance || restMs <= 0) return false
        val idle = channel.idleMs
        if (idle == null || idle >= restMs) { restNoted = false; return false }
        if (!restNoted) {
            restNoted = true
            DiagLog.add("car audio ($label): sound ${idle / 1000.0} s after the last stream ended; this car needs ${restMs / 1000} s, so it is heard in ${(restMs - idle) / 1000.0} s")
        }
        return true
    }

    /** A connection-log line, once per stream, when the car takes it far slower than it plays. Changes nothing about the stream. */
    private fun noteSlowTake(now: Long, full: Boolean) {
        if (take.tooSlow(now, channel.streamTaken, full)) DiagLog.add("car audio ($label): the car takes the sound far too slowly, " +
            "${take.taken} of ${take.due} chunks in ${SlowTake.WINDOW_MS / 1000} s: most of it isn't heard")
    }

    fun start() {
        val format = channel.format ?: return
        running = true
        thread = Thread({ loop(format.sampleRate, format.channels) }, "aare-audio-${channel.stream.name.lowercase()}").apply { start() }
    }

    private fun loop(rate: Int, channels: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        if (!source.start()) {
            // Not a failure to act on if stop() came meanwhile (a slow start outlasts its join).
            val wanted = running
            running = false
            source.release()
            if (wanted) onFailed(Ended.REFUSED_AT_START)
            return
        }
        onStarted()
        // Android Auto's chunk size (see [chunkBytes]): head units may be tuned to exactly that.
        val chunk = chunkBytes(rate, channels)
        val buf = ByteArray(10 + chunk)
        var lastSound = 0L
        playing = false
        var frames = 0L
        // Timestamps on the video's clock (elapsedRealtime, see VideoEncoder),
        // rather than starting at 0 µs.
        val clockStartUs = nanoClock() / 1_000
        // Chunks (with their timestamp) waiting for focus or for room in the car's ack window.
        val queued = ArrayDeque<Pair<ByteArray, Long>>()
        // The source ended by itself (its service or the audio server died), not by stop(): the
        // next capture method takes over, rather than the car going silent for the rest of the drive.
        var died = false
        // Build up a lead before feeding the car (again): see PRIME_MS.
        var priming = true
        // Asked for a stream that wasn't open at once: some cars answer later, and its start is then.
        var opening = false
        // Gain of the fade to [wantedGain]: 1 plays the sound as it is.
        var gain = 1f
        val fadeStep = 1f / (rate * FADE_MS / 1000f)
        fun queue(ts: Long) {
            queued.addLast(buf.copyOf() to ts)
            while (queued.size > queueLimit) queued.removeFirst()
        }
        // The visualizer's copy of the music (see PcmTap): only what the car got, when it got it.
        if (!guidance) PcmTap.open(this, PcmTap.Format(rate, channels))
        // Gain of the fade-in at a stream's start (media only): the music comes in over FADE_MS
        // rather than at full level, on connecting and after a pause, a call or a prompt.
        var startGain = 1f
        fun send(b: ByteArray, ts: Long) {
            // The silence put ahead of the sound doesn't use up the fade.
            if (startGain < 1f && !isSilent(b, 10, chunk)) startGain = fade(b, 10, chunk, channels, startGain, 1f, fadeStep)
            if (!channel.sendPcm(b, 10, chunk, ts)) return
            if (!guidance) PcmTap.ring?.write(b, 10, chunk, clock())
        }
        try {
            while (running) {
                var got = 0
                while (got < chunk && running) {
                    val n = source.read(buf, 10 + got, chunk - got)
                    if (n < 0) { died = running; running = false; break }
                    if (n == 0) { Thread.sleep(2); continue } // no data yet: yield, don't busy-spin
                    got += n
                }
                if (got < chunk) continue
                // Before the silence check: hushed sound counts as quiet, and closes the stream like a pause.
                if (!guidance) gain = fade(buf, 10, chunk, channels, gain, wantedGain(), fadeStep)
                noteAckMode()
                val now = clock()
                if (!isSilent(buf, 10, chunk)) lastSound = now
                val ts = clockStartUs + frames * 1_000_000L / rate
                frames += chunk / (2 * channels)
                if (!playing && lastSound == now && !resting()) {
                    focus.request(true)
                    setPlaying(true)
                } else if (playing && now - lastSound > if (channel.started) silenceMs else minOf(silenceMs, SILENCE_MS)) {
                    // A longer silence is for a stream that is open. Without the car's focus there is
                    // none (a call): the focus is given back as usual, so the next sound asks for it.
                    noteDropped()
                    noteStream(now, bySilence = true)
                    channel.stopPlayback()
                    focus.request(false)
                    setPlaying(false)
                    stoppedAtMs = now
                    queued.clear()
                    if (!guidance) PcmTap.ring?.clear()
                }
                if (!playing) continue
                if (!channel.started || opening && focus.granted) {
                    // Keep the sound until the car grants focus, then open the stream.
                    if (!focus.granted || resting()) { queue(ts); continue }
                    channel.startPlayback()
                    opening = !channel.started
                    if (opening) { queue(ts); continue }
                    take.started(now)
                    startedAtMs = now; maxQueued = queued.size; focusDropped = 0; underflowsAtStart = channel.underflows
                    if (!guidance && fadeIn) startGain = 0f
                    // Silence ahead of the sound, stamped like the sound's start. Not
                    // more than the stream was quiet for (stoppedAtMs is 0 before the first one).
                    val silent = StartSilence.cap(startSilence, now - stoppedAtMs, 1000.0 / chunkMs)
                    // Prompts keep their whole start; media keeps only a little, or it would lag
                    // behind real time (video lip sync) for the whole stream. Use the base backlog,
                    // not a raised one left over from the last stream's underflow. The silence
                    // counts towards it: on top, it would put the music further behind the video.
                    val keep = StartSilence.soundKept(baseBacklog, silent, keepAll = channel.stream == SoundStream.GUIDANCE)
                    while (queued.size > keep) queued.removeFirst()
                    if (silent > 0) {
                        val at = queued.firstOrNull()?.second ?: ts
                        repeat(silent) { queued.addFirst(ByteArray(10 + chunk) to at) }
                    }
                    priming = true
                } else if (!focus.granted) {
                    // Focus lost mid-stream (the Ford answers a nav prompt's request with LOSS):
                    // close the stream rather than leave it open and empty. The Ford keeps mixing
                    // a starved media stream under the prompt, and the prompt crackles. When focus
                    // returns, the branch above opens a new stream with a fresh lead.
                    focusDropped += 1 + queued.size
                    noteStream(now)
                    channel.stopPlayback()
                    stoppedAtMs = now
                    queued.clear()
                    if (!guidance) PcmTap.ring?.clear()
                    continue
                }
                noteSlowTake(now, full = queued.isNotEmpty() && !channel.hasRoom)
                if (priming) {
                    queue(ts)
                    if (queued.size < primeChunks) continue
                    priming = false
                    if (queued.size > maxQueued) maxQueued = queued.size
                    while (queued.isNotEmpty() && channel.hasRoom) queued.removeFirst().let { (b, t) -> send(b, t) }
                    continue
                }
                if (queued.isEmpty() && channel.hasRoom) {
                    // A copy: the writer thread sends the array later, and buf is refilled meanwhile.
                    send(buf.copyOf(), ts)
                    continue
                }
                // Catching up: send the backlog in order, as fast as the car's ack window allows.
                queue(ts)
                if (queued.size > maxQueued) maxQueued = queued.size
                while (queued.isNotEmpty() && channel.hasRoom) queued.removeFirst().let { (b, t) -> send(b, t) }
                onQueued(queued.size, now)
                // The car stays behind (or never acks): stay close to real time. The oldest goes
                // through sendPcm so dropped chunks still count towards ack-less detection.
                while (queued.size > maxBacklog) queued.removeFirst().let { (b, t) -> send(b, t) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "audio capture stopped", e)
        } finally {
            if (playing) { runCatching { noteStream(clock()); channel.stopPlayback() }; focus.request(false); stoppedAtMs = clock() }
            setPlaying(false)
            queued.clear()
            if (!guidance) PcmTap.close(this)
            source.release()
            if (died) onFailed(Ended.DIED)
        }
    }

    private fun wantedGain() = when {
        hushed() -> 0f
        lowered() -> UNDER_PROMPT
        else -> 1f
    }

    @Volatile private var startedAtMs = 0L
    private var maxQueued = 0
    private var focusDropped = 0
    private var underflowsAtStart = 0

    /**
     * One connection-log line per stream: how the car kept up with it. Music that ends [bySilence] while its player says
     * it plays wasn't paused: the sound didn't reach AARE.
     */
    private fun noteStream(now: Long, bySilence: Boolean = false) {
        if (!channel.started) return
        DiagLog.add("car audio ($label): stream ${(now - startedAtMs) / 1000.0} s, sent ${channel.streamSent}, " +
            "${channel.streamAcks} acks, window ${channel.maxUnacked}, longest ack wait ${channel.maxAckGapMs} ms, " +
            "backlog max $maxQueued, car underflows ${channel.underflows - underflowsAtStart}" +
            (if (focusDropped > 0) ", $focusDropped chunks muted (no focus)" else "") +
            if (bySilence && !guidance) ", ended by silence, ${playerState() ?: "no player known"}" else "")
    }

    private var lastAckless = false
    private var droppedLogged = 0L
    private val label get() = channel.stream.name.lowercase()

    /** Connection-log line when the stream stops or resumes waiting for the car's acks. */
    private fun noteAckMode() {
        val now = channel.ackless
        if (now == lastAckless) return
        lastAckless = now
        DiagLog.add("car audio ($label): " + when {
            now && channel.dropsOverflow -> "the car drops what it can't take (protocol 5.0 and later), sending unpaced"
            now -> "no acks from the car, sending unpaced"
            else -> "acks back, paced by the car again"
        })
    }

    /** Connection-log line with the chunks dropped (car's window full) during the stream that just ended. */
    private fun noteDropped() {
        val d = channel.droppedChunks - droppedLogged
        droppedLogged = channel.droppedChunks
        if (d > 0) DiagLog.add("car audio ($label): $d chunks dropped (car's window full)")
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    companion object {
        private const val TAG = "AareAudioOut"
        const val SILENCE_MS = 3_000L
        /**
         * For AARE's voice engine, which sends only finished prompts: the car's own sound comes back
         * soon after one ends, and this is still long enough for the pause between two sentences.
         */
        const val VOICE_ENGINE_SILENCE_MS = 800L
        /**
         * For the music of a car that needs a rest between two streams (vehicles.json
         * `musicRestSeconds`): the stream goes on through a pause, silent, so that going on with the
         * music needs no new one.
         */
        const val RESTING_CAR_SILENCE_MS = 30_000L
        /** Sound kept while waiting for the car's focus grant. */
        private const val MAX_QUEUED_MS = 1_000
        /** Backlog kept once media plays. */
        private const val LIVE_BACKLOG_MS = 240
        /**
         * Sound sent ahead in one burst whenever we start (or resume) feeding the car.
         * The capture delivers unevenly (gaps of 50-130 ms where 20 ms was due), and a head unit
         * that doesn't pace us (the Ford's window is 4096) plays what it gets at once: with nothing
         * ahead, every late chunk is a gap, heard as crackle. Before, the only lead was whatever
         * piled up waiting for focus: ~240 ms for music at its start, next to nothing for prompts
         * (the Ford answers at once) or for music after one.
         */
        private const val PRIME_MS = 200
        /** Backlog after an underflow: more latency, fewer gaps. Bounded by [MAX_QUEUED_MS]. */
        private const val UNDERFLOW_BACKLOG_MS = 500
        private const val UNDERFLOW_HOLD_MS = 30_000L
        /**
         * Backlog through a stall ([holdThroughStalls]): a Wi-Fi link held the car's acks for up to
         * 350 ms several times in a row, and a car on a cable for a second (#667).
         */
        private const val STALL_BACKLOG_MS = MAX_QUEUED_MS
        private const val STALL_HOLD_MS = 10_000L
        /** A head unit's end-of-stream underflow lands within this long of us stopping: not a real gap. */
        private const val IGNORE_UNDERFLOW_AFTER_STOP_MS = 1_000L

        /**
         * Bytes per audio message, as Android Auto sends them: 2048 samples at 44.1 or 48 kHz, 1024
         * otherwise (gearhead's CarAudioConfiguration sizing, via #163). AARE sent 20 ms chunks
         * (3840 bytes at 48 kHz stereo, 640 for 16 kHz prompts).
         */
        fun chunkBytes(rate: Int, channels: Int): Int = (if (rate == 44_100 || rate == 48_000) 2048 else 1024) * channels * 2

        /** How long the hush fade takes, either way, and a media stream's fade-in at its start. */
        const val FADE_MS = 150

        /** The music's level under a prompt, where AARE has to lower it itself: as low as Android puts a player. */
        const val UNDER_PROMPT = 0.2f

        /**
         * Scales the 16-bit samples in [b] by a gain moving from [gain] towards [target] by [step]
         * per frame; returns the gain reached. Leaves them untouched at full gain.
         */
        fun fade(b: ByteArray, off: Int, len: Int, channels: Int, gain: Float, target: Float, step: Float): Float {
            if (gain == 1f && target == 1f) return gain
            var g = gain
            var i = off
            val end = off + len
            while (i + 2 * channels <= end) {
                g = if (g < target) minOf(target, g + step) else maxOf(target, g - step)
                repeat(channels) {
                    val v = (((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)) * g).toInt()
                    b[i] = v.toByte()
                    b[i + 1] = (v shr 8).toByte()
                    i += 2
                }
            }
            return g
        }

        /** Digital silence or noise floor (captures deliver zeros when nothing plays). */
        fun isSilent(b: ByteArray, off: Int, len: Int): Boolean {
            var i = off
            val end = off + len - 1
            while (i < end) {
                val s = (b[i].toInt() and 0xff) or (b[i + 1].toInt() shl 8)
                if (abs(s.toShort().toInt()) > 8) return false
                i += 8 // sampling every 4th sample is plenty to detect sound
            }
            return true
        }
    }
}
