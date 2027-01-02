package net.prototux.aare.aap

import net.prototux.aare.link.UntrustedCar
import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.AudioFocusRequestOuterClass.AudioFocusRequest
import aap_protobuf.service.control.message.AudioFocusRequestTypeOuterClass.AudioFocusRequestType
import aap_protobuf.service.control.message.AuthResponseOuterClass.AuthResponse
import aap_protobuf.service.control.message.ByeByeReasonOuterClass.ByeByeReason
import aap_protobuf.service.control.message.ByeByeRequestOuterClass.ByeByeRequest
import aap_protobuf.service.control.message.ByeByeResponseOuterClass.ByeByeResponse
import aap_protobuf.service.control.message.ChannelOpenRequestOuterClass.ChannelOpenRequest
import aap_protobuf.service.control.message.ChannelOpenResponseOuterClass.ChannelOpenResponse
import aap_protobuf.service.control.message.NavFocusNotificationOuterClass.NavFocusNotification
import aap_protobuf.service.control.message.NavFocusRequestNotificationOuterClass.NavFocusRequestNotification
import aap_protobuf.service.control.message.NavFocusTypeOuterClass.NavFocusType
import aap_protobuf.service.control.message.PingRequestOuterClass.PingRequest
import aap_protobuf.service.control.message.PingResponseOuterClass.PingResponse
import aap_protobuf.service.control.message.ServiceDiscoveryRequestOuterClass.ServiceDiscoveryRequest
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.control.message.ServiceDiscoveryUpdateOuterClass.ServiceDiscoveryUpdate
import aap_protobuf.service.control.message.VoiceSessionNotificationOuterClass.VoiceSessionNotification
import aap_protobuf.shared.MessageStatusOuterClass.MessageStatus
import com.google.protobuf.CodedInputStream
import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.MessageLite
import java.io.IOException
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

/** The phone's TLS identity. */
class PhoneIdentity(val certificate: X509Certificate, val privateKey: PrivateKey, val chain: List<X509Certificate> = emptyList())

/** What the phone tells the head unit about itself in the service discovery request. */
class PhoneDescription(
    val deviceName: String,
    val label: String,
    val smallIcon: ByteArray? = null,
    val mediumIcon: ByteArray? = null,
    val largeIcon: ByteArray? = null,
    /** Stable per-install id, so head units remember this phone. */
    val instanceId: String? = null,
)

class SessionOptions(
    /**
     * Whether the phone originates pings. The official phone only does on wireless links; on USB
     * it just answers the head unit's.
     */
    val sendPings: Boolean = true,
    /** The head unit certificates the user trusts; null accepts any certificate. */
    val pins: PinStore? = null,
    /** Identifies the head unit in [pins] (Bluetooth address, USB accessory); required with [pins]. */
    val peerKey: String? = null,
    /** Trust the first certificate of a head unit with nothing trusted yet (Bluetooth-bonded ones). */
    val trustOnFirstUse: Boolean = false,
    /** Clock for ping timestamps, in nanoseconds (elapsedRealtimeNanos). */
    val clockNanos: () -> Long = System::nanoTime,
    /**
     * Answer the version request with the head unit's own version instead of AapSession.versionReply. Some
     * aftermarket wireless adapters relay the phone's answer to the car and stall unless it
     * matches what they asked for.
     */
    val echoHeadUnitVersion: Boolean = false,
    /** How long the head unit has to send its version request before the session gives up. */
    val versionRequestTimeoutMs: Long = VERSION_REQUEST_TIMEOUT_MS,
    /**
     * After a support check ([SupportCheck]) the link stays open, and the head unit may start over on it. For USB, where
     * it may do that and nothing would tell the phone. A wireless link ends, or it would be in the way of the next one.
     */
    val staysAfterSupportCheck: Boolean = false,
    /** The head unit's last session was only such a check: it may take any time to start this one. */
    val afterSupportCheck: Boolean = false,
) {
    init {
        require(pins == null || peerKey != null) { "peerKey is required with pins" }
    }

    companion object {
        const val VERSION_REQUEST_TIMEOUT_MS = 15_000L
        /**
         * Over USB some head units open the accessory long before they talk on it (a Mazda 6 took
         * up to 25 s). Waiting costs little there: unplugging ends the read of a link that was up, and
         * a head unit that attaches again replaces the silent session.
         */
        const val USB_VERSION_REQUEST_TIMEOUT_MS = 45_000L
    }
}

/**
 * What the head unit asks of the phone's UI chrome, from the session_configuration bits of its
 * service discovery response.
 */
class UiChrome(val bits: Int) {
    /** The car shows its own clock: the phone's projected UI shouldn't. */
    val hideClock get() = bits and 1 != 0
    val hidePhoneSignal get() = bits and 2 != 0
    val hideBatteryLevel get() = bits and 4 != 0
    /** The car may keep playing its own media during a voice session. */
    val nativeMediaDuringVoice get() = bits and 8 != 0

    override fun toString() = listOfNotNull("hide clock".takeIf { hideClock }, "hide phone signal".takeIf { hidePhoneSignal },
        "hide battery level".takeIf { hideBatteryLevel }, "native media during voice".takeIf { nativeMediaDuringVoice })
        .joinToString().ifEmpty { "none" }
}

/** Minimal logging hook so the protocol module has no Android dependency. */
interface AapLog {
    fun d(msg: String) {}
    fun i(msg: String)
    fun w(msg: String, t: Throwable? = null)
    fun e(msg: String, t: Throwable? = null)

    object Stdout : AapLog {
        override fun d(msg: String) = println("D/aap: $msg")
        override fun i(msg: String) = println("I/aap: $msg")
        override fun w(msg: String, t: Throwable?) { println("W/aap: $msg"); t?.printStackTrace(System.out) }
        override fun e(msg: String, t: Throwable?) { println("E/aap: $msg"); t?.printStackTrace(System.out) }
    }
}

/** Send priorities: lower goes first. Control traffic must never wait behind video. */
object Priority {
    const val CONTROL = 0
    const val INPUT = 1
    const val AUDIO = 2
    const val VIDEO = 3
}

/**
 * One AAP connection, phone side.
 *
 * Threads: a reader dispatches incoming messages in order (handlers must not block); a writer
 * drains a priority queue and does all TLS sealing in send order; a small scheduler runs pings and
 * the watchdog. Any I/O or protocol error ends the session exactly once via [Callbacks.onClosed].
 */
