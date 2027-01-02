package net.prototux.aare.aap.channels

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.UpdateUiConfigReplyOuterClass.UpdateUiConfigReply
import aap_protobuf.service.control.message.UpdateUiConfigRequestOuterClass.UpdateUiConfigRequest
import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.media.shared.message.ConfigOuterClass.Config
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.shared.message.MediaOptionsOuterClass.MediaOptions
import aap_protobuf.service.media.shared.message.MediaStatsOuterClass.MediaStats
import aap_protobuf.service.media.shared.message.SetupOuterClass.Setup
import aap_protobuf.service.media.shared.message.StartOuterClass.Start
import aap_protobuf.service.media.shared.message.StopOuterClass.Stop
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiConfig
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.source.message.AckOuterClass.Ack
import aap_protobuf.service.media.source.message.MicrophoneRequestOuterClass.MicrophoneRequest
import aap_protobuf.service.media.source.message.MicrophoneResponseOuterClass.MicrophoneResponse
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
import aap_protobuf.service.media.video.message.VideoFocusNotificationOuterClass.VideoFocusNotification
import aap_protobuf.service.media.video.message.VideoFocusReasonOuterClass.VideoFocusReason
import aap_protobuf.service.media.video.message.VideoFocusRequestNotificationOuterClass.VideoFocusRequestNotification
import net.prototux.aare.aap.AapMessage
import net.prototux.aare.aap.MediaMsg
import net.prototux.aare.aap.Priority
import net.prototux.aare.aap.ServiceChannel
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import net.prototux.aare.aap.link.toSoundFormat
import net.prototux.aare.aap.link.toSoundStream
import net.prototux.aare.link.CarMic
import net.prototux.aare.link.CarMicListener
import net.prototux.aare.link.CarScreen
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.CarSpeakerListener
import net.prototux.aare.link.SoundFormat
import net.prototux.aare.link.SoundStream

/**
 * Common part of the phone→head unit media streams (video and audio sinks on the head unit):
 * setup, config, start/stop, and ack-based flow control.
 *
 * The head unit tells us in its Config how many media messages may be in flight without an ack
 * ([maxUnacked]); every DATA message is acked. We never exceed that window.
 */
abstract class MediaSinkChannel(service: Service, name: String, private val codec: MediaCodecType) : ServiceChannel(service, name) {
    @Volatile var ready = false
        private set
    @Volatile var maxUnacked = 1
        private set
    @Volatile var started = false
        protected set
    protected var configIndices: List<Int> = emptyList()
    /**
     * The id the next START announces. The first session is 0 and the
     * id moves on at each STOP, so a restart after a stop is a new session.
     */
    private val sessionCounter = AtomicInteger(0)
    @Volatile protected var mediaSession = 0
    /** The session before the current one (the one last stopped), -1 before any. */
    @Volatile private var previousSession = -1
    /**
     * The head unit has acked with the running session's id. Until it has, acks aren't checked
     * against the session at all: a head unit that sends another id (or none) keeps being paced
     * by every ack it sends.
     */
    @Volatile private var sessionEchoed = false
    /** [sessionEchoed] for the session last stopped, for its late acks. */
    @Volatile private var previousEchoed = false
    protected val unacked = AtomicInteger(0)
    /**
     * DATA messages handed to the session and not on the wire yet. The ack window alone doesn't
     * bound them: a head unit that isn't waited for, or with a window of thousands (a Ford SYNC 4),
     * would have a link that stands still for a moment pile up everything made meanwhile, and get
     * it all late afterwards.
     */
    private val unwritten = AtomicInteger(0)
    /** The most [unwritten] messages before new ones are held back. */
    protected abstract val maxUnwritten: Int
    /**
     * Some head units don't ack (newer protocol versions), and some ack for a while then go quiet
     * mid-stream. Either way we eventually stop counting acks rather than stall the stream; an ack
     * arriving later turns counting back on. A [dropsOverflow] stream is ackless from its START.
     */
    @Volatile var ackless = false
        private set
    /** Messages tried (sent or dropped) since the last ack, or since the stream started. */
    private val sinceAck = AtomicInteger(0)
    @Volatile private var ackSeen = false
    /** When the last ack arrived (System.nanoTime), or the stream started. */
    @Volatile private var lastAckNs = System.nanoTime()
    /** How long a head unit that has acked may go without one, window full, before we stop waiting (#82). */
    @Volatile var ackStallMs = ACK_STALL_MS
    /** This stream (since START), for diagnostics: DATA messages sent, ack messages, longest wait for an ack with data in flight. */
    @Volatile var streamSent = 0
        private set
    @Volatile var streamAcks = 0
        private set
    /** Messages of this stream those acks were for: some head units ack several at once. */
    @Volatile var streamTaken = 0
        private set
    @Volatile var maxAckGapMs = 0L
        private set
    /** When the last stream was closed (System.nanoTime); null before the first one was. */
    @Volatile var stoppedAtNs: Long? = null
        private set
    /** The head unit's latest playback statistics (MEDIA_STATS), for diagnostics; null until one comes. */
    @Volatile var mediaStats: MediaStats? = null
        private set

    override fun onOpened() {
        send(MediaMsg.SETUP, Setup.newBuilder().setType(codec).build())
    }

    /** [n] frames were acked; never below zero. AtomicInteger.updateAndGet does this, but only from Android 7. */
    private fun takeUnacked(n: Int) {
        do { val before = unacked.get() } while (!unacked.compareAndSet(before, maxOf(0, before - n)))
    }

    override fun onMessage(msg: AapMessage) {
        when (msg.id) {
            MediaMsg.CONFIG -> {
                if (ignoresConfig()) return session.log.i("$name: another Config while the stream runs, ignored")
                val cfg = Config.parseFrom(msg.bodyBytes())
                maxUnacked = if (cfg.hasMaxUnacked() && cfg.maxUnacked > 0) cfg.maxUnacked else 1
                // At least this window applies in drop overflow mode (it never waits on it).
                if (dropsOverflow) maxUnacked = maxOf(maxUnacked, DROP_OVERFLOW_MIN_UNACKED)
                configIndices = cfg.configurationIndicesList
                ready = cfg.status == Config.Status.STATUS_READY
                onConfig(cfg)
            }
            MediaMsg.ACK -> {
                // Acks on a drop overflow stream pace nothing: they are ignored.
                if (dropsOverflow) return
                val ack = Ack.parseFrom(msg.bodyBytes())
                val now = System.nanoTime()
                if (!ackCounts(ack)) {
                    // Still the head unit acking: a run of ignored acks is no stall.
                    lastAckNs = now
                    return
                }
                sinceAck.set(0)
                ackSeen = true
                if (unacked.get() > 0) maxAckGapMs = maxOf(maxAckGapMs, (now - lastAckNs) / 1_000_000)
                streamAcks++
                lastAckNs = now
                // Acks are back: let the car pace us again (its window is its flow control).
                if (ackless) { ackless = false; unacked.set(0) }
                val n = ackedCount(ack)
                streamTaken += n
                // Never go negative: some head units ack frames sent before a restart.
                takeUnacked(n)
                onAcked()
            }
            MediaMsg.MEDIA_STATS -> onMediaStats(msg)
            else -> onOtherMessage(msg)
        }
    }

    /**
     * Whether an ack is for this stream's window. Once the head unit has acked with the running
     * session's id, only that session's acks count (ids compared modulo 256, as the head unit may
     * keep only a byte), and while stopped only the late acks of the session just stopped (compared
     * the same way); before that, every ack counts. An ack for more than [MAX_ACKED] messages is
     * logged and ignored. An ignored ack still shows the link is alive (see [noteAttempt]).
     */
    private fun ackCounts(ack: Ack): Boolean {
        val id = ack.sessionId
        if (started && id % 256 == mediaSession % 256) sessionEchoed = true
        if (if (started) sessionEchoed else previousEchoed) {
            val forUs = id % 256 == (if (started) mediaSession else previousSession) % 256
            if (!forUs) {
                // The previous session's late acks are expected right after a restart: not worth a line.
                if (!started || id % 256 != previousSession % 256) session.log.d("$name: ack for session $id ignored (current $mediaSession, started=$started)")
                return false
            }
        }
        val n = ackedCount(ack)
        if (n > MAX_ACKED) {
            session.log.w("$name: ack for $n messages ignored (at most $MAX_ACKED)")
            return false
        }
        return true
    }

    /**
     * How many messages an ack is for: one receive time each when the head unit sends them,
     * otherwise its count. An ack without either, or with a count of 0, is taken for one.
     */
    private fun ackedCount(ack: Ack): Int = when {
        ack.receiveTimestampNsCount > 0 -> ack.receiveTimestampNsCount
        ack.hasAck() && ack.ack > 0 -> ack.ack
        else -> 1
    }

    /**
     * A head unit reports how playback goes every few seconds when the START's media options ask
     * for it, as some do. Kept and logged only; one we can't read is dropped.
     */
    private fun onMediaStats(msg: AapMessage) {
        val stats = runCatching { MediaStats.parseFrom(msg.bodyBytes()) }.getOrNull()
            ?: return session.log.d("$name: unreadable media stats (${msg.bodyLength} bytes)")
        mediaStats = stats
        session.log.d("$name media stats: ${describe(stats)}")
    }

    private fun describe(s: MediaStats) = buildList {
        if (s.hasFrameCount()) add("frames ${s.frameCount}")
        if (s.hasAudioUnderrunCount()) add("underruns ${s.audioUnderrunCount}")
        if (s.hasAudioOverflowCount()) add("overflows ${s.audioOverflowCount}")
        if (s.hasVideoOverflowCount()) add("video overflows ${s.videoOverflowCount}")
        if (s.hasAudioDelayUs()) add("audio delay ${s.audioDelayUs.avg} us")
        if (s.hasVideoDelayUs()) add("video delay ${s.videoDelayUs.avg} us")
    }.joinToString()

    /**
     * Send priority of this stream's DATA. START and STOP use it too, so they stay in order with
     * the data around them instead of overtaking it at control priority.
     */
    protected abstract val dataPriority: Int

    /**
     * Whether this stream runs in "drop overflow" mode: its START says so (field 3 = 2) and
     * carries media options (field 4), and from then on it sends without waiting for acks and
     * ignores those that come; the head unit drops what it can't take. Only when asked for this
     * car (vehicles.json `dropOverflow`), and only to head units new enough for it (video 6.0 and
     * later, audio 5.0 and later): every other head unit keeps the ack-paced stream. Valid once the
     * channel is attached (the head unit's version is known before any channel opens).
     */
    abstract val dropsOverflow: Boolean

    /** The media options a [dropsOverflow] stream's START carries. */
    protected abstract fun startMediaOptions(): MediaOptions

    protected open fun onConfig(cfg: Config) {}
    /** Whether a Config now is ignored altogether (its window, indices and status included). */
    protected open fun ignoresConfig(): Boolean = false
    protected open fun onAcked() {}
    protected open fun onOtherMessage(msg: AapMessage) {}