class AapSession(
    private val transport: Transport,
    private val identity: PhoneIdentity,
    private val phone: PhoneDescription,
    private val callbacks: Callbacks,
    internal val log: AapLog = AapLog.Stdout,
    private val options: SessionOptions = SessionOptions(),
) {
    interface Callbacks {
        /**
         * The head unit listed its services. Return the channels to open; each is opened in turn
         * and receives [ServiceChannel.onOpened] when the head unit accepts it.
         */
        fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse): List<ServiceChannel>

        /** The head unit only wanted to know whether the phone can project, and is told so ([SupportCheck]), instead of [onServiceDiscovery]. */
        fun onSupportCheck(session: AapSession) {}

        /** Something a report about this car needs, whether or not the protocol is logged. */
        fun onNote(session: AapSession, line: String) {}

        /** The session is up: every requested channel has been answered. */
        fun onRunning(session: AapSession) {}

        fun onAudioFocus(session: AapSession, notification: AudioFocusNotification) {}
        fun onNavFocus(session: AapSession, notification: NavFocusNotification) {}

        /** The car says whether it can take calls (head unit to phone, control message 24). */
        fun onCallAvailability(session: AapSession, available: Boolean) {}

        /** Called once, from any thread. [error] is null for an orderly bye-bye. */
        fun onClosed(session: AapSession, reason: String, error: Throwable?)
    }

    enum class State { VERSION, HANDSHAKE, AUTH, DISCOVERY, OPENING, RUNNING, CLOSED }

    @Volatile var state = State.VERSION
        private set
    /** The state the session was in when it closed. */
    @Volatile var closedDuring = State.VERSION
        private set
    /**
     * The head unit refused the phone certificate: it reported an authentication failure, ended
     * the TLS handshake it had started, or hung up during it. Null if it didn't, and for timeouts
     * before TLS began.
     */
    @Volatile var certificateRefusal: CertificateRefusal? = null
        private set
    /** A read or a write on the link failed: nothing reaches the head unit on it any more. */
    @Volatile var linkLost = false
        private set
    /**
     * All the head unit did so far was check whether the phone can project ([SupportCheck]). Until it connects for real
     * the session waits without a limit, and its end is no failure.
     */
    @Volatile var onlyChecked = options.afterSupportCheck
        private set
    /** Counts the support checks, as each takes the session back to its start: the timers of the time before don't count then. */
    @Volatile private var checks = 0
    /** When the last one was (reader thread only). */
    private var checkedMs = 0L
    @Volatile private var tlsStarted = false
    @Volatile var discovery: ServiceDiscoveryResponse? = null
        private set
    /** The head unit's UI chrome wishes, once discovery is done. */
    val uiChrome: UiChrome? get() = discovery?.let { UiChrome(it.sessionConfiguration) }
    @Volatile var headUnitVersion: Pair<Int, Int>? = null
        private set

    @Volatile private var cryptor = newCryptor()

    private fun newCryptor() = Cryptor(identity.certificate, identity.privateKey, identity.chain,
        pins = options.pins, peerKey = options.peerKey, trustOnFirstUse = options.trustOnFirstUse)

    /** Set when the session ended because the head unit's certificate is not trusted (yet). */
    val pinRefusal: UntrustedCar? get() = cryptor.pinRefusal
    /** The phone refused the head unit: [pinRefusal], or it presented no certificate at all. */
    val refusedHeadUnit: Boolean get() = cryptor.peerRefused

    @Volatile private var tlsUp = false
    private val reader = FrameReader(transport.input, log) { if (tlsUp) cryptor else null }
    /** Only on wireless: that is where the phone pings, and where a send buffer lies in between. */
    private val pace = if (options.sendPings) LinkPace() else null
    private val writer = FrameWriter(transport.output, pace) { if (tlsUp) cryptor else null }

    private val queue = PriorityBlockingQueue<Outgoing>()
    private val seq = AtomicLong()
    private val closed = AtomicBoolean(false)
    private val runningEntered = AtomicBoolean(false)
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "aap-timer").apply { isDaemon = true }
    }
    private val channels = java.util.concurrent.ConcurrentHashMap<Int, ServiceChannel>()
    private var pendingOpens = 0
    /** Channels whose open request awaits its response. */
    private val awaitingOpen = concurrentSet<Int>()
    /** Channels opened only once the sensor channel has been answered (see [sensorChannelFirst]). */
    private val deferredOpens = AtomicReference<List<ServiceChannel>?>(null)
    /** Channels the head unit refused or closed: their data is dropped (reader thread only). */
    private val shutChannels = HashSet<Int>()
    /** Channels that sent data before their open was answered, logged once each (reader thread only). */
    private val earlyData = HashSet<Int>()

    /**
     * Open the sensor channel first and the others once the head unit has answered it (or after
     * [DEFERRED_OPEN_MS]), instead of all at once. For head units that need it (vehicles.json);
     * set it from [Callbacks.onServiceDiscovery].
     */
    @Volatile var sensorChannelFirst = false
    /** The phone said bye-bye: only then is a bye-bye response expected. */
    @Volatile private var byeByeSent = false
    /** Why the phone gave up on a link that still works ([giveUp]), while its goodbye is on the way. */
    private val gaveUp = AtomicReference<GaveUp?>(null)
    /**
     * Set once the head unit said bye-bye: it may hang up before our response is written, and
     * that EOF or broken pipe is then the orderly end it announced, not a failure.
     */
    @Volatile private var headUnitByeBye: String? = null
    /** The head unit said bye-bye, whatever became of the session then. */
    @Volatile var headUnitSaidGoodbye = false
        private set
    /** Why, if it gave a reason this build knows. */
    @Volatile var headUnitGoodbyeReason: ByeByeReason? = null
        private set

    @Volatile private var lastInboundMs = now()
    // How the link looked when it failed, for the log (#182: USB links dropping with EIO).
    @Volatile private var lastOutboundMs = now()
    @Volatile private var writingSinceMs = -1L
    @Volatile private var slowestWriteMs = 0L
    /** The car's pings: when the last one came (-1: none yet) and the longest one waited until its answer was written. */
    @Volatile private var carPingMs = -1L
    @Volatile private var slowestPongMs = 0L
    /**
     * Silence that means the link is dead. Only applied once the head unit has shown it takes part
     * in keep-alives (some never answer the phone's pings); USB unplugs are caught by I/O errors.
     * Generous because some Wi-Fi head units go off channel for 20 s while scanning.
     *
     * Missing pings alone are usually recorded, with a 10 s read timeout on the socket; AARE's
     * transports have none, so without this a Wi-Fi link that silently died would hang the session.
     */
    @Volatile private var deadAfterMs = 20_000L
    @Volatile private var pingEvidence = false
    /** Timestamps of the phone's pings not answered yet, oldest first (guarded by itself). */
    private val pingsInFlight = ArrayDeque<Long>()
    /** The head unit answered one of the phone's pings: only then are unanswered pings capped. */
    @Volatile private var pingAnswered = false
    /** The phone's ping period: the head unit's ping configuration if it gives one. */
    @Volatile private var pingIntervalMs = DEFAULT_PING_INTERVAL_MS

    /** Round trip of the last ping, for diagnostics. */
    @Volatile var lastRttMs = -1L
        private set

    private class GaveUp(val reason: String, val error: Throwable?)

    private class Outgoing(
        val priority: Int, val seq: Long, val channel: Int, val control: Boolean, val encrypted: Boolean,
        val plain: ByteArray, val length: Int, val onSent: (() -> Unit)?,
    ) : Comparable<Outgoing> {
        override fun compareTo(other: Outgoing): Int =
            if (priority != other.priority) priority.compareTo(other.priority) else seq.compareTo(other.seq)
    }

    fun start() {
        Thread(::readLoop, "aap-reader").apply { isDaemon = true; priority = Thread.MAX_PRIORITY - 1 }.start()
        Thread(::writeLoop, "aap-writer").apply { isDaemon = true; priority = Thread.MAX_PRIORITY - 1 }.start()
        // The head unit opens with a version request; if nothing comes at all, give up.
        if (!onlyChecked) ifStuckIn(State.VERSION, options.versionRequestTimeoutMs) { fail("no version request from head unit", null) }
        log.i("session started on ${transport.name}")
    }

    /**
     * Ends the session politely: bye-bye, then close when the head unit answers or after a short
     * grace period. The bye-bye goes out whatever the state once the version
     * exchange is done, in the clear while TLS isn't up yet.
     */
    fun stop(reason: ByeByeReason = ByeByeReason.USER_SELECTION) {
        if (closed.get()) return
        if (state == State.VERSION) {
            close("stopped by phone", null)
            return
        }
        byeByeSent = true
        val bye = ByeByeRequest.newBuilder().setReason(reason).build()
        if (tlsUp) sendControl(ControlMsg.BYEBYE_REQUEST, bye)
        else sendRaw(0, AapMessage.plaintext(ControlMsg.BYEBYE_REQUEST, bye.toByteArray()), encrypted = false)
        schedule({ close("stopped by phone", null) }, BYEBYE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }

    /** Ends a wireless session because the user turned wireless projection off on the phone. */
    fun stopWirelessDisabled() = stop(wirelessDisabledReason(headUnitVersion))

    // ------------------------------------------------------------------ sending

    /** Queues a message. [plain] must hold the 2-byte id followed by the body. */
    fun sendRaw(channel: Int, plain: ByteArray, length: Int = plain.size, control: Boolean = false,
                encrypted: Boolean = true, priority: Int = Priority.CONTROL, onSent: (() -> Unit)? = null) {
        if (closed.get()) return
        if (!control && length >= 2) trace("tx", channel, ((plain[0].toInt() and 0xff) shl 8) or (plain[1].toInt() and 0xff))
        queue.offer(Outgoing(priority, seq.incrementAndGet(), channel, control, encrypted, plain, length, onSent))
    }

    /** The last messages [trace] showed as sent, for a head unit's "unexpected message" answer. */
    private val recentlySent = ArrayDeque<String>()

    /** Logs a message the verbose log keeps ([ProtocolTrace]): "tx video START", "rx AUDIO_FOCUS_NOTIFICATION"… */
    private fun trace(direction: String, channel: Int, id: Int) {
        val channelName = if (channel == 0) null else channels[channel]?.name ?: return
        if (!ProtocolTrace.shown(channelName, id)) return
        val what = (channelName?.let { "$it " } ?: "") + ProtocolTrace.name(channelName, id)
        if (direction == "tx") synchronized(recentlySent) {
            recentlySent.addLast(what)
            if (recentlySent.size > 4) recentlySent.removeFirst()
        }
        log.d("$direction $what")
    }

    fun send(channel: Int, id: Int, body: MessageLite, control: Boolean = false, priority: Int = Priority.CONTROL) {
        val size = body.serializedSize
        val plain = ByteArray(2 + size)
        plain[0] = (id shr 8).toByte(); plain[1] = id.toByte()
        val out = com.google.protobuf.CodedOutputStream.newInstance(plain, 2, size)
        body.writeTo(out)
        out.checkNoSpaceLeft()
        sendRaw(channel, plain, control = control, encrypted = true, priority = priority)
    }

    fun sendControl(id: Int, body: MessageLite) = send(0, id, body)

    /**
     * Asks the head unit for audio focus. A change that follows a stream's STOP goes at
     * [Priority.AUDIO], so it can't overtake that STOP or the data still queued before it.
     */
    fun requestAudioFocus(type: AudioFocusRequestType, priority: Int = Priority.CONTROL) =
        send(0, ControlMsg.AUDIO_FOCUS_REQUEST, AudioFocusRequest.newBuilder().setAudioFocusType(type).build(), priority = priority)

    fun requestNavFocus(type: NavFocusType) =
        sendControl(ControlMsg.NAV_FOCUS_REQUEST, NavFocusRequestNotification.newBuilder().setFocusType(type).build())

    fun voiceSession(active: Boolean) = sendControl(
        ControlMsg.VOICE_SESSION_NOTIFICATION,
        VoiceSessionNotification.newBuilder().setStatus(
            if (active) aap_protobuf.service.control.message.VoiceSessionStatusOuterClass.VoiceSessionStatus.VOICE_SESSION_START
            else aap_protobuf.service.control.message.VoiceSessionStatusOuterClass.VoiceSessionStatus.VOICE_SESSION_END,
        ).build(),
    )

    // ------------------------------------------------------------------ loops

    private fun writeLoop() {
        try {
            while (!closed.get()) {
                val m = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                val started = now()
                writingSinceMs = started
                // Never downgrade: a message flagged encrypted while TLS is down throws (ends the session).
                writer.write(m.channel, m.control, m.encrypted, m.plain, m.length)
                val done = now()
                writingSinceMs = -1L
                lastOutboundMs = done
                if (done - started > slowestWriteMs) slowestWriteMs = done - started
                m.onSent?.invoke()
            }
        } catch (e: Throwable) {
            noteLinkError(e)
            fail("write failed", e)
        }
    }

    private fun readLoop() {
        try {
            while (!closed.get()) {
                val msg = reader.read()
                lastInboundMs = now()
                dispatch(msg)
            }
        } catch (e: FramingException) {
            onFramingError(e)
        } catch (e: Throwable) {
            noteLinkError(e)
            fail(if (closed.get()) "closed" else "read failed", e)
        }
    }

    /** Sets [linkLost], but not for the error that the phone's own close causes. */
    private fun noteLinkError(e: Throwable) {
        if (!closed.get() && isLinkError(e)) linkLost = true
    }

    /**
     * Tell the head unit its framing broke (FRAMING_ERROR, in the clear on
     * the control channel, whether TLS is up or not) before hanging up. The write gets a short
     * grace in case the writer is stuck.
     */
    private fun onFramingError(e: FramingException) {
        if (closed.get()) return
        sendRaw(0, AapMessage.plaintext(ControlMsg.FRAMING_ERROR, ByteArray(0)), encrypted = false,
            onSent = { fail("framing error", e) })
        schedule({ fail("framing error", e) }, 200, TimeUnit.MILLISECONDS)
    }

    private fun dispatch(msg: AapMessage) {
        gaveUp.get()?.let { over ->
            // Too late for anything but the answer to the goodbye.
            if (msg.channel == 0 && !msg.control && msg.id == ControlMsg.BYEBYE_RESPONSE) fail(over.reason, over.error)
            return
        }
        if (onlyChecked && tlsUp) {
            if (!SupportCheck.startsOver(msg)) return afterSupportCheck(msg)
            startOver()
        }
        // Once TLS is up the head unit has no legitimate reason to send anything in the clear; drop it, don't end the session.
        if (tlsUp && !msg.encrypted) {
            if (!acceptsPlaintextDiscovery(msg, state)) {
                log.w("dropping plaintext frame after TLS is up: $msg")
                return
            }
            log.w("head unit sent its service discovery response in the clear, taking it")
        }
        if (msg.channel == 0 && !msg.control) {
            try {
                handleControl(msg)
            } catch (e: InvalidProtocolBufferException) {
                // A control message that doesn't parse is dropped, not fatal.
                log.w("dropping malformed control message $msg", e)
            }
            return
        }
        val ch = channels[msg.channel]
        if (ch == null) {
            log.w("message for unknown channel: $msg")
            return
        }
        if (msg.control) {
            // Channel-control messages on a service channel: channel open response, ping on old units.
            when (msg.id) {
                ControlMsg.CHANNEL_OPEN_RESPONSE -> onChannelOpenResponse(ch, msg)
                ControlMsg.CHANNEL_CLOSE_NOTIFICATION -> {
                    log.w("the car closed channel ${ch.id} (${ch.name})")
                    ch.opened = false
                    shutChannels.add(ch.id)
                    runHandler(ch) { ch.onClosed() }
                }
                else -> log.w("unexpected control message on channel ${ch.id}: $msg")
            }
            return
        }
        trace("rx", msg.channel, msg.id)
        if (!ch.opened) {
            // A refused or closed channel has nothing to say. One whose open isn't answered yet is
            // taken as open: some head units start talking before they answer.
            if (ch.id in shutChannels) {
                if (earlyData.add(ch.id)) log.w("dropping data on refused or closed channel ${ch.id} (${ch.name}): $msg")
                return
            }
            if (earlyData.add(ch.id)) log.w("data on channel ${ch.id} (${ch.name}) before its open was answered, delivering it: $msg")
        }
        runHandler(ch) { ch.onMessage(msg) }
    }

    private fun onChannelOpenResponse(ch: ServiceChannel, msg: AapMessage) {
        if (ch.id !in awaitingOpen) {
            // A duplicate, or one never asked for: it must not count towards RUNNING again.
            log.w("ignoring unexpected channel open response on channel ${ch.id} (${ch.name})")
            return
        }
        val body = msg.bodyBytes()
        val accepted = try {
            openAccepted(body)
        } catch (e: InvalidProtocolBufferException) {
            log.w("dropping malformed channel open response on channel ${ch.id} (${ch.name})", e)
            return
        }
        awaitingOpen.remove(ch.id)
        if (accepted) {
            if (unknownOpenStatus(body)) log.w("channel ${ch.id} (${ch.name}): open response with a status this build doesn't know, opening it")
            ch.opened = true
            log.i("channel ${ch.id} (${ch.name}) open")
            runHandler(ch) { ch.onOpened() }
        } else {
            shutChannels.add(ch.id)
            log.w("head unit refused channel ${ch.id} (${ch.name}): ${ChannelOpenResponse.parseFrom(body).status}")
        }
        if (ch.service.hasSensorSourceService()) openDeferred()
        if (--pendingOpens <= 0 && state == State.OPENING) enterRunning()
    }

    private inline fun runHandler(ch: ServiceChannel, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // A broken handler must not take the whole car connection down.
            log.e("channel ${ch.id} (${ch.name}) handler failed", e)
        }
    }

    // ------------------------------------------------------------------ control channel

    private fun handleControl(msg: AapMessage) {
        trace("rx", 0, msg.id)
        if (msg.id == ControlMsg.BYEBYE_REQUEST) {
            // Noted before the check below: one that comes too early fails the session, and is still a goodbye.
            headUnitGoodbyeReason = runCatching { ByeByeRequest.parseFrom(msg.bodyBytes()).reason }.getOrNull()
            headUnitSaidGoodbye = true
        }
        // Until service discovery only the version and TLS handshake messages make sense.
        if (state.ordinal < State.DISCOVERY.ordinal &&
            msg.id != ControlMsg.VERSION_REQUEST && msg.id != ControlMsg.ENCAPSULATED_SSL &&
            msg.id != ControlMsg.AUTH_COMPLETE
        ) {
            fail("unexpected control message in state $state: $msg", null)
            return
        }
        when (msg.id) {
            ControlMsg.VERSION_REQUEST -> onVersionRequest(msg)
            ControlMsg.ENCAPSULATED_SSL -> onHandshakeBytes(msg.bodyBytes())
            ControlMsg.AUTH_COMPLETE -> onAuthComplete(msg)
            ControlMsg.SERVICE_DISCOVERY_RESPONSE -> onServiceDiscovery(msg)
            ControlMsg.PING_REQUEST -> {
                pingEvidence = true
                val req = PingRequest.parseFrom(msg.bodyBytes())
                val asked = now()
                carPingMs = asked
                sendRaw(0, AapMessage.plaintext(ControlMsg.PING_RESPONSE, PingResponse.newBuilder().setTimestamp(req.timestamp).build().toByteArray())) {
                    slowestPongMs = maxOf(slowestPongMs, now() - asked)
                }
            }
            ControlMsg.PING_RESPONSE -> {
                pingEvidence = true
                onPingResponse(PingResponse.parseFrom(msg.bodyBytes()).timestamp)
            }
            ControlMsg.AUDIO_FOCUS_NOTIFICATION -> {
                val n = AudioFocusNotification.parseFrom(msg.bodyBytes())
                log.i("audio focus: ${n.focusState} unsolicited=${n.unsolicited}")
                callbacks.onAudioFocus(this, n)
            }
            ControlMsg.CALL_AVAILABILITY_STATUS -> {
                // The car tells whether it can take calls (its hands-free link is up).
                val available = aap_protobuf.service.control.message.CallAvailabilityStatusOuterClass.CallAvailabilityStatus
                    .parseFrom(msg.bodyBytes()).callAvailable
                log.i("car call availability: $available")
                callbacks.onCallAvailability(this, available)
            }
            ControlMsg.NAV_FOCUS_NOTIFICATION -> {
                val n = NavFocusNotification.parseFrom(msg.bodyBytes())
                log.i("nav focus: ${n.focusType}")
                callbacks.onNavFocus(this, n)
            }
            ControlMsg.BYEBYE_REQUEST -> {
                val reason = headUnitGoodbyeReason
                log.i("head unit says bye-bye: $reason")
                val why = "head unit ended the session ($reason)"
                headUnitByeBye = why
                sendRaw(0, AapMessage.plaintext(ControlMsg.BYEBYE_RESPONSE, ByeByeResponse.getDefaultInstance().toByteArray()),
                    onSent = { close(why, null) })
            }
            ControlMsg.BYEBYE_RESPONSE -> {
                // One the phone didn't ask for still ends the session cleanly, as the head unit means it to.
                if (!byeByeSent) log.w("bye-bye response without a bye-bye request")
                close("session ended", null)
            }
            ControlMsg.SERVICE_DISCOVERY_UPDATE -> onServiceUpdate(ServiceDiscoveryUpdate.parseFrom(msg.bodyBytes()))
            ControlMsg.CHANNEL_OPEN_RESPONSE -> log.w("channel open response on control channel")
            // It doesn't say which: the last ones sent are the suspects (#100: a protocol 1.3 unit).
            ControlMsg.UNEXPECTED_MESSAGE -> log.w("head unit refused a message (unexpected message, protocol " +
                "${headUnitVersion?.let { (major, minor) -> "$major.$minor" } ?: "unknown"}); last sent: " +
                synchronized(recentlySent) { recentlySent.joinToString() }.ifEmpty { "nothing logged" })
            else -> log.d("unhandled control message $msg")
        }
    }

    private fun onVersionRequest(msg: AapMessage) {
        if (state != State.VERSION) {
            fail("version request in state $state", null)
            return
        }
        val b = msg.body
        val o = msg.bodyOffset
        val major = if (msg.bodyLength >= 2) ((b[o].toInt() and 0xff) shl 8) or (b[o + 1].toInt() and 0xff) else 1
        val minor = if (msg.bodyLength >= 4) ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff) else 0
        headUnitVersion = major to minor
        // 1.7 to anything up to 1.7, 6.2 to anything newer (even above
        // 6.2), or the head unit's own with echoHeadUnitVersion. Status is always success; feature
        // gating follows the head unit's own version.
        val (replyMajor, replyMinor) = versionAnswer(major, minor, options.echoHeadUnitVersion)
        log.i("head unit protocol $major.$minor, answering $replyMajor.$replyMinor")
        val body = byteArrayOf(
            (replyMajor shr 8).toByte(), replyMajor.toByte(),
            (replyMinor shr 8).toByte(), replyMinor.toByte(),
            0, 0, // STATUS_SUCCESS
        )
        sendRaw(0, AapMessage.plaintext(ControlMsg.VERSION_RESPONSE, body), encrypted = false)
        enterHandshake()
    }

    /** Starts the TLS handshake, with its own timeout whichever way the head unit got here. */
    private fun enterHandshake() {
        state = State.HANDSHAKE
        onlyChecked = false
        cryptor.beginHandshake()
        ifStuckIn(State.HANDSHAKE, 15_000) { fail("TLS handshake did not complete (head unit rejected our certificate?)", null) }
    }

    private fun onHandshakeBytes(bytes: ByteArray) {
        if (state != State.HANDSHAKE) {
            log.w("TLS bytes in state $state")
            if (state.ordinal > State.HANDSHAKE.ordinal) return
            enterHandshake()
        }
        tlsStarted = true
        val out = cryptor.handshake(bytes)
        log.d("TLS: got ${bytes.size} bytes, sending ${out.size}, done=${cryptor.handshakeDone}")
        if (out.isNotEmpty()) sendRaw(0, AapMessage.plaintext(ControlMsg.ENCAPSULATED_SSL, out), encrypted = false)
        if (cryptor.handshakeDone) {
            state = State.AUTH
            log.i("TLS up: ${cryptor.protocol} ${cryptor.cipherSuite}; head unit cert: " +
                (cryptor.peerCertificates.firstOrNull()?.subjectX500Principal?.name ?: "none"))
            // A head unit that goes silent after TLS (no AUTH_COMPLETE) would otherwise hang the
            // reader forever: the version/handshake timers don't cover the AUTH state.
            ifStuckIn(State.AUTH, 10_000) { fail("no AUTH_COMPLETE after the TLS handshake", null) }
        }
    }

    private fun onAuthComplete(msg: AapMessage) {
        val status = runCatching { AuthResponse.parseFrom(msg.bodyBytes()).status }.getOrDefault(0)
        if (status != 0) {
            certificateRefusal = CertificateRefusal(status, explicit = true)
            fail("head unit rejected authentication (status $status)", null)
            return
        }
        if (state != State.AUTH || !cryptor.handshakeDone) {
            fail("auth complete in state $state (TLS handshake done=${cryptor.handshakeDone})", null)
            return
        }
        // From here on everything is encrypted.
        tlsUp = true
        state = State.DISCOVERY
        val req = ServiceDiscoveryRequest.newBuilder()
            .setDeviceName(phone.deviceName)
            .setLabelText(phone.label)
        phone.smallIcon?.let { req.smallIcon = com.google.protobuf.ByteString.copyFrom(it) }
        phone.mediumIcon?.let { req.mediumIcon = com.google.protobuf.ByteString.copyFrom(it) }
        phone.largeIcon?.let { req.largeIcon = com.google.protobuf.ByteString.copyFrom(it) }
        if (headUnitAtLeast(1, 6)) phone.instanceId?.let {
            req.setPhoneInfo(aap_protobuf.shared.PhoneInfoOuterClass.PhoneInfo.newBuilder().setInstanceId(it))
        }
        sendControl(ControlMsg.SERVICE_DISCOVERY_REQUEST, req.build())
        ifStuckIn(State.DISCOVERY, 10_000) { giveUp("no service discovery response") }
    }

    /**
     * What the head unit sent that our protos don't know (#274). A unit listing no services gets a
     * line either way: none unknown means it waits for something from the phone instead.
     */
    private fun logUnknownDiscoveryFields(body: ByteArray, services: Int) {
        // Only a log: a quirk in the walk mustn't end a session that parsed.
        val unknown = runCatching { UnknownFields.inDiscoveryResponse(body) }
            .getOrElse { log.w("couldn't list the discovery response's unknown fields", it); return }
        unknown.forEach { log.i("head unit, unknown discovery field: $it") }
        if (services == 0 && unknown.isEmpty()) log.i("head unit lists no services, and sends no unknown fields")
    }

    private fun onServiceDiscovery(msg: AapMessage) {
        if (state != State.DISCOVERY) {
            fail("service discovery response in state $state", null)
            return
        }
        val resp = try {
            ServiceDiscoveryResponse.parseFrom(msg.bodyBytes())
        } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
            // Say what broke instead of a bare "read failed" (a required field we can't read, usually).
            giveUp("bad service discovery response", e)
            return
        }
        log.i("head unit: ${describe(resp)}")
        callbacks.onNote(this, "discovery: ${SupportCheck.describe(resp, msg.bodyLength)}")
        logUnknownDiscoveryFields(msg.bodyBytes(), resp.channelsCount)
        if (SupportCheck.asked(resp)) return answerSupportCheck()
        discovery = resp
        if (resp.sessionConfiguration != 0) log.i("head unit UI chrome: ${UiChrome(resp.sessionConfiguration)}")
        resp.connectionConfiguration?.pingConfiguration?.let { pc ->
            if (pc.hasIntervalMs() && pc.intervalMs > 0) pingIntervalMs = pc.intervalMs.toLong().coerceIn(250, 5_000)
            if (pc.hasTimeoutMs() && pc.timeoutMs > 0) deadAfterMs = maxOf(pc.timeoutMs.toLong() * 3, 20_000L)
        }
        val wanted = callbacks.onServiceDiscovery(this, resp)
        state = State.OPENING
        pendingOpens = wanted.size
        for (ch in wanted) {
            ch.attach(this)
            channels[ch.id] = ch
        }
        val sensors = wanted.filter { it.service.hasSensorSourceService() }
        if (!sensorChannelFirst || sensors.isEmpty() || sensors.size == wanted.size) {
            wanted.forEach(::requestOpen)
        } else {
            deferredOpens.set(wanted - sensors.toSet())
            sensors.forEach(::requestOpen)
            schedule({ openDeferred() }, DEFERRED_OPEN_MS, TimeUnit.MILLISECONDS)
        }
        if (wanted.isEmpty()) {
            enterRunning()
        } else {
            // A head unit that never answers one open request must not keep the session out of RUNNING.
            ifStuckIn(State.OPENING, 10_000) {
                log.w("channels not open after 10 s: ${channels.values.filter { !it.opened }.joinToString { "${it.id} (${it.name})" }}")
                enterRunning()
            }
        }
        startKeepAlive()
    }

    /** Yes, the phone can project, and goodbye. The session is back at its start then: what comes next is a version request. */
    private fun answerSupportCheck() {
        log.i("head unit only checks whether the phone can project: saying yes, opening nothing")
        checks++
        checkedMs = now()
        onlyChecked = true
        state = State.VERSION
        headUnitVersion = null
        sendControl(ControlMsg.BYEBYE_REQUEST, ByeByeRequest.newBuilder().setReason(ByeByeReason.PROBE_SUPPORTED).build())
        if (!options.staysAfterSupportCheck) ifStuckIn(State.VERSION, BYEBYE_TIMEOUT_MS) { close(SupportCheck.ENDED, null) }
        callbacks.onSupportCheck(this)
    }

    /** What the head unit still says after its check: its answer to the goodbye, or a goodbye of its own. */
    private fun afterSupportCheck(msg: AapMessage) {
        if (msg.channel != 0 || msg.control) return
        when (msg.id) {
            ControlMsg.BYEBYE_REQUEST -> sendControl(ControlMsg.BYEBYE_RESPONSE, ByeByeResponse.getDefaultInstance())
            ControlMsg.BYEBYE_RESPONSE -> if (!options.staysAfterSupportCheck) close(SupportCheck.ENDED, null)
        }
    }

    /** The head unit connects for real on the link of its check, and in the clear again. */
    private fun startOver() {
        callbacks.onNote(this, "the car connects for real on the link of its check, ${now() - checkedMs} ms after it")
        queue.clear()
        tlsUp = false
        tlsStarted = false
        cryptor = newCryptor()
    }

    private fun requestOpen(ch: ServiceChannel) {
        awaitingOpen.add(ch.id)
        send(ch.id, ControlMsg.CHANNEL_OPEN_REQUEST,
            ChannelOpenRequest.newBuilder().setPriority(ch.openPriority).setServiceId(ch.id).build(),
            control = true)
    }

    /** Opens the channels held back for the sensor channel, once (reader or timer thread). */
    private fun openDeferred() {
        if (closed.get()) return
        deferredOpens.getAndSet(null)?.forEach(::requestOpen)
    }

    /** The head unit changed a service it listed in discovery. */
    private fun onServiceUpdate(update: ServiceDiscoveryUpdate) {
        val service = update.service
        val ch = channels[service.id]
        if (!update.hasService() || ch == null) {
            log.w("update for a service not opened: ${serviceKind(service)}#${service.id}")
            return
        }
        log.i("head unit updated ${serviceKind(service)}#${service.id}")
        runHandler(ch) { ch.onServiceUpdate(service) }
    }

    /** From the reader or, on an open timeout, the timer: [Callbacks.onRunning] must still run once. */
    private fun enterRunning() {
        if (state != State.OPENING || !runningEntered.compareAndSet(false, true)) return
        state = State.RUNNING
        log.i("session running: ${channels.values.count { it.opened }}/${channels.size} channels open")
        callbacks.onRunning(this)
    }

    /** Whether the head unit asked for at least this protocol version. */
    fun headUnitAtLeast(major: Int, minor: Int): Boolean {
        val (m, n) = headUnitVersion ?: return false
        return m > major || (m == major && n >= minor)
    }

    private fun startKeepAlive() {
        scheduler.scheduleWithFixedDelay({
            if (closed.get()) return@scheduleWithFixedDelay
            if (options.sendPings) sendPing()
            val silent = now() - lastInboundMs
            if (silent > (if (pingEvidence) deadAfterMs else 60_000L)) fail("head unit silent for $silent ms", null)
        }, pingIntervalMs, pingIntervalMs, TimeUnit.MILLISECONDS)
        pace?.let { p ->
            scheduler.scheduleWithFixedDelay({ p.line(unansweredPingMs())?.let(log::i) }, LinkPace.EVERY_MS, LinkPace.EVERY_MS, TimeUnit.MILLISECONDS)
        }
    }

    /** How long the oldest ping without an answer waits; 0 for a head unit that never answers them. */
    private fun unansweredPingMs(): Long {
        val sent = if (pingAnswered) synchronized(pingsInFlight) { pingsInFlight.firstOrNull() } else null
        return sent?.let { (options.clockNanos() - it) / 1_000_000 } ?: 0
    }

    /**
     * On wireless: the phone's clock in nanoseconds, bug_report explicitly false. Once the head
     * unit has answered a ping, no new one goes out while [MAX_PINGS_IN_FLIGHT] are unanswered;
     * until then pings keep going as they always have (some head units never answer them), and
     * only the latest are remembered.
     */
    private fun sendPing() {
        val timestamp = options.clockNanos()
        synchronized(pingsInFlight) {
            if (pingsInFlight.size >= MAX_PINGS_IN_FLIGHT) {
                if (pingAnswered) return
                pingsInFlight.removeFirst()
            }
            pingsInFlight.addLast(timestamp)
        }
        sendControl(ControlMsg.PING_REQUEST, PingRequest.newBuilder().setTimestamp(timestamp).setBugReport(false).build())
    }

    private fun onPingResponse(timestamp: Long) {
        synchronized(pingsInFlight) {
            // Answers come in order: pings older than this one were lost. One that isn't ours
            // empties the list.
            while (true) {
                val sent = pingsInFlight.removeFirstOrNull() ?: return
                if (sent == timestamp) break
            }
        }
        pingAnswered = true
        lastRttMs = (options.clockNanos() - timestamp) / 1_000_000
        pace?.pingAnswered(lastRttMs)
    }

    // ------------------------------------------------------------------ teardown

    /**
     * Ends a session that didn't come up because of what the head unit does, or doesn't do, on a link that still works.
     * It gets a goodbye first: one that isn't told goes on with the old session, and takes the next one for a part of it
     * (#450). Before TLS is up and after a goodbye from either side the link is closed at once. Not for a head unit that
     * goes silent in a running session: that is mostly a gap in its Wi-Fi, and one that is told the user ended it may not
     * come back by itself.
     */
    private fun giveUp(reason: String, error: Throwable? = null) {
        if (!tlsUp || byeByeSent || headUnitByeBye != null) { fail(reason, error); return }
        if (!gaveUp.compareAndSet(null, GaveUp(reason, error))) return
        log.i("giving up on the head unit, saying goodbye: $reason")
        sendControl(ControlMsg.BYEBYE_REQUEST, ByeByeRequest.newBuilder().setReason(ByeByeReason.USER_SELECTION).build())
        schedule({ fail(reason, error) }, GIVE_UP_GRACE_MS, TimeUnit.MILLISECONDS)
    }

    private fun fail(reason: String, error: Throwable?) {
        if (closed.get()) return
        headUnitByeBye?.let { close(it, null); return }
        // It was told that the phone can project, and may end the link for it or leave.
        if (onlyChecked) { close(SupportCheck.ENDED, null); return }
        // After the phone's bye-bye, whatever the head unit does next (hang up, or answer before
        // TLS, which the pre-discovery check refuses) is the end the phone asked for.
        if (byeByeSent) { close("stopped by phone", null); return }
        // The same after it gave up: a head unit that hangs up on the goodbye isn't the reason.
        val end = gaveUp.get() ?: GaveUp(reason, error)
        log.w("session failed: ${end.reason} (${linkStats(now(), lastInboundMs, lastOutboundMs, writingSinceMs, slowestWriteMs, queue.size, carPingMs, slowestPongMs)})", end.error)
        close(end.reason, end.error ?: AapException(end.reason))
    }

    private fun close(reason: String, error: Throwable?) {
        if (!closed.compareAndSet(false, true)) return
        closedDuring = state
        if (state == State.HANDSHAKE && tlsStarted && !cryptor.peerRefused && certificateRefusal == null)
            certificateRefusal = CertificateRefusal(0, explicit = CertificateRefusal.saidByHeadUnit(error))
        state = State.CLOSED
        // The engine only reports a failed read: say what actually happened.
        val why = cryptor.pinRefusal?.let { "head unit certificate not trusted (SHA-256 ${it.fingerprint})" }
            ?: "head unit sent no certificate: AARE only connects to head units that present one".takeIf { cryptor.peerCertificateMissing }
            ?: reason
        log.i("session closed: $why")
        try {
            // A throwing transport must not skip the channels' and the owner's teardown.
            runCatching { transport.close() }.onFailure { log.w("closing ${transport.name} failed", it) }
            for (ch in channels.values) runHandler(ch) { ch.onClosed() }
            queue.clear()
            callbacks.onClosed(this, why, error)
        } finally {
            // Last: close() often runs on the timer thread itself (timeouts, stop grace), and
            // shutdownNow() interrupts it, which would break any interruptible call made after it.
            scheduler.shutdownNow()
        }
    }

    val isClosed get() = closed.get()

    /**
     * Schedules a one-shot task on the session's timer thread; silently dropped once the session
     * has shut its timer down.
     */
    internal fun schedule(task: () -> Unit, delay: Long, unit: TimeUnit) {
        try {
            scheduler.schedule(task, delay, unit)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
    }

    /** Runs [then] if the session is still in [stuck] after [ms], and not because it went back there for a support check. */
    private fun ifStuckIn(stuck: State, ms: Long, then: () -> Unit) {
        val before = checks
        schedule({ if (state == stuck && checks == before) then() }, ms, TimeUnit.MILLISECONDS)
    }

    companion object {
        const val PROTOCOL_MAJOR = 1
        const val PROTOCOL_MINOR = 7
        /** How long the phone waits for the head unit's answer to its bye-bye. */
        private const val BYEBYE_TIMEOUT_MS = 1_000L
        /** How long a goodbye gets to leave when the phone gives up on a link ([giveUp]). */
        private const val GIVE_UP_GRACE_MS = 200L
        /** The phone's ping period on wireless when the head unit doesn't give one. */
        private const val DEFAULT_PING_INTERVAL_MS = 1_000L
        private const val MAX_PINGS_IN_FLIGHT = 10
        /** Longest wait for the sensor channel's answer before opening the other channels. */
        private const val DEFERRED_OPEN_MS = 1_000L

        private fun now() = System.nanoTime() / 1_000_000

        /** Whether [e] comes from the link rather than from what was read on it: TLS and protobuf errors are [IOException]s too. */
        internal fun isLinkError(e: Throwable): Boolean =
            e is IOException && e !is SSLException && e !is InvalidProtocolBufferException

        /** The protocol version the phone answers to a head unit asking for [major].[minor]. */
        internal fun versionReply(major: Int, minor: Int): Pair<Int, Int> =
            if (major < 1 || (major == 1 && minor <= 7)) 1 to 7 else 6 to 2

        /**
         * The version we answer the head unit's [major].[minor] with: [versionReply], or the head
         * unit's own with [echo] (SessionOptions.echoHeadUnitVersion, opt-in for wireless adapters).
         */
        internal fun versionAnswer(major: Int, minor: Int, echo: Boolean): Pair<Int, Int> =
            if (echo) major to minor else versionReply(major, minor)

        /**
         * The bye-bye reason for wireless turned off on the phone: head units before 4.5 don't
         * know WIRELESS_PROJECTION_DISABLED, so they get USER_SELECTION.
         */
        internal fun wirelessDisabledReason(headUnitVersion: Pair<Int, Int>?): ByeByeReason {
            val (major, minor) = headUnitVersion ?: return ByeByeReason.USER_SELECTION
            return if (major > 4 || (major == 4 && minor >= 5)) ByeByeReason.WIRELESS_PROJECTION_DISABLED else ByeByeReason.USER_SELECTION
        }

        /**
         * The link's last moments, for a failed session's log line: tells a link that died while
         * idle from one that died while a write was stuck or the queue was backing up.
         */
        internal fun linkStats(nowMs: Long, lastInMs: Long, lastOutMs: Long, writingSinceMs: Long, slowestWriteMs: Long, queued: Int,
                               carPingMs: Long = -1, slowestPongMs: Long = 0): String =
            buildString {
                append("last in ${nowMs - lastInMs} ms ago, last out ${nowMs - lastOutMs} ms ago")
                if (writingSinceMs >= 0) append(", a write blocked for ${nowMs - writingSinceMs} ms")
                append(", slowest write ${slowestWriteMs} ms, $queued queued")
                if (carPingMs >= 0) append(", the car's last ping ${nowMs - carPingMs} ms ago, answered in $slowestPongMs ms at worst")
            }

        fun describe(r: ServiceDiscoveryResponse): String {
            val hu = r.headunitInfo
            val name = listOf(hu.make.ifEmpty { r.make }, hu.model.ifEmpty { r.model }, hu.headUnitMake.ifEmpty { r.headUnitMake },
                hu.headUnitModel.ifEmpty { r.headUnitModel }).filter { it.isNotEmpty() }.joinToString(" ")
            val services = r.channelsList.joinToString { serviceKind(it) + "#" + it.id }
            return "$name [${r.displayName}] services: $services"
        }

        /**
         * Whether a channel open response accepts the channel: every status but a known refusal.
         * A response with no status means SUCCESS (proto3 head units such as Ford SYNC 4 leave the
         * 0 out, #74), and so does a status this build doesn't know, which protobuf keeps as an
         * unknown field and reads as the SUCCESS default.
         */
        internal fun openAccepted(body: ByteArray): Boolean =
            ChannelOpenResponse.parseFrom(body).status == MessageStatus.STATUS_SUCCESS

        /** Whether the response carries a status value this build doesn't know (for the log). */
        internal fun unknownOpenStatus(body: ByteArray): Boolean {
            if (ChannelOpenResponse.parseFrom(body).hasStatus()) return false
            val input = CodedInputStream.newInstance(body)
            while (true) {
                val tag = input.readTag()
                if (tag == 0) return false
                if (tag ushr 3 == 1) return true
                input.skipField(tag)
            }
        }

        fun serviceKind(s: Service): String = when {
            s.hasMediaSinkService() -> if (s.mediaSinkService.videoConfigsCount > 0) "video" else "audio:${s.mediaSinkService.audioType}"
            s.hasMediaSourceService() -> "mic"
            s.hasInputSourceService() -> "input"
            s.hasSensorSourceService() -> "sensors"
            s.hasBluetoothService() -> "bluetooth"
            s.hasNavigationStatusService() -> "navstatus"
            s.hasMediaPlaybackService() -> "playback"
            s.hasPhoneStatusService() -> "phonestatus"
            s.hasMediaBrowserService() -> "mediabrowser"
            s.hasVendorExtensionService() -> "vendor"
            s.hasGenericNotificationService() -> "notifications"
            s.hasWifiProjectionService() -> "wifi"
            s.hasRadioService() -> "radio"
            else -> "unknown"
        }
    }
}