    /** Starts a media session with the given configuration index. */
    protected fun startStream(configIndex: Int) {
        mediaSession = sessionCounter.get()
        sessionEchoed = false
        unacked.set(0)
        sinceAck.set(0)
        lastAckNs = System.nanoTime()
        streamSent = 0; streamAcks = 0; streamTaken = 0; maxAckGapMs = 0
        val start = Start.newBuilder().setSessionId(mediaSession).setConfigurationIndex(configIndex)
        if (dropsOverflow) {
            start.setAckMode(ACK_MODE_DROP_OVERFLOW).setMediaOptions(startMediaOptions())
            ackless = true
        }
        send(MediaMsg.START, start.build(), dataPriority)
        started = true
    }

    protected fun stopStream() {
        if (!started) return
        started = false
        previousSession = mediaSession
        previousEchoed = sessionEchoed
        sessionCounter.incrementAndGet()
        send(MediaMsg.STOP, Stop.getDefaultInstance(), dataPriority)
        stoppedAtNs = System.nanoTime()
    }

    /**
     * Counts a message we tried to send (sent or dropped for lack of window). Head units may stop
     * acking: some never ack (newer protocol versions), some ack for a while then go quiet mid-
     * stream (#82: music plays a second, then the in-flight window fills and never drains, so every
     * chunk is dropped and the car falls silent until reconnect). Either way, once we are well past
     * the window with no ack in sight, stop waiting for acks so the stream keeps flowing.
     *
     * A head unit that has acked is only given up on after [ackStallMs] without an ack: holding
     * acks back while its buffer is full is how a car slows us down, and counting messages
     * mistook that for a stall (a few hundred ms of held acks), so the stream went unpaced for
     * good, overran the car (crackling) and the car eventually dropped the channel. Dropped
     * messages count too, or a full, stuck window would hide the stall.
     */
    protected fun noteAttempt() {
        if (ackless) return
        val count = sinceAck.incrementAndGet()
        val stalled = if (!ackSeen) count > 2 * maxUnacked + ACKLESS_AFTER
            else count > 2 * maxUnacked + ACKLESS_AFTER && (System.nanoTime() - lastAckNs) / 1_000_000 >= ackStallMs
        if (stalled) stopWaitingForAcks()
    }

    private fun stopWaitingForAcks() {
        ackless = true
        unacked.set(0)
    }

    /**
     * Stops waiting for acks if the window has been full since [fullSinceNs] (System.nanoTime) and
     * no ack came for [ackStallMs] of that time; whether it did. For a stream that holds messages
     * back while the window is full instead of offering them to [noteAttempt].
     */
    protected fun giveUpOnAcks(fullSinceNs: Long): Boolean {
        val now = System.nanoTime()
        // Both, as the last ack may be long gone when a still picture starts moving and fills the window.
        if (minOf(now - fullSinceNs, now - lastAckNs) / 1_000_000 < ackStallMs) return false
        stopWaitingForAcks()
        return true
    }

    /** Whether the in-flight window has room for one more message. */
    protected fun windowOpen() = ackless || unacked.get() < maxUnacked

    /** Whether the link takes what it is given: not too much of this stream still waits to be written. */
    protected fun linkKeepsUp() = unwritten.get() < maxUnwritten

    /** A message is on the wire, so there may be room for the next (writer thread). */
    protected open fun onWritten() {}

    /**
     * Sends a DATA message. [buf] must have 10 bytes of headroom before [offset] (id + timestamp),
     * which this fills in so the payload is never copied.
     */
    protected fun sendData(buf: ByteArray, offset: Int, length: Int, timestampUs: Long, priority: Int, onSent: (() -> Unit)? = null) {
        val start = offset - 10
        require(start >= 0) { "need 10 bytes of headroom" }
        buf[start] = (MediaMsg.DATA shr 8).toByte()
        buf[start + 1] = MediaMsg.DATA.toByte()
        for (i in 0 until 8) buf[start + 2 + i] = (timestampUs ushr (56 - 8 * i)).toByte()
        unacked.incrementAndGet()
        streamSent++
        noteAttempt()
        if (ackless) unacked.set(0)
        val plain = if (start == 0) buf else buf.copyOfRange(start, offset + length)
        unwritten.incrementAndGet()
        session.sendRaw(id, plain, length + 10, priority = priority) {
            unwritten.decrementAndGet()
            onSent?.invoke()
            onWritten()
        }
    }

    protected fun sendCodecConfigData(data: ByteArray, offset: Int, length: Int, priority: Int) {
        val plain = ByteArray(2 + length)
        plain[0] = (MediaMsg.CODEC_CONFIG shr 8).toByte()
        plain[1] = MediaMsg.CODEC_CONFIG.toByte()
        System.arraycopy(data, offset, plain, 2, length)
        session.sendRaw(id, plain, priority = priority)
    }

    override fun onClosed() {
        ready = false
        started = false
    }

    companion object {
        /** The most messages one ack may be for. */
        const val MAX_ACKED = 4096

        /** START field 3 for a stream the head unit paces by dropping, not by holding acks back. */
        const val ACK_MODE_DROP_OVERFLOW = 2
        const val DROP_OVERFLOW_MIN_UNACKED = 24
        const val ACKLESS_AFTER = 16
        /** No ack for this long (window full) from a head unit that did ack: it has stalled (#82). */
        const val ACK_STALL_MS = 2_000L
    }
}

/**
 * The projected display. The phone picks one of the head unit's video configurations, streams
 * H.264 and reacts to video focus (the driver switching to the car's own screens and back).
 */
class VideoChannel(
    service: Service,
    private val listener: Listener,
    /** H.264 Baseline unless the head unit only offers H.265 and the phone can encode it. */
    val codec: MediaCodecType = MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP,
    /** Allow drop overflow mode on this head unit (see [dropsOverflow]); off by default. */
    private val allowDropOverflow: Boolean = false,
    /** How long a UI config reply waits for a frame; tests on slow machines give it longer. */
    private val uiReplyWaitMs: Long = UI_REPLY_WAIT_MS,
    /**
     * START the stream only once the head unit gives the projection focus, not as soon as it sends
     * its Config (`AapRules.startVideoOnFocus`, on unless vehicles.json says otherwise).
     */
    private val startOnFocus: Boolean = false,
) : MediaSinkChannel(service, "video", codec), CarScreen {

    interface Listener {
        /** Choose among the head unit's configurations; return the index into [configs]. */
        fun chooseConfiguration(configs: List<VideoConfiguration>, preferred: List<Int>): Int

        /** Start (or restart) the encoder for this configuration. */
        fun onVideoStart(index: Int, config: VideoConfiguration)

        /** Projection visible or not. When it becomes visible, send a key frame. */
        fun onVideoFocus(projected: Boolean)

        /** Frames were dropped to catch up: the next frame sent must be a key frame. */
        fun onKeyFrameNeeded()

        /**
         * The head unit changed the UI layout (insets, margins) of the running stream: lay the
         * projection out with [config], then call [applied]. The head unit gets its reply once a
         * frame has followed.
         */
        fun onUiConfig(config: UiConfig, applied: () -> Unit) = applied()

        /** Every focus message from the head unit, before it's acted on: [asked] when it was a request, not an answer. For the log. */
        fun onVideoFocusMessage(mode: VideoFocusMode, asked: Boolean, byItself: Boolean = false) {}

        /** How a stream started or was cut short ([VideoNotes]), for the connection log. */
        fun onNote(line: String) {}
    }

    val configs: List<VideoConfiguration> = service.mediaSinkService.videoConfigsList
    @Volatile var chosen: VideoConfiguration? = null
        private set
    /** The configuration index of the running stream, to START a new session on the same one. */
    @Volatile private var startIndex = 0
    @Volatile override var focused = false
        private set
    /** The head unit has sent a focus notification or request since the stream started. */
    @Volatile override var focusHeard = false
        private set

    private class Pending(val buf: ByteArray, val offset: Int, val length: Int, val ptsUs: Long, val key: Boolean, val recycle: (ByteArray) -> Unit)
    private val pending = ArrayDeque<Pending>()
    private val lock = Any()
    /** When a frame first found the in-flight window full (System.nanoTime), 0 while it has room. */
    private var windowFullSinceNs = 0L
    @Volatile private var codecConfig: ByteArray? = null
    /** A UI config request that came before the configuration was chosen: applied once it is. */
    @Volatile private var earlyUiRequest: UpdateUiConfigRequest? = null
    /** Applied UI configs, confirmed to the head unit after the next frame sent. */
    private val uiReplies = ConcurrentLinkedQueue<UiConfig>()
    private var needKeyFrame = true
    @Volatile override var droppedFrames = 0L
        private set

    // How well the head unit keeps up, for the phone's adaptive bitrate.
    /** Frames waiting for room in the ack window. */
    @Volatile override var pendingFrames = 0
        private set
    /** Times the backlog overflowed and was dropped (not the drops while waiting for a key frame). */
    @Volatile override var congestionDrops = 0L
        private set
    /** Send to ack of the latest acked frame: transport, head-unit queue and decode. */
    @Volatile override var ackLatencyMs = 0L
        private set
    /** Session queue to socket write of the latest frame: grows when the link (TCP) backs up. */
    @Volatile override var sendLatencyMs = 0L
        private set
    private val sentAt = ArrayDeque<Long>()

    override val openPriority = 0
    override val dataPriority = Priority.VIDEO
    override val maxUnwritten get() = MAX_UNWRITTEN
    override val dropsOverflow: Boolean get() = allowDropOverflow && session.headUnitAtLeast(6, 0)
    override fun startMediaOptions() = StartMediaOptions.video()

    /** The stream was started from a Config; later ones are ignored (a restart mid-stream helps no one). */
    @Volatile private var configured = false
    /** A start after a WAIT Config is pending. */
    @Volatile private var waitTimer = false
    /** Moves on when the channel closes, so a pending start from an older Config is dropped. */
    @Volatile private var generation = 0
    /**
     * Guards the decision to START or STOP the stream: [focused], [focusHeard], [indexChosen] and
     * [startedUnanswered] against the stream's own state. The Config's start runs on the session's
     * scheduler, the car's focus on the reader thread and the fallback on the app's: unlocked, a
     * START could be missed or sent twice. Never held while calling the listener.
     */
    private val startLock = Any()
    /** The configuration is chosen and [startIndex] holds it: a focus may start the stream. */
    private var indexChosen = false
    /** When that was, for the connection log. */
    private var configuredAtNs = 0L
    /**
     * With [startOnFocus], [assumeProjectedIfUnanswered] started the stream before the car said
     * anything: its first projected focus replaces that stream with a fresh one.
     */
    private var startedUnanswered = false
    /** When the car gave its screen (System.nanoTime), null while it hasn't; for the connection log, as the next three. */
    private var givenAtNs: Long? = null
    /** What the running stream had sent, and the car acknowledged, by then. */
    private var sentBefore = 0
    private var takenBefore = 0
    /** The phone asked for the car's own screen since. */
    @Volatile private var askedNative = false

    override fun ignoresConfig() = configured

    /**
     * A READY Config starts the stream at once. A WAIT one (or one without a status) starts it
     * only if no READY follows within [WAIT_CONFIG_START_MS]: a head unit that says "wait" and
     * never says more would otherwise never get video.
     */
    override fun onConfig(cfg: Config) {
        if (ready) return startFromConfig(generation)
        if (waitTimer) return
        waitTimer = true
        val gen = generation
        session.schedule({ startFromConfig(gen) }, WAIT_CONFIG_START_MS, TimeUnit.MILLISECONDS)
    }

    private fun startFromConfig(gen: Int) {
        synchronized(lock) {
            if (configured || gen != generation) return
            configured = true
        }
        val index = listener.chooseConfiguration(configs, configIndices).coerceIn(0, configs.size - 1)
        chosen = configs[index]
        synchronized(lock) { sentAt.clear() }
        val note = synchronized(startLock) {
            startIndex = index
            indexChosen = true
            configuredAtNs = System.nanoTime()
            // A screen handed over before the Config counts as the answer; its own screen doesn't, so it's asked again.
            focusHeard = focused
            // Several cars that got START before they gave focus took every frame, acked it, and kept
            // their own screen. With [startOnFocus], [setFocus] starts the stream once the car hands
            // over its screen, the codec config and a key frame following.
            if (!startOnFocus || (focused && !started)) { startStream(index); startNote() } else null
        }
        note?.let(listener::onNote)
        listener.onVideoStart(index, configs[index])
        earlyUiRequest?.let { earlyUiRequest = null; onUiConfigRequest(it) }
        // Ask to be shown; head units answer with a focus notification. At the data priority so
        // it follows START (when the stream starts here): the head unit must not be asked to show
        // a stream it hasn't started.
        send(MediaMsg.VIDEO_FOCUS_REQUEST, VideoFocusRequestNotification.newBuilder()
            .setMode(VideoFocusMode.VIDEO_FOCUS_PROJECTED).setReason(VideoFocusReason.UNKNOWN).build(), dataPriority)
    }

    override fun onOtherMessage(msg: AapMessage) {
        when (msg.id) {
            MediaMsg.VIDEO_FOCUS_NOTIFICATION -> {
                val n = VideoFocusNotification.parseFrom(msg.bodyBytes())
                listener.onVideoFocusMessage(n.focus, asked = false, byItself = n.unsolicited)
                setFocus(n.focus)
            }
            MediaMsg.VIDEO_FOCUS_REQUEST -> {
                // Some head units ask us to change focus; we comply and confirm.
                val r = VideoFocusRequestNotification.parseFrom(msg.bodyBytes())
                listener.onVideoFocusMessage(r.mode, asked = true)
                val projected = isProjected(r.mode)
                // Confirm the projected mode it asked for (with or without input focus).
                send(MediaMsg.VIDEO_FOCUS_NOTIFICATION, VideoFocusNotification.newBuilder()
                    .setFocus(if (projected) r.mode else VideoFocusMode.VIDEO_FOCUS_NATIVE)
                    .setUnsolicited(false).build())
                setFocus(r.mode)
            }
            MediaMsg.UPDATE_UI_CONFIG_REQUEST -> onUiConfigRequest(UpdateUiConfigRequest.parseFrom(msg.bodyBytes()))
            MediaMsg.UPDATE_UI_CONFIG_REPLY -> Unit
            else -> Unit
        }
    }

    /**
     * The head unit changes the layout at runtime (insets, margins), as [UiConfigUpdate] says.
     * Every request gets a reply with the config now in use. It goes once the projection is laid
     * out with it and a frame has followed, or [UI_REPLY_WAIT_MS] after the layout at the latest,
     * so a still screen (no new frame) doesn't hold it back.
     */
    private fun onUiConfigRequest(request: UpdateUiConfigRequest) {
        val current = chosen ?: run { earlyUiRequest = request; return }
        val ui = current.uiConfig.takeIf { current.hasUiConfig() }
        val next = UiConfigUpdate.apply(ui, request, session.headUnitAtLeast(4, 3))
        if (!request.hasUiConfig()) {
            session.log.w("video: UI config request without a config; answering with the one in use")
            return sendUiConfigReply(next)
        }
        if (request.uiConfig.hasUiTheme()) session.log.i("video: UI config update names a theme; the theme is left as it is")
        chosen = current.toBuilder().setUiConfig(next).build()
        listener.onUiConfig(next) {
            if (started && focused) {
                uiReplies.add(next)
                session.schedule({ if (uiReplies.remove(next)) sendUiConfigReply(next) }, uiReplyWaitMs, TimeUnit.MILLISECONDS)
            } else {
                sendUiConfigReply(next) // nothing on the car's screen to wait for
            }
        }
    }

    private fun sendUiConfigReply(config: UiConfig) =
        send(MediaMsg.UPDATE_UI_CONFIG_REPLY, UpdateUiConfigReply.newBuilder().setUiConfig(config).build(), dataPriority)

    /**
     * With [startOnFocus], for a car that never answered the focus request, even when asked again:
     * starts the stream as if it had handed over its screen, since it may be waiting for video
     * first. Any answer from the car, even a refusal, wins over this; and if the car's own focus
     * comes later, the stream is started afresh then. Returns whether it applied.
     */
    override fun assumeProjectedIfUnanswered(): Boolean =
        startOnFocus && setFocus(VideoFocusMode.VIDEO_FOCUS_PROJECTED, assumed = true)

    /** The car's focus, or with [assumed] the fallback's (see [assumeProjectedIfUnanswered]). Returns whether it applied. */
    private fun setFocus(mode: VideoFocusMode, assumed: Boolean = false): Boolean {
        val projected = isProjected(mode)
        val changed: Boolean
        var note: String? = null
        synchronized(startLock) {
            if (assumed && (focusHeard || !indexChosen || started)) return false
            val given = projected && !assumed && givenAtNs == null
            if (given) { givenAtNs = System.nanoTime(); askedNative = false }
            if (!projected) note = takenBackNote()
            focusHeard = true
            changed = projected != focused
            focused = projected
            if (projected) {
                // The fallback started this stream before the car said anything; now that it hands
                // over its screen, give it a START after its focus, as [startOnFocus] is there for.
                if (!assumed && startedUnanswered) {
                    session.log.i("video: the car's focus came after the fallback start; starting the stream afresh")
                    stopStream()
                }
                startedUnanswered = false
                // Some head units throw their decoder away while they show their own screen (the
                // reverse camera on LG GEN5, #109) and only build a new one on a START: if we stopped
                // the stream for a full native focus, start a fresh session now so the picture returns.
                // A focus before the Config waits for it: [startFromConfig] starts then.
                if (!started && indexChosen) {
                    startStream(startIndex)
                    startedUnanswered = assumed
                    note = startNote()
                }
                if (given) { sentBefore = streamSent; takenBefore = streamTaken }
                synchronized(lock) { needKeyFrame = true; while (pending.isNotEmpty()) pending.removeFirst().let { it.recycle(it.buf) } }
                // Resend the codec config after the (re)start, the same as at connection.
                codecConfig?.let { sendCodecConfigData(it, 0, it.size, Priority.VIDEO) }
            } else if (mode == VideoFocusMode.VIDEO_FOCUS_NATIVE) {
                // Full native: the head unit shows its own screen (reverse, "exit to car"). Stop the
                // stream so it can tear its decoder down cleanly; we re-START when projection returns.
                // A transient native (a brief overlay) keeps the stream open; we just stop feeding it.
                stopStream()
                startedUnanswered = false
            }
        }
        if (changed || projected) listener.onVideoFocus(projected)
        note?.let(listener::onNote)
        return true
    }

    /** With [startLock] held, right after the START. */
    private fun startNote(): String {
        val now = System.nanoTime()
        return VideoNotes.started(mediaSession, startIndex, configs[startIndex], (now - configuredAtNs) / 1_000_000,
            givenAtNs?.let { (now - it) / 1_000_000 }, codecConfig?.size)
    }

    /** With [startLock] held, as the car takes its screen back. */
    private fun takenBackNote(): String? = givenAtNs?.let { at ->
        givenAtNs = null
        VideoNotes.takenBack((System.nanoTime() - at) / 1_000_000, streamSent - sentBefore, streamTaken - takenBefore, askedNative)
    }

    /**
     * How the head unit takes the running stream, for the connection log: whether it acks frames tells
     * a car that takes them and shows something else from one that ignores them (#39).
     */
    override fun report(): String = "sent $streamSent, $streamAcks acks, window $maxUnacked, in flight ${unacked.get()}, " +
        "waiting $pendingFrames, dropped $droppedFrames, longest ack wait $maxAckGapMs ms, last latency $ackLatencyMs ms" +
        (if (ackless) ", no acks from the car, sending unpaced" else "") +
        (if (!started) ", stopped" else "") + if (!focused) ", no focus" else ""

    /** [report] as the session ended; the state it describes is reset then. */
    @Volatile override var closingReport: String? = null
        private set

    /** Asks the head unit to show its own UI (e.g. the driver chose "exit" on the phone). */
    override fun requestNativeFocus() {
        askedNative = true
        send(MediaMsg.VIDEO_FOCUS_REQUEST, VideoFocusRequestNotification.newBuilder()
            .setMode(VideoFocusMode.VIDEO_FOCUS_NATIVE).setReason(VideoFocusReason.LAUNCH_NATIVE).build())
    }

    override fun requestProjectedFocus() {
        send(MediaMsg.VIDEO_FOCUS_REQUEST, VideoFocusRequestNotification.newBuilder()
            .setMode(VideoFocusMode.VIDEO_FOCUS_PROJECTED).setReason(VideoFocusReason.UNKNOWN).build())
    }

    override fun sendCodecConfig(data: ByteArray, offset: Int, length: Int) {
        codecConfig = data.copyOfRange(offset, offset + length)
        if (started) sendCodecConfigData(data, offset, length, Priority.VIDEO)
    }

    /**
     * Queues an encoded frame (with 10 bytes of headroom before [offset]). [recycle] gets the
     * buffer back once it has been written or dropped.
     */
    override fun sendFrame(buf: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean, recycle: (ByteArray) -> Unit) {
        if (!started || !focused) { recycle(buf); return }
        // Outside the lock: asking the encoder for a key frame is a call to Android, and the reader
        // thread takes the lock for every ack.
        if (queueFrame(buf, offset, length, ptsUs, keyFrame, recycle)) listener.onKeyFrameNeeded()
    }

    /** Queues a frame or drops it; true when the backlog was dropped with it, so a key frame has to follow. */
    private fun queueFrame(buf: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean, recycle: (ByteArray) -> Unit): Boolean {
        synchronized(lock) {
            checkAckStall()
            if (needKeyFrame && !keyFrame) {
                droppedFrames++
                recycle(buf)
                return false
            }
            if (keyFrame) {
                // A key frame supersedes everything still waiting.
                while (pending.isNotEmpty()) { pending.removeFirst().let { it.recycle(it.buf) }; droppedFrames++ }
                needKeyFrame = false
            } else if (pending.size >= MAX_PENDING) {
                // The head unit can't keep up: drop the backlog and resync on a key frame.
                while (pending.isNotEmpty()) { pending.removeFirst().let { it.recycle(it.buf) }; droppedFrames++ }
                recycle(buf); droppedFrames++
                congestionDrops++; pendingFrames = 0
                needKeyFrame = true
                return true
            }
            pending.addLast(Pending(buf, offset, length, ptsUs, keyFrame, recycle))
            pump()
            return false
        }
    }

    /**
     * A head unit that never acks video, or stops, would freeze the picture for good: nothing is
     * sent while the window is full. After [ackStallMs] the frames flow without its acks, until one comes.
     */
    private fun checkAckStall() {
        when {
            windowOpen() -> windowFullSinceNs = 0
            windowFullSinceNs == 0L -> windowFullSinceNs = System.nanoTime()
            giveUpOnAcks(windowFullSinceNs) -> session.log.i("$name: no ack for $ackStallMs ms with $maxUnacked in flight, no longer waiting for them")
        }
    }

    override fun onAcked() {
        synchronized(lock) {
            windowFullSinceNs = 0
            // Acks are cumulative: whatever is beyond the in-flight count has been acked, and the
            // newest of those gives the latency.
            var acked = -1L
            while (sentAt.size > unacked.get()) acked = sentAt.removeFirst()
            if (acked >= 0) ackLatencyMs = (System.nanoTime() - acked) / 1_000_000
            pump()
        }
    }

    /**
     * Frames held back while the link stood still go as soon as it moves again, not with the next
     * frame: a picture that no longer changes has none. Asked under the lock, so that a frame
     * added at this very moment isn't missed.
     */
    override fun onWritten() {
        synchronized(lock) { if (pending.isNotEmpty()) pump() }
    }

    private fun pump() {
        while (pending.isNotEmpty() && windowOpen() && linkKeepsUp()) {
            val p = pending.removeFirst()
            // Layout changes applied since the last frame are confirmed behind this one. Taken before it
            // goes: one applied while it's on its way isn't in it, and waits for the next.
            val confirmed = generateSequence { uiReplies.poll() }.toList()
            val t = System.nanoTime()
            if (ackless) sentAt.clear() else sentAt.addLast(t)
            sendData(p.buf, p.offset, p.length, p.ptsUs, Priority.VIDEO) {
                sendLatencyMs = (System.nanoTime() - t) / 1_000_000
                p.recycle(p.buf)
            }
            confirmed.forEach(::sendUiConfigReply)
        }
        pendingFrames = pending.size
    }

    override fun onClosed() {
        closingReport = report()
        super.onClosed()
        synchronized(startLock) { focused = false; indexChosen = false; startedUnanswered = false; givenAtNs = null }
        configured = false; waitTimer = false; generation++
        uiReplies.clear(); earlyUiRequest = null
        synchronized(lock) { while (pending.isNotEmpty()) pending.removeFirst().let { it.recycle(it.buf) }; sentAt.clear(); pendingFrames = 0 }
    }

    companion object {
        /** About a quarter second at 30 fps: more than that and we're just adding latency. */
        const val MAX_PENDING = 8
        /** Frames handed to the link and not written yet: more only wait there, out of reach of [MAX_PENDING]'s drop. */
        const val MAX_UNWRITTEN = 4
        /** How long a WAIT Config waits for a READY one before the stream starts anyway. */
        const val WAIT_CONFIG_START_MS = 500L
        /** The longest a UI config reply waits for a frame with the new layout. */
        const val UI_REPLY_WAIT_MS = 250L

        /** Our projection is on screen, with or without input focus (native, transient native: not). */
        private fun isProjected(mode: VideoFocusMode) =
            mode == VideoFocusMode.VIDEO_FOCUS_PROJECTED || mode == VideoFocusMode.VIDEO_FOCUS_PROJECTED_NO_INPUT_FOCUS
    }
}