/**
 * Whether a frame that came in the clear after TLS is still taken: only the service discovery
 * response, on the control channel, while the session waits for it. Some older head units (a Sony
 * XAV, protocol 1.5) send it unencrypted though everything around it is encrypted; dropping it
 * ends the session at the discovery timeout. Once it's in the state moves on, so a second one is dropped.
 */
internal fun acceptsPlaintextDiscovery(msg: AapMessage, state: AapSession.State): Boolean =
    state == AapSession.State.DISCOVERY && msg.channel == 0 && !msg.control && msg.id == ControlMsg.SERVICE_DISCOVERY_RESPONSE

/**
 * A service channel the phone opened. Subclasses implement one service (video, audio, input...).
 */
abstract class ServiceChannel(val service: Service, val name: String) {
    val id: Int get() = service.id
    lateinit var session: AapSession
        private set
    @Volatile var opened = false
        internal set

    /** Priority sent in the channel open request (the head unit mostly ignores it). */
    open val openPriority: Int = 0

    internal fun attach(s: AapSession) { session = s }

    /** The head unit accepted the channel. Start the service's own handshake here. */
    open fun onOpened() {}

    /** A message on this channel. Called on the session's reader thread: don't block. */
    abstract fun onMessage(msg: AapMessage)

    /** The session ended or the head unit closed the channel. */
    open fun onClosed() {}

    /** The head unit updated this channel's service (ServiceDiscoveryUpdate). Reader thread. */
    open fun onServiceUpdate(update: Service) {}

    protected fun send(msgId: Int, body: MessageLite, priority: Int = Priority.CONTROL) =
        session.send(id, msgId, body, priority = priority)
}