/** One of the head unit's audio outputs: media, guidance (navigation voice), system sounds, telephony. */
class AudioChannel(
    service: Service,
    private val listener: CarSpeakerListener? = null,
    /** Allow drop overflow mode on this head unit (see [dropsOverflow]); off by default. */
    private val allowDropOverflow: Boolean = false,
) :
    MediaSinkChannel(service, "audio:${service.mediaSinkService.audioType}", MediaCodecType.MEDIA_CODEC_AUDIO_PCM), CarSpeaker {

    val streamType: AudioStreamType = service.mediaSinkService.audioType
    override val stream: SoundStream = streamType.toSoundStream()
    override val dataPriority = Priority.AUDIO
    override val maxUnwritten get() = MAX_UNWRITTEN
    override val dropsOverflow: Boolean get() = allowDropOverflow && session.headUnitAtLeast(5, 0)
    override fun startMediaOptions() = StartMediaOptions.audio(streamType, session.headUnitVersion?.first ?: 0)
    /** Underflows the car reported on this stream (0x800B). */
    @Volatile override var underflows = 0
        private set

    override fun onOtherMessage(msg: AapMessage) {
        if (msg.id != MediaMsg.AUDIO_UNDERFLOW_NOTIFICATION) return
        // Body (session id) is optional in practice: some head units send it empty.
        underflows++
        listener?.onUnderflow(this)
    }
    /** The configuration this stream plays, the one its START announces (see [chooseConfig]). */
    val config: AudioConfiguration?
        get() = service.mediaSinkService.audioConfigsList.getOrNull(configIndex)
    override val format: SoundFormat? get() = config?.toSoundFormat()
    override val idleMs: Long? get() = stoppedAtNs?.let { (System.nanoTime() - it) / 1_000_000 }

    private val configIndex: Int
        get() = chooseConfig(streamType, service.mediaSinkService.audioConfigsList, configIndices, session.headUnitAtLeast(1, 6))
    @Volatile override var droppedChunks = 0L
        private set

    override fun onConfig(cfg: Config) {
        if (ready && config != null) listener?.onReady(this)
    }

    override fun startPlayback() {
        if (ready && !started) startStream(configIndex)
    }

    override fun stopPlayback() = stopStream()

    override val hasRoom: Boolean get() = started && linkKeepsUp() && (ackless || unacked.get() < maxUnacked + SLACK)

    override fun sendPcm(buf: ByteArray, offset: Int, length: Int, timestampUs: Long): Boolean {
        if (!started) return false
        if (!linkKeepsUp()) { droppedChunks++; return false }
        if (!ackless && unacked.get() >= maxUnacked + SLACK) { droppedChunks++; noteAttempt(); return false }
        sendData(buf, offset, length, timestampUs, Priority.AUDIO)
        return true
    }

    companion object {
        /** Head units ack audio in bursts; allow a little beyond the window before dropping. */
        const val SLACK = 4
        /**
         * Chunks handed to the link and not written yet, over a second of sound: a stream's start
         * (silence, then all that waited for the car's focus) goes out in one burst below it.
         */
        const val MAX_UNWRITTEN = 40

        /**
         * The audio configuration played on a stream: the head unit's preferred one when its
         * Config names one in the list. Otherwise by format from the list: 48 kHz stereo for
         * media; for the others 48 kHz mono on head units 1.6 and later, falling back to 16 kHz
         * mono (16 kHz mono before 1.6); the first when none of these is listed. Returns an index
         * into [configs].
         */
        internal fun chooseConfig(type: AudioStreamType, configs: List<AudioConfiguration>, preferred: List<Int>, headUnitAtLeast16: Boolean): Int {
            preferred.firstOrNull()?.takeIf { it in configs.indices }?.let { return it }
            fun find(rate: Int, stereo: Boolean) = configs.indexOfFirst { it.samplingRate == rate && (it.numberOfChannels == 2) == stereo }
            val wanted = when {
                type == AudioStreamType.AUDIO_STREAM_MEDIA -> find(48_000, stereo = true)
                headUnitAtLeast16 -> find(48_000, stereo = false).takeIf { it >= 0 } ?: find(16_000, stereo = false)
                else -> find(16_000, stereo = false)
            }
            return wanted.takeIf { it >= 0 } ?: 0
        }
    }
}

/** The car's microphone (a media source on the head unit). */
class MicrophoneChannel(
    service: Service,
    private val listener: CarMicListener,
    /** Send SETUP when the channel opens; a head unit can be told not to get it (vehicles.json micSetup). */
    private val sendSetup: Boolean = true,
) : ServiceChannel(service, "mic"), CarMic {

    override val format: SoundFormat? = service.mediaSourceService.audioConfig.toSoundFormat()
    @Volatile override var open = false
        private set
    /** We asked for the mic and haven't closed it since: a late answer must not reopen it. */
    @Volatile private var requested = false
    /** The car hasn't said yes or no to [requested] yet. */
    @Volatile private var awaitingAnswer = false
    private var sessionId = 0

    override fun onOpened() {
        if (sendSetup) send(MediaMsg.SETUP, Setup.newBuilder().setType(MediaCodecType.MEDIA_CODEC_AUDIO_PCM).build())
    }

    override fun openMic() {
        awaitingAnswer = true
        requested = true
        send(MediaMsg.MICROPHONE_REQUEST, MicrophoneRequest.newBuilder().setOpen(true)
            .setAncEnabled(false).setEcEnabled(false).setMaxUnacked(2).build())
    }

    override fun closeMic() {
        requested = false
        open = false
        send(MediaMsg.MICROPHONE_REQUEST, MicrophoneRequest.newBuilder().setOpen(false).build())
    }

    override fun onMessage(msg: AapMessage) {
        when (msg.id) {
            MediaMsg.MICROPHONE_RESPONSE -> {
                // An answer to a request since closed (or to the close itself) changes nothing.
                if (!requested) return
                awaitingAnswer = false
                val r = MicrophoneResponse.parseFrom(msg.bodyBytes())
                open = r.status == 0
                sessionId = r.sessionId
                listener.onMicOpened(open)
            }
            MediaMsg.DATA -> {
                if (msg.bodyLength < 8) return
                var ts = 0L
                for (i in 0 until 8) ts = (ts shl 8) or (msg.body[msg.bodyOffset + i].toLong() and 0xff)
                session.send(id, MediaMsg.ACK, Ack.newBuilder().setSessionId(sessionId).setAck(1).build(), priority = Priority.AUDIO)
                // A head unit that starts sending without an answer: the sound is its yes.
                if (requested && awaitingAnswer) {
                    awaitingAnswer = false
                    open = true
                    listener.onMicOpened(true)
                }
                if (open) listener.onMicData(msg.body, msg.bodyOffset + 8, msg.bodyLength - 8, ts)
            }
            MediaMsg.CONFIG, MediaMsg.CODEC_CONFIG -> Unit
        }
    }

    override fun onClosed() {
        open = false
        requested = false
    }
}
