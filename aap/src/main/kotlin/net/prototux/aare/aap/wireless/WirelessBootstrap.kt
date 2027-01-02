package net.prototux.aare.aap.wireless

import aap_protobuf.aaw.StatusOuterClass.Status
import aap_protobuf.aaw.WifiConnectionRejectionOuterClass.WifiConnectionRejection
import aap_protobuf.aaw.WifiConnectionStatusOuterClass.WifiConnectionStatus
import aap_protobuf.aaw.WifiInfoResponseOuterClass.WifiInfoResponse
import aap_protobuf.aaw.WifiPing.WifiPingRequest
import aap_protobuf.aaw.WifiSetupInfoOuterClass.WifiSetupInfo
import aap_protobuf.aaw.WifiStartRequestOuterClass.WifiStartRequest
import aap_protobuf.aaw.WifiStartResponseOuterClass.WifiStartResponse
import aap_protobuf.aaw.WifiVersionRequestOuterClass.WifiVersionRequest
import aap_protobuf.aaw.WifiVersionResponseOuterClass.WifiVersionResponse
import aap_protobuf.aaw.WifiVersionResponseOuterClass.WppWifiDeviceInfo
import com.google.protobuf.ByteString
import com.google.protobuf.InvalidProtocolBufferException
import net.prototux.aare.aap.AapLog
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** The access point the head unit asked us to join. [toString] leaves the password out. */
class WifiCredentials(
    val ssid: String,
    val password: String,
    /** "AA:BB:CC:DD:EE:FF", or null when the head unit sent none (some send an empty string). */
    val bssid: String?,
    val security: WifiSecurity,
    /** The raw wire value, see [WppSecurityMode]. */
    val securityMode: Int,
    /** 0 STATIC (the phone may remember the network), 1 DYNAMIC; null when absent. */
    val accessPointType: Int?,
) {
    override fun toString() =
        "ssid=\"$ssid\" bssid=${bssid ?: "-"} security=$security(mode $securityMode) apType=${accessPointType ?: "-"} " +
            "password=${if (password.isEmpty()) "none" else "${password.length} chars"}"
}

/** Outcome of [WirelessBootstrap.Listener.connectWifi]. */
sealed interface JoinResult {
    /**
     * The phone is on the network. [gateway] stands in for the head unit if it sent no IP;
     * [dhcpServer] for a WPP-over-TCP endpoint of 0.0.0.0 (see [WppEndpoint]).
     */
    class Joined(val localAddress: String? = null, val gateway: String? = null, val dhcpServer: String? = null) : JoinResult

    /** [status] is a [WppStatus] code reported to the head unit, e.g. [WppStatus.PHONE_WIFI_DISABLED]. */
    class Failed(val status: Int, val message: String) : JoinResult
}

/** The order and contents of the phone's answers in the bootstrap, see [WirelessBootstrap.Options.handshake]. */
enum class WirelessHandshake {
    /**
     * What strict built-in head units need: a version response carrying the device serial and
     * phone_info, the credentials asked for at once after the start request and the start response
     * right behind, the connection status once joined, and phone pings throughout.
     */
    BUILT_IN,

    /**
     * What some aftermarket wireless adapters need, which follow the official phone's exact order
     * and give up on anything else: a status-only version response (6.1), a status-only start
     * response right after the start request and only then the info request, nothing but the
     * connection status once joined, and no pings from the phone (theirs are still answered).
     */
    ADAPTER,
}

class WirelessBootstrapException(
    message: String,
    val status: Int = WppStatus.WIFI_NETWORK_UNAVAILABLE,
    cause: Throwable? = null,
    /**
     * Failed before the head unit told us its endpoint and network (it hung up, went silent,
     * or sent something unusable): a car that isn't ready yet, so trying again later can work.
     */
    val whileNegotiating: Boolean = false,
    /**
     * The head unit answered our version response but sent no WifiStartRequest before the message
     * timeout: one that waits for the phone to ask, see [WirelessBootstrap.Options.phoneStartDelayMs].
     */
    val noStartRequest: Boolean = false,
    /**
     * The head unit started its setup over (a new WifiVersionRequest, or a WifiStartRequest for
     * another port) while the phone was still connecting to the AAP server it had announced: that
     * server is gone, so the attempt is over and a fresh one should start at once. See
     * [WirelessBootstrap.sessionConnected].
     */
    val setupRestarted: Boolean = false,
    /**
     * The phone did not get onto the head unit's network, which may only come up a little later.
     * Not set when trying again can't help: Wi-Fi turned off on the phone, unusable credentials.
     */
    val joinFailed: Boolean = false,
) : Exception(message, cause)

/**
 * Phone side of the Bluetooth RFCOMM bootstrap of wireless Android Auto: learn the head unit's
 * AAP endpoint and access point, join it, report back. Blocking; call [run] on a dedicated thread.
 *
 * The orders seen in the wild are all accepted: version request then start request (openauto
 * sends both back to back, real cars too), a bare start request (WirelessAndroidAutoDongle, which
 * aborts unless the next thing it reads is our WifiInfoRequest), and credentials sent without
 * being asked. A start request is answered at once, as some head units send nothing more before that;
 * that the phone is on the network, the connection status says, once [Listener.connectWifi] did. A head unit that answers our version response and then waits can be
 * sent our own WifiStartRequest (see [Options.phoneStartDelayMs]).
 *
 * The same exchange runs over TCP (WPP over TCP, [Options.tcp]) once a head unit told us where:
 * see [Listener.onWppEndpoint] and [Listener.onSetupInfo]. A setting, off by default: it keeps the
 * car's Wi-Fi password on the phone.
 *
 * Threads: a reader thread answers pings at once and queues everything else for [run]; while
 * the phone joins the network a keepalive thread pings the head unit, because some cars give up
 * on a silent RFCOMM link within ~15 s and the user may still be looking at Android's
 * "connect to device" dialog. After a WifiVersionRequest a pinger thread does that instead, for
 * the rest of the link.
 *
 * [Options.handshake] picks between two answer orders (see [WirelessHandshake]): built-in head
 * units and aftermarket adapters each refuse the other's.
 */
class WirelessBootstrap(
    private val input: InputStream,
    private val output: OutputStream,
    private val listener: Listener,
    private val log: AapLog,
    private val options: Options = Options(),
) {
    interface Listener {
        /** Model advertised by the head unit in its WPP version request. */
        fun onHeadUnitModel(model: String) = Unit

        /**
         * Join the head unit's access point and block until the phone has an address on it, or
         * it failed. Called on the [run] thread; it must bound its own wait (the head unit will
         * not wait forever either, ~45 s on open-headunit and aa-proxy-rs).
         */
        fun connectWifi(credentials: WifiCredentials): JoinResult

        /**
         * The head unit was told we are on its network: open the AAP TCP connection to [ip]:[port]
         * now. Called on the [run] thread, which afterwards keeps the RFCOMM link alive (see
         * [Options.holdLink]), so hand the connect off to another thread or return promptly.
         */
        fun onReady(ip: String, port: Int)

        /**
         * With [Options.wppOverTcp]: the head unit's WifiVersionRequest offers WPP over TCP at
         * [endpoint], and it would be kept for this head unit (see [keepsWppInfo]), to
         * use from the next connection on; [version] is the head unit's. The exchange goes on over
         * this link. Called on the [run] thread.
         */
        fun onWppEndpoint(endpoint: WppEndpoint, version: WppVersion) {}

        /**
         * With [Options.wppOverTcp] or [Options.loneSetupInfoWaitMs]: the head unit sent a usable
         * WifiSetupInfo (WPP 4.5+). Return true
         * to take it: [run] then closes this link and returns without joining, and the caller runs
         * the exchange again over TCP (see [Options.tcp]) at once. False carries on over this link,
         * as if it had not come. Called on the [run] thread.
         */
        fun onSetupInfo(setup: WppSetup): Boolean = false

        /**
         * Over TCP ([Options.tcp]): the head unit refused the phone with a known [WppRejectionReason];
         * The TCP configuration is then forgotten and starts over on RFCOMM.
         */
        fun onRejected(reason: Int) {}

        /**
         * The head unit sent a WifiStartRequest although the session runs ([sessionConnected]), or after
         * it ([sessionOver]): mostly its own connect button. [reason]: a [WppStartReason], null when it
         * gave none. It gets no answer unless the caller takes it ([acceptStart]). Called on the [run] thread.
         */
        fun onStartRequest(reason: Int?) {}
    }

    /**
     * WPP over TCP: the phone is already on the head unit's network ([joined]), so it sends no
     * WifiInfoRequest and joins nothing. [setupToken], from the head unit's WifiSetupInfo, goes into
     * the first WifiVersionResponse to a WPP 4.5+ head unit.
     */
    class TcpLink(val joined: JoinResult.Joined, val setupToken: ByteArray? = null)

    /** A data class so a caller can [copy] it for one attempt (see [isDongle]). */
    data class Options(
        /** Longest silence from the head unit, after its first message, while we still need something from it. */
        val messageTimeoutMs: Long = 15_000,
        /**
         * How long the head unit may take to send its first message after the RFCOMM connect:
         * 12 s, and [DONGLE_FIRST_MESSAGE_TIMEOUT_MS] on its first try with an adapter.
         */
        val firstMessageTimeoutMs: Long = 12_000,
        /**
         * Re-send WifiInfoRequest this often while the credentials have not come; the message
         * timeout still bounds the wait.
         */
        val infoRetryMs: Long = 3_000,
        /** Ping interval while joining the network; 0 disables. aa-proxy-rs uses 2 s for picky cars. */
        val keepaliveIntervalMs: Long = 2_000,
        /**
         * Minimum spacing between our frames. openauto parses at most one frame per socket read,
         * so two frames that arrive together leave the second one stuck in its buffer.
         */
        val frameGapMs: Long = 100,
        /**
         * After [Listener.onReady], keep reading (answering pings) until the link closes or
         * [close] is called, as the official phone does: open-headunit holds the channel for the
         * whole session and Android Auto re-dials a dropped one. If false, [run] returns right
         * after [Listener.onReady] and the reader keeps answering pings until [close].
         */
        val holdLink: Boolean = true,
        /** Sent as device_serial in WifiVersionResponse, like the official phone; null to omit. */
        val deviceSerial: String? = null,
        /**
         * Sent as phone_info.instance_id in WifiVersionResponse, like the official phone; null omits
         * phone_info. Google's receiver library drops every message from a phone without it except
         * pings and version responses.
         */
        val instanceId: String? = null,
        /** phone_info.device_name (the head unit may show it); only sent with [instanceId]. */
        val deviceName: String? = null,
        /**
         * phone_info.bluetooth_address, null when unknown: Android hides the phone's own from apps.
         * Only sent over TCP ([tcp]), from WPP 4.0 on: over RFCOMM the head unit sees whom it talks to.
         */
        val phoneBluetoothAddress: String? = null,
        /**
         * After answering a WifiVersionRequest, send a WifiPingRequest this often for the rest of the
         * link (Android Auto: 1 s; Google's receiver library closes the link after 10 s without one);
         * 0 disables.
         */
        val pingIntervalMs: Long = 1_000,
        /**
         * Whether the phone pings the head unit at all; null goes by the head unit's version
         * ([takesPings]). Its own pings are answered either way.
         */
        val phonePings: Boolean? = null,
        /**
         * The order of our answers. [WirelessHandshake.ADAPTER] leaves out [deviceSerial],
         * [instanceId] and every phone ping, whatever [keepaliveIntervalMs] and [pingIntervalMs] say.
         */
        val handshake: WirelessHandshake = WirelessHandshake.BUILT_IN,
        /**
         * The frequencies (MHz) the phone's Wi-Fi can use (see [bandFrequencies]), for the channel
         * check of the version exchange (see [versionStatus], only logged); null when unknown, which
         * skips it.
         */
        val phoneWifiFrequencies: () -> Set<Int>? = { null },
        /**
         * After a version exchange, send our own (empty) WifiStartRequest if the head unit has sent
         * none after this long; 0 (the default) never does. See [PHONE_START_DELAY_MS].
         */
        val phoneStartDelayMs: Long = 0,
        /** Ask again this often while the head unit answers "not yet" or "already started" (2 s)... */
        val phoneStartRetryMs: Long = 2_000,
        /** ...until this long after our first WifiStartRequest (50 s), which then ends the link. */
        val phoneStartRetryLimitMs: Long = 50_000,
        /** A WifiStartRequest of ours that got no answer for this long ends the link, but never before [messageTimeoutMs]. */
        val phoneStartAnswerMs: Long = 10_000,
        /**
         * Whether those last two hold. If not, as on the first dial to a head unit, the link ends after
         * [messageTimeoutMs] without its start request, whatever it answers: a new link may help it more.
         */
        val waitsOutNotYet: Boolean = true,
        /**
         * Whether this phone runs WPP over TCP (Android 11 and up): only then is a
         * wpp_info reported ([Listener.onWppEndpoint]) and a WifiSetupInfo followed
         * ([Listener.onSetupInfo]); otherwise both are only logged.
         */
        val wppOverTcp: Boolean = false,
        /**
         * Without [wppOverTcp]: follow a WifiSetupInfo all the same when it is the head unit's first
         * message and neither a version nor a start request comes within this long: such a head unit
         * only waits for the phone on its network, and hangs up in the end (#694). 0 never does.
         * See [LONE_SETUP_INFO_WAIT_MS].
         */
        val loneSetupInfoWaitMs: Long = 0,
        /** The head unit is a wireless adapter ([isDongle]): its wpp_info is kept at any version. */
        val adapter: Boolean = false,
        /** Set when this exchange runs over TCP, not RFCOMM. */
        val tcp: TcpLink? = null,
    )

    enum class State { NEW, NEGOTIATING, JOINING, READY, DONE, FAILED }

    @Volatile var state = State.NEW
        private set

    /** The head unit's AAP server, from its WifiStartRequest or from its answer to ours ([phoneStarted]). */
    private class Endpoint(val ip: String, val port: Int)

    private sealed class Negotiated {
        /** [credentials] is null over TCP, where the phone is already on the network. */
        class Started(val endpoint: Endpoint, val credentials: WifiCredentials?) : Negotiated()
        class MovingToTcp(val setup: WppSetup) : Negotiated()
    }

    private sealed class Inbound {
        class Message(val frame: WppFrame) : Inbound()
        /** Not from the head unit: see [acceptStart]. */
        object AcceptStart : Inbound()
        class End(val error: Throwable?) : Inbound()
    }

    private val inbox = LinkedBlockingQueue<Inbound>()
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private val writeLock = Any()
    private var lastWriteNs = 0L
    /** Set once the head unit hung up; later sends are skipped. */
    @Volatile private var linkEnded = false
    /** The link pinger runs (see [Options.pingIntervalMs]). */
    private var linkPinging = false
    private val adapterOrder = options.handshake == WirelessHandshake.ADAPTER
    /** Guards [sessionUp] and [setupRestarted]: the TCP connect and a head unit's restart can come together. */
    private val sessionLock = Any()
    /** The phone's TCP connection to the AAP server is up ([sessionConnected]). */
    private var sessionUp = false
    /** The head unit restarted its setup before [sessionUp] (see [restartsSetup]). */
    private var setupRestarted = false
    /** See [sessionOver]. */
    @Volatile private var afterSession = false
    /** WPP version (major, minor) from the head unit's WifiVersionRequest; null before one (or if unparsable). */
    @Volatile private var headUnitVersion: Pair<Int, Int>? = null
    /** The setup token went out (sent once). */
    private var setupTokenSent = false

    /**
     * Runs the bootstrap: returns once the link ended after a successful [Listener.onReady] (or
     * right after it, without [Options.holdLink]). Throws [WirelessBootstrapException] when the
     * bootstrap fails, after telling the head unit why where that makes sense; the streams are
     * closed then.
     */
    fun run() {
        check(started.compareAndSet(false, true)) { "WirelessBootstrap.run() called twice" }
        thread(name = "wpp-reader", isDaemon = true) { readLoop() }
        try {
            state = State.NEGOTIATING
            val (endpoint, credentials) = when (val negotiated = negotiate()) {
                is Negotiated.Started -> negotiated.endpoint to negotiated.credentials
                is Negotiated.MovingToTcp -> {
                    // The listener took the WifiSetupInfo: RFCOMM is dropped, the caller goes on over TCP.
                    log.i("wireless: moving to WPP over TCP: ${negotiated.setup}")
                    state = State.DONE
                    close()
                    return
                }
            }
            state = State.JOINING
            val joined = options.tcp?.joined ?: join(checkNotNull(credentials))
            val ip = endpoint.ip.trim().takeUnless { it.isEmpty() || it == "0.0.0.0" } ?: joined.gateway
            if (ip.isNullOrEmpty()) {
                sendConnectionStatus(WppStatus.INVALID_HOST)
                throw fail("head unit sent no IP address and the network has no gateway", WppStatus.INVALID_HOST)
            }
            if (ip != endpoint.ip) log.w("wireless: head unit sent no usable IP (\"${endpoint.ip}\"), using the gateway $ip")

            // The dongle hangs up after reading two frames, so failing to send this is not fatal: the
            // head unit already knows everything it needs and the TCP connect is the real test.
            sendConnectionStatus(WppStatus.SUCCESS)
            ensureOpen()
            state = State.READY
            log.i("wireless: on the head unit's network, AAP server at $ip:${endpoint.port}")
            listener.onReady(ip, endpoint.port)
            if (options.holdLink) hold(endpoint.port)
            state = State.DONE
        } catch (e: Throwable) {
            state = State.FAILED
            close()
            if (e is WirelessBootstrapException) throw e
            throw WirelessBootstrapException("wireless bootstrap failed: ${e.message}", cause = e)
        }
    }

    /**
     * Tells the bootstrap that the phone's TCP connection to the AAP server (from [Listener.onReady])
     * is up. Until then, the head unit starting its setup over (a new WifiVersionRequest, or a
     * WifiStartRequest for another port) ends [run] with [WirelessBootstrapException.setupRestarted];
     * from then on such requests are ignored. Returns false when the restart came first: the
     * connection then goes to a setup the head unit has left, and the caller should drop it.
     */
    fun sessionConnected(): Boolean = synchronized(sessionLock) {
        if (!setupRestarted) sessionUp = true
        sessionUp
    }

    /**
     * The session ended and the link stays, for the head unit to ask for another one
     * ([Listener.onStartRequest]). One that goes through its whole setup again for that gets its
     * version answered from now on.
     */
    fun sessionOver() {
        afterSession = true
    }

    /**
     * Takes the head unit's request ([Listener.onStartRequest]): it gets its answer, and [run]
     * returns. The caller then drops this link and connects afresh.
     */
    fun acceptStart() {
        inbox.offer(Inbound.AcceptStart)
    }

    /** Ends the bootstrap or the held link: closes both streams, which unblocks [run]. Idempotent. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { input.close() }
        runCatching { output.close() }
        // offer, not put: the queue is unbounded, and put() throws when close() runs on an
        // interrupted thread (an AAP session closing from its own timer).
        inbox.offer(Inbound.End(null))
    }

    // ---- phase 1: learn the endpoint and the credentials ----

    /**
     * Waits until we have both the endpoint and the credentials, whatever their order (over TCP the
     * endpoint only), or a WifiSetupInfo that moves the exchange to TCP.
     */
    private fun negotiate(): Negotiated {
        var start: Endpoint? = null
        var credentials: WifiCredentials? = null
        var infoRequests = 0
        var infoRequestedAt = 0L
        var heardFromHeadUnit = false
        var versionAnswered = false
        var deadline = now() + options.firstMessageTimeoutMs
        var ours: PhoneStart? = null
        // A WifiSetupInfo that came first, and when it is followed if nothing else comes (see Options.loneSetupInfoWaitMs).
        var loneSetup: WppSetup? = null
        var loneSetupDueAt = Long.MAX_VALUE

        fun requestInfo() {
            if (options.tcp != null) {
                log.d("wireless: no WifiInfoRequest over TCP, the phone is on the network already")
                return
            }
            send(WppMessageId.INFO_REQUEST, ByteArray(0))
            infoRequests++
            infoRequestedAt = now()
        }

        fun hangUpAt() = if (start == null) maxOf(deadline, ours?.worthUntil ?: 0) else deadline

        while (start == null || (credentials == null && options.tcp == null)) {
            val infoDueAt = if (infoRequests > 0 && credentials == null) infoRequestedAt + options.infoRetryMs else Long.MAX_VALUE
            val askAt = ours?.dueAt ?: PhoneStart.NEVER
            val event = inbox.poll(maxOf(0, minOf(hangUpAt(), infoDueAt, askAt, loneSetupDueAt) - now()), TimeUnit.MILLISECONDS)
            ensureOpen()
            if (event == null) {
                val setup = loneSetup
                if (setup != null && now() >= loneSetupDueAt) {
                    log.i("wireless: the head unit sent its WifiSetupInfo and nothing else")
                    loneSetupDueAt = Long.MAX_VALUE
                    follow(setup)?.let { return it }
                    continue
                }
                if (now() >= hangUpAt()) {
                    val waitingFor = when {
                        !heardFromHeadUnit -> "the head unit's first message (is a projection already running on the head unit?)"
                        start == null && credentials == null -> "a WifiStartRequest (is a projection already running on the head unit?)"
                        start == null -> "a WifiStartRequest after the credentials"
                        else -> "a WifiInfoResponse"
                    }
                    val waitedMs = when {
                        !heardFromHeadUnit -> options.firstMessageTimeoutMs
                        hangUpAt() > deadline -> ours?.waitedMs(now())
                        else -> options.messageTimeoutMs
                    }
                    throw fail("timed out after $waitedMs ms waiting for $waitingFor", noStartRequest = start == null && versionAnswered)
                }
                if (now() >= infoDueAt) {
                    // Also nudges openauto if our first request got stuck behind another frame.
                    log.w("wireless: no credentials yet, asking again")
                    requestInfo()
                }
                if (now() >= askAt) {
                    log.i("wireless: no WifiStartRequest from the head unit, sending ours")
                    ours?.sent(now())
                    send(WppMessageId.START_REQUEST, ByteArray(0))
                }
                continue
            }
            val frame = when (event) {
                is Inbound.End -> throw fail(
                    "head unit closed the Bluetooth link before sending " +
                        if (start == null) "its WifiStartRequest" else "the Wi-Fi credentials",
                    cause = event.error,
                )
                is Inbound.AcceptStart -> continue
                is Inbound.Message -> event.frame
            }
            val first = !heardFromHeadUnit
            if (first) {
                heardFromHeadUnit = true
                deadline = now() + options.messageTimeoutMs
            }
            // It goes on over this link: the WifiSetupInfo it sent first is not needed.
            if (frame.id in RFCOMM_SETUP) loneSetupDueAt = Long.MAX_VALUE
            when (frame.id) {
                WppMessageId.VERSION_REQUEST -> {
                    val model = answerVersionRequest(frame.payload)
                    versionAnswered = true
                    // Each exchange (re)starts the wait for the head unit's own request.
                    ours = if (start == null) phoneStart(model) else null
                    deadline = now() + options.messageTimeoutMs
                }
                WppMessageId.START_REQUEST -> {
                    val request = parse("WifiStartRequest") { WifiStartRequest.parseFrom(frame.payload) }
                    log.i("wireless: head unit AAP server ${request.ipAddress}:${request.port}" +
                        if (request.hasReason()) " (reason ${request.reason})" else "")
                    checkPort(request.port, request.hasPort())
                    if (start != null) log.w("wireless: repeated WifiStartRequest, using the latest one")
                    start = Endpoint(request.ipAddress, request.port)
                    ours?.notNeeded()
                    // Adapters wait for the answer before they take the info request. Others take nothing
                    // but the info request first, and some of them send no credentials before the answer.
                    if (adapterOrder) answerStart()
                    // A phone that already has the credentials skips the info request.
                    if (credentials == null && infoRequests == 0) requestInfo()
                    if (!adapterOrder) answerStart()
                    deadline = now() + options.messageTimeoutMs
                }
                WppMessageId.START_RESPONSE -> {
                    val request = ours?.takeIf { it.asked && start == null }
                    if (request == null) {
                        log.w("wireless: ignoring a WifiStartResponse we did not wait for")
                        deadline = now() + options.messageTimeoutMs
                        continue
                    }
                    val response = parse("WifiStartResponse") { WifiStartResponse.parseFrom(frame.payload) }
                    when (val status = response.status.number) {
                        WppStatus.SUCCESS -> {
                            deadline = now() + options.messageTimeoutMs
                            log.i("wireless: head unit accepted our WifiStartRequest, AAP server ${response.ipAddress}:${response.port}")
                            checkPort(response.port, response.hasPort())
                            start = Endpoint(response.ipAddress, response.port)
                            if (credentials == null && infoRequests == 0) requestInfo()
                        }
                        // Keep asking through these, 2 s apart, for 50 s.
                        WppStatus.WIFI_NOT_YET_STARTED, WppStatus.PROJECTION_ALREADY_STARTED ->
                            if (request.notYet(now())) {
                                log.i("wireless: head unit answered our WifiStartRequest with status $status, asking again")
                            } else {
                                log.w("wireless: head unit still answers our WifiStartRequest with status $status, no longer asking")
                            }
                        WppStatus.WIFI_DISABLED -> log.w("wireless: the head unit's Wi-Fi is off, no longer asking it to start")
                        else -> log.w("wireless: head unit answered our WifiStartRequest with status $status")
                    }
                }
                WppMessageId.INFO_RESPONSE -> {
                    credentials = parseCredentials(frame.payload)
                    log.i("wireless: credentials $credentials" + if (start == null) " (unsolicited, waiting for WifiStartRequest)" else "")
                    deadline = now() + options.messageTimeoutMs
                }
                WppMessageId.SETUP_INFO -> when {
                    !options.wppOverTcp && first && options.tcp == null && options.loneSetupInfoWaitMs > 0 -> {
                        loneSetup = setupInfo(frame.payload)?.also { loneSetupDueAt = now() + options.loneSetupInfoWaitMs }
                    }
                    // Without WPP over TCP it is only logged, like any message we do not use.
                    !options.wppOverTcp -> onOtherMessage(frame)
                    options.tcp != null -> log.w("wireless: ignoring a WifiSetupInfo over TCP (only taken over RFCOMM)")
                    else -> {
                        deadline = now() + options.messageTimeoutMs
                        // A WifiSetupInfo that fails a check, or that the listener declines, is
                        // ignored: the exchange carries on over RFCOMM as without one.
                        setupInfo(frame.payload)?.let(::follow)?.let { return it }
                    }
                }
                else -> onOtherMessage(frame)
            }
        }
        val endpoint = checkNotNull(start)
        return Negotiated.Started(endpoint, credentials)
    }

    /** Our own start request to the head unit whose version was just answered, of this [model]. */
    private fun phoneStart(model: String?): PhoneStart {
        // This built-in Haval waits for the phone on the very first Bluetooth connection.
        val haval = !adapterOrder && isHavalHeadUnit(model)
        val delay = if (haval) {
            options.phoneStartDelayMs.takeIf { it in 1L..HAVAL_PHONE_START_DELAY_MS } ?: HAVAL_PHONE_START_DELAY_MS
        } else options.phoneStartDelayMs
        return PhoneStart(now(), delay, options.phoneStartRetryMs, options.phoneStartRetryLimitMs, options.phoneStartAnswerMs,
            patient = haval || options.waitsOutNotYet)
    }

    /** Offers [setup] to the listener: the move to TCP, or null when it declined. */
    private fun follow(setup: WppSetup): Negotiated? {
        if (!listener.onSetupInfo(setup)) {
            log.i("wireless: WifiSetupInfo not taken, carrying on over Bluetooth")
            return null
        }
        headUnitVersion = setup.version.major to setup.version.minor
        return Negotiated.MovingToTcp(setup)
    }

    /**
     * The port is not checked below WPP 4.5 (port 0 then fails at the TCP
     * connect) and wants one from 0 to 65535 from 4.5. One we cannot even dial is refused like a bad
     * address, which it reports in a WifiConnectionStatus.
     */
    private fun checkPort(port: Int, hasPort: Boolean) {
        if (port in 0..65535 && (hasPort || !headUnitAtLeast(4, 5))) return
        sendConnectionStatus(WppStatus.INVALID_HOST)
        throw fail("head unit sent an invalid port $port", WppStatus.INVALID_HOST)
    }

    /** Answers a WifiVersionRequest, always with SUCCESS, and returns the advertised head unit model. */
    private fun answerVersionRequest(payload: ByteArray): String? {
        val request = runCatching { WifiVersionRequest.parseFrom(payload) }.getOrNull()
        val model = request?.takeIf { it.hasCarInfo() }?.carInfo?.headUnitModel
        if (model != null) listener.onHeadUnitModel(model)
        if (request == null) {
            log.w("wireless: unparsable WifiVersionRequest (${payload.size} B), answering anyway")
        } else {
            val car = request.carInfo
            log.i("wireless: head unit WPP version ${request.major}.${request.minor}" +
                (if (request.hasCarInfo()) " car=\"${car.make} ${car.model}\" hu=\"${car.headUnitMake} ${car.headUnitModel}\"" else "") +
                (if (request.hasSupportedWifiChannelType()) " channelType=${request.supportedWifiChannelType}" else "") +
                (if (request.hasWppInfo()) " wpp_info=${request.wppInfo.ipAddress}:${request.wppInfo.port}" else ""))
        }
        if (request != null) headUnitVersion = request.major to request.minor
        if (request != null && request.hasWppInfo()) onWppInfo(request)
        // Always SUCCESS: refusing a version or the channels could stop head units that work today.
        // What the stricter rules would say is logged, for reports from cars that misbehave.
        val strict = versionStatus(request?.major ?: 0, request?.minor ?: 0, request?.supportedWifiChannelsList.orEmpty(), options.phoneWifiFrequencies())
        if (strict != WppStatus.SUCCESS) log.i("wireless: answering the version request with SUCCESS (stricter version and channel rules would answer $strict)")
        if (adapterOrder) {
            send(WppMessageId.VERSION_RESPONSE, WifiVersionResponse.newBuilder()
                .setMajor(6).setMinor(1).setStatus(WppStatus.SUCCESS).build().toByteArray())
            return model
        }
        // Gearhead's answer: echo the version, the device serial, phone_info and the Wi-Fi channel
        // type the head unit said it supports. Some strict OEM head units (e.g. Toyota, #46) withhold
        // the WifiStartRequest until they get a satisfactory response, not just a bare SUCCESS.
        val response = WifiVersionResponse.newBuilder()
            .setMajor(request?.takeIf { it.hasMajor() }?.major ?: 1)
            .setMinor(request?.takeIf { it.hasMinor() }?.minor ?: 0)
            .setStatus(WppStatus.SUCCESS)
        options.deviceSerial?.let { response.setDeviceSerial(it) }
        options.instanceId?.let { id ->
            response.setDeviceInfo(WppWifiDeviceInfo.newBuilder().setDeviceId(id).apply {
                options.deviceName?.let { deviceName = it }
                options.phoneBluetoothAddress?.takeIf { options.tcp != null && headUnitAtLeast(4, 0) }?.let { bluetoothAddress = it }
            })
        }
        request?.takeIf { it.hasSupportedWifiChannelType() }?.let { response.setSelectedWifiChannelType(it.supportedWifiChannelType) }
        // Over TCP, the token of the head unit's WifiSetupInfo shows it we are the phone it gave it to.
        // Sent to WPP 4.5+ head units only, in one response.
        val token = options.tcp?.setupToken
        if (token != null && !setupTokenSent && headUnitAtLeast(4, 5)) {
            response.setSetupToken(ByteString.copyFrom(token))
            setupTokenSent = true
            log.i("wireless: sending the setup token (${token.size} B)")
        }
        send(WppMessageId.VERSION_RESPONSE, response.build().toByteArray())
        startLinkPinger()
        return model
    }

    /** Reports the head unit's WPP-over-TCP endpoint where it would be kept. */
    private fun onWppInfo(request: WifiVersionRequest) {
        val car = request.carInfo
        val endpoint = WppEndpoint(request.wppInfo.ipAddress, request.wppInfo.port)
        when {
            !options.wppOverTcp -> log.i("wireless: the head unit offers WPP over TCP, not used")
            !keepsWppInfo(request.major, request.minor, car.make, car.headUnitModel, options.adapter) ->
                log.i("wireless: not keeping the WPP-over-TCP endpoint of a WPP ${request.major}.${request.minor} head unit " +
                    "(make \"${car.make}\")")
            else -> listener.onWppEndpoint(endpoint, WppVersion(request.major, request.minor))
        }
    }

    /**
     * Checks a WifiSetupInfo: a version from 4.5 (or none), a usable channel, usable credentials and
     * an endpoint that is an IPv4 literal with a port. Returns null, logged, when it fails one.
     */
    private fun setupInfo(payload: ByteArray): WppSetup? {
        val info = runCatching { WifiSetupInfo.parseFrom(payload) }.getOrNull()
            ?: return null.also { log.w("wireless: ignoring a malformed WifiSetupInfo (${payload.size} B)") }
        val version = WppVersion(info.major, info.minor)
        log.i("wireless: WifiSetupInfo from a WPP $version head unit")
        fun ignore(why: String): WppSetup? = null.also { log.w("wireless: ignoring the WifiSetupInfo: $why") }
        if (info.major != 0 && !version.atLeast(4, 5)) return ignore("WPP $version is below 4.5")
        val ap = info.accessPoint
        if (!channelsUsable(ap.supportedWifiChannelsList, options.phoneWifiFrequencies())) {
            return ignore("none of its Wi-Fi channels ${ap.supportedWifiChannelsList} is usable")
        }
        val credentials = credentials(ap.ssid, ap.password, ap.bssid, ap.securityMode, accessPointType = null,
            unquote = !version.atLeast(4, 5))
        unusable(credentials)?.let { return ignore(it) }
        val wpp = info.wppInfo
        if (!info.hasWppInfo() || !wpp.hasPort() || wpp.port !in 0..65535 || !IPV4.matches(wpp.ipAddress)) {
            return ignore("invalid WPP endpoint \"${wpp.ipAddress}\":${wpp.port}")
        }
        return WppSetup(WppEndpoint(wpp.ipAddress, wpp.port), credentials, info.setupToken.toByteArray(), version)
    }

    /**
     * Pings the head unit until the link ends, as Android Auto does after the version exchange (see
     * [Options.pingIntervalMs]); head units that send no WifiVersionRequest get none.
     */
    private fun startLinkPinger() {
        if (options.pingIntervalMs <= 0 || linkPinging || adapterOrder) return
        if (!pinged()) {
            log.i("wireless: not pinging the head unit (" + (if (options.phonePings == null) "its version" else "set for this car") + ")")
            return
        }
        linkPinging = true
        log.i("wireless: pinging the head unit every ${options.pingIntervalMs} ms")
        thread(name = "wpp-ping", isDaemon = true) {
            while (!linkEnded && !closed.get()) {
                Thread.sleep(options.pingIntervalMs)
                val ping = WifiPingRequest.newBuilder().setTimestamp(System.currentTimeMillis()).build()
                sendQuietly(WppMessageId.PING_REQUEST, ping.toByteArray())
            }
        }
    }

    private fun pinged(): Boolean = !adapterOrder && (options.phonePings ?: takesPings(headUnitVersion))

    /**
     * The credentials as the head unit sent them, when [parseCredentials] took quotes off them: the
     * join falls back to these if the unquoted ones fail.
     */
    private var quotedCredentials: WifiCredentials? = null

    private fun parseCredentials(payload: ByteArray): WifiCredentials {
        val info = parse("WifiInfoResponse") { WifiInfoResponse.parseFrom(payload) }
        val parsed = credentials(info.ssid, info.password, info.bssid, info.securityMode,
            accessPointType = if (info.hasAccessPointType()) info.accessPointType.number else null)
        quotedCredentials = if (parsed.ssid != info.ssid || parsed.password != info.password) {
            WifiCredentials(info.ssid, info.password, parsed.bssid, parsed.security, parsed.securityMode, parsed.accessPointType)
        } else {
            null
        }
        return parsed
    }

    private fun credentials(
        ssid: String,
        password: String,
        rawBssid: String,
        securityMode: Int,
        accessPointType: Int?,
        // One pair of surrounding double quotes is dropped from both for head units
        // below WPP 4.5 (or without a version request): some send them in Android's quoted form.
        unquote: Boolean = !headUnitAtLeast(4, 5),
    ): WifiCredentials {
        val bssid = rawBssid.trim().takeIf { MAC.matches(it) && it != "00:00:00:00:00:00" }
        if (rawBssid.isNotBlank() && bssid == null) log.w("wireless: ignoring a malformed BSSID (${rawBssid.length} characters)")
        return WifiCredentials(
            ssid = if (unquote) unquoted(ssid) else ssid,
            password = if (unquote) unquoted(password) else password,
            bssid = bssid?.uppercase(),
            security = WppSecurityMode.toSecurity(securityMode, password),
            securityMode = securityMode,
            accessPointType = accessPointType,
        )
    }

    /** Why the phone will not join with [credentials], or null if it will. */
    private fun unusable(credentials: WifiCredentials): String? = when {
        credentials.ssid.isEmpty() -> "head unit sent an empty SSID"
        credentials.security == WifiSecurity.UNSUPPORTED -> "unsupported Wi-Fi security mode ${credentials.securityMode}"
        // An open network (or one without a passphrase) lets anyone in range impersonate the head unit.
        credentials.security == WifiSecurity.OPEN -> "refusing an open Wi-Fi network (security mode ${credentials.securityMode})"
        credentials.password.isEmpty() -> "head unit sent no Wi-Fi passphrase"
        else -> null
    }

    // ---- phase 2: join the network ----

    private fun join(credentials: WifiCredentials): JoinResult.Joined {
        val invalid = unusable(credentials)
        val result = if (invalid != null) {
            JoinResult.Failed(WppStatus.WIFI_INCORRECT_CREDENTIALS, invalid)
        } else {
            val keepalive = Keepalive().also { it.start() }
            try {
                val first = connectWifi(credentials)
                val quoted = quotedCredentials
                // The quotes may be part of the real name or passphrase: try them as sent, once.
                if (first is JoinResult.Failed && quoted != null && first.status != WppStatus.PHONE_WIFI_DISABLED && !closed.get()) {
                    log.w("wireless: joining without the quotes failed (${first.message}), trying the credentials as sent")
                    connectWifi(quoted)
                } else {
                    first
                }
            } finally {
                keepalive.stop()
            }
        }
        ensureOpen()
        return when (result) {
            is JoinResult.Joined -> {
                log.i("wireless: joined the car's network as ${result.localAddress ?: "?"} (gateway ${result.gateway ?: "?"})")
                result
            }
            is JoinResult.Failed -> {
                // Only type 6 means "the phone could not get onto the network"; a failed type 7
                // would tell the head unit its endpoint was refused.
                sendConnectionStatus(result.status)
                Thread.sleep(FAIL_LINGER_MS) // let the status leave before the caller drops the link
                throw fail("could not join \"${credentials.ssid}\": ${result.message}", result.status,
                    joinFailed = result.status == WppStatus.WIFI_NETWORK_UNAVAILABLE)
            }
        }
    }

    private fun connectWifi(credentials: WifiCredentials): JoinResult =
        try {
            listener.connectWifi(credentials)
        } catch (e: Exception) {
            log.w("wireless: joining the car's network threw", e)
            JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, e.message ?: e.toString())
        }

    /** Pings the head unit while [Listener.connectWifi] blocks. */
    private inner class Keepalive {
        private val stopped = CountDownLatch(1)

        fun start() {
            if (options.keepaliveIntervalMs <= 0 || linkPinging || !pinged()) return
            thread(name = "wpp-keepalive", isDaemon = true) {
                while (!stopped.await(options.keepaliveIntervalMs, TimeUnit.MILLISECONDS) && !linkEnded && !closed.get()) {
                    val ping = WifiPingRequest.newBuilder().setTimestamp(System.currentTimeMillis()).build()
                    sendQuietly(WppMessageId.PING_REQUEST, ping.toByteArray())
                }
            }
        }

        fun stop() = stopped.countDown()
    }

    // ---- phase 3: keep the link while the session runs ----

    /** Holds the link to the AAP server at [port] (on the head unit's network) until it ends. */
    private fun hold(port: Int) {
        while (true) {
            when (val event = inbox.take()) {
                is Inbound.End -> {
                    if (!closed.get()) log.i("wireless: head unit closed the Bluetooth link" + (event.error?.let { " ($it)" } ?: ""))
                    return
                }
                is Inbound.AcceptStart -> {
                    sendQuietly(WppMessageId.START_RESPONSE, startResponse(null, WppStatus.SUCCESS))
                    Thread.sleep(FAIL_LINGER_MS) // let the answer leave before the caller drops the link
                    return
                }
                is Inbound.Message -> when {
                    event.frame.id == WppMessageId.INFO_RESPONSE -> log.d("wireless: late ${event.frame}")
                    restartsSetup(event.frame, port) -> {
                        log.w("wireless: the head unit sent ${WppMessageId.name(event.frame.id)} again before the TCP connection was up")
                        throw WirelessBootstrapException(SETUP_RESTARTED, WppStatus.WIFI_NETWORK_UNAVAILABLE, setupRestarted = true)
                    }
                    event.frame.id == WppMessageId.START_REQUEST && inSession() -> onStartRequest(event.frame)
                    event.frame.id == WppMessageId.VERSION_REQUEST && afterSession -> answerVersionRequest(event.frame.payload)
                    else -> onOtherMessage(event.frame)
                }
            }
        }
    }

    /**
     * Whether [frame] starts the head unit's setup over while the phone is still connecting to the
     * AAP server at [port]: a WifiVersionRequest, or a WifiStartRequest for another port (the same
     * one again changes nothing). Once [sessionConnected], never: the session runs, and both are
     * ignored as before.
     */
    private fun restartsSetup(frame: WppFrame, port: Int): Boolean {
        val newSetup = when (frame.id) {
            WppMessageId.VERSION_REQUEST -> true
            WppMessageId.START_REQUEST -> runCatching { WifiStartRequest.parseFrom(frame.payload).port }.getOrNull()?.let { it != port } == true
            else -> false
        }
        if (!newSetup) return false
        return synchronized(sessionLock) {
            if (!sessionUp) setupRestarted = true
            setupRestarted
        }
    }

    private fun inSession() = synchronized(sessionLock) { sessionUp }

    private fun onStartRequest(frame: WppFrame) {
        val request = runCatching { WifiStartRequest.parseFrom(frame.payload) }.getOrNull()
            ?: return log.w("wireless: ignoring a malformed WifiStartRequest (${frame.payload.size} B)")
        val reason = if (request.hasReason()) request.reason else null
        log.i("wireless: WifiStartRequest ${if (afterSession) "after" else "during"} the session (${WppStartReason.name(reason)})")
        listener.onStartRequest(reason)
    }

    /** Messages that do not drive the exchange; pings never get here (see [readLoop]). */
    private fun onOtherMessage(frame: WppFrame) {
        when (frame.id) {
            WppMessageId.PING_RESPONSE -> log.d("wireless: ping answered")
            WppMessageId.CONNECTION_REJECTION -> {
                val reason = runCatching { WifiConnectionRejection.parseFrom(frame.payload).reason }.getOrNull()
                if (options.tcp != null && (reason == WppRejectionReason.MOBILE_DEVICE_ID_NOT_FOUND || reason == WppRejectionReason.INVALID_SETUP_TOKEN)) {
                    listener.onRejected(reason)
                }
                if (state == State.READY) log.w("wireless: head unit sent a connection rejection (reason $reason)")
                else throw fail("head unit rejected the connection (reason $reason)", WppStatus.INSTRUCT_USER_TO_CHECK_THE_PHONE)
            }
            WppMessageId.START_REQUEST, WppMessageId.VERSION_REQUEST ->
                log.w("wireless: ignoring ${WppMessageId.name(frame.id)} during the session")
            else -> log.i("wireless: ignoring $frame")
        }
    }

    // ---- I/O ----

    private fun readLoop() {
        var error: Throwable? = null
        try {
            while (true) {
                val frame = readWppFrame(input) ?: break
                log.d("wireless: <- $frame")
                // Possibly a desynchronised stream; accepted anyway, so head units that send such frames keep working.
                if (frame.payload.size > WPP_MAX_PAYLOAD) log.w("wireless: unusually long frame from the head unit: $frame")
                if (frame.id == WppMessageId.PING_REQUEST) {
                    // Answered here so pings are answered even while connectWifi() blocks.
                    sendQuietly(WppMessageId.PING_RESPONSE, frame.payload)
                } else {
                    inbox.offer(Inbound.Message(frame))
                }
            }
        } catch (e: IOException) {
            if (!closed.get()) error = e
        }
        linkEnded = true
        inbox.offer(Inbound.End(error))
    }

    private fun send(id: Int, payload: ByteArray) {
        if (linkEnded) throw IOException("link closed")
        synchronized(writeLock) {
            val waitMs = (lastWriteNs + options.frameGapMs * 1_000_000 - System.nanoTime()) / 1_000_000
            if (lastWriteNs != 0L && waitMs > 0) Thread.sleep(waitMs)
            log.d("wireless: -> ${WppMessageId.name(id)} (${payload.size} B)")
            writeWppFrame(output, id, payload)
            lastWriteNs = System.nanoTime()
        }
    }

    /** Sends unless the link is gone; for messages whose loss must not end the bootstrap. */
    private fun sendQuietly(id: Int, payload: ByteArray) {
        if (linkEnded || closed.get()) return
        try {
            send(id, payload)
        } catch (e: IOException) {
            if (!closed.get()) log.w("wireless: could not send ${WppMessageId.name(id)}: $e")
        }
    }

    /** The answer to a WifiStartRequest. Before the join there is no address to give, which head units only log. */
    private fun answerStart() =
        sendQuietly(WppMessageId.START_RESPONSE, startResponse(options.tcp?.joined?.localAddress, WppStatus.SUCCESS))

    private fun startResponse(localAddress: String?, status: Int): ByteArray =
        WifiStartResponse.newBuilder()
            // "the address it will connect from" (open-headunit); head units only log it
            .apply { if (localAddress != null) ipAddress = localAddress }
            .setStatus(Status.forNumber(status) ?: Status.STATUS_WIFI_NETWORK_UNAVAILABLE)
            .build().toByteArray()

    /**
     * Reports how joining the network went, with an error_message only for
     * [WppStatus.PHONE_WIFI_DISABLED]: a text the head unit may show the driver (so never our
     * internal error text). Not over TCP from WPP 4.5 on: the phone being there says it.
     */
    private fun sendConnectionStatus(status: Int) {
        if (options.tcp != null && headUnitAtLeast(4, 5)) return
        val message = if (status == WppStatus.PHONE_WIFI_DISABLED) PHONE_WIFI_DISABLED_MESSAGE else null
        val payload = WifiConnectionStatus.newBuilder()
            .setStatus(Status.forNumber(status) ?: Status.STATUS_WIFI_NETWORK_UNAVAILABLE)
            .apply { if (message != null) errorMessage = message }
            .build().toByteArray()
        sendQuietly(WppMessageId.CONNECTION_STATUS, payload)
    }

    private inline fun <T> parse(what: String, block: () -> T): T =
        try {
            block()
        } catch (e: InvalidProtocolBufferException) {
            throw fail("malformed $what from the head unit", cause = e)
        }

    private fun ensureOpen() {
        if (closed.get()) throw WirelessBootstrapException("wireless bootstrap cancelled")
    }

    private fun fail(
        message: String, status: Int = WppStatus.WIFI_NETWORK_UNAVAILABLE, cause: Throwable? = null,
        noStartRequest: Boolean = false, joinFailed: Boolean = false,
    ) =
        WirelessBootstrapException(message, status, cause, whileNegotiating = state == State.NEGOTIATING, noStartRequest = noStartRequest,
            joinFailed = joinFailed)
            .also { log.e("wireless: $message", cause) }

    private fun now() = System.nanoTime() / 1_000_000

    /** Whether the head unit's WifiVersionRequest announced at least WPP [major].[minor]. */
    private fun headUnitAtLeast(major: Int, minor: Int): Boolean {
        val (m, n) = headUnitVersion ?: return false
        return m > major || (m == major && n >= minor)
    }

    companion object {
        private const val HAVAL_PHONE_START_DELAY_MS = 1_000L

        fun isHavalHeadUnit(model: String?): Boolean = model.equals("GWMV3.5GWM202401Oversea", ignoreCase = true)

        private val MAC = Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$")
        private val IPV4 = Regex("^((25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])\\.){3}(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])$")

        /** Car makes whose WPP 4.1 head units run WPP over TCP (case-insensitive substrings). */
        private val WPP_TCP_4_1_MAKES = listOf("google", "gmc", "buick", "cadillac", "chevrolet", "chevy", "bmw")

        /**
         * Whether a head unit's wpp_info is kept (and so runs WPP over TCP with it next
         * time): always for a wireless adapter or a head_unit_model marked "[AAR]", from WPP 4.2, at 4.1
         * only for the makes of [WPP_TCP_4_1_MAKES], never below.
         */
        internal fun keepsWppInfo(major: Int, minor: Int, make: String, headUnitModel: String, adapter: Boolean): Boolean = when {
            adapter || "[AAR]" in headUnitModel -> true
            major < 4 || (major == 4 && minor < 1) -> false
            major > 4 || minor >= 2 -> true
            else -> WPP_TCP_4_1_MAKES.any { make.contains(it, ignoreCase = true) }
        }

        /**
         * Whether a head unit of this WPP version (major to minor, null when it sent none) is pinged, unless
         * [Options.phonePings] says: all but the very first version. A head unit of that one closes the link right
         * after the setup and ends every session some 10 s later with the pings on (#293, #463).
         */
        internal fun takesPings(version: Pair<Int, Int>?): Boolean = version != 1 to 0

        /** How long a last message gets to leave before the link is dropped. */
        private const val FAIL_LINGER_MS = 300L

        /** The messages of a head unit that does its setup over this link, see [Options.loneSetupInfoWaitMs]. */
        private val RFCOMM_SETUP = setOf(WppMessageId.VERSION_REQUEST, WppMessageId.START_REQUEST, WppMessageId.INFO_RESPONSE)

        /** [Options.loneSetupInfoWaitMs]: the head units seen hang up 8 to 10 s after their WifiSetupInfo. */
        const val LONE_SETUP_INFO_WAIT_MS = 3_000L

        /** The reason of a [WirelessBootstrapException.setupRestarted] failure. */
        const val SETUP_RESTARTED = "the head unit restarted its wireless setup"

        /** First-message timeout on the first try with an adapter (see [isDongle]). */
        const val DONGLE_FIRST_MESSAGE_TIMEOUT_MS = 3_700L
        private val DONGLE_NAMES = listOf("Intercooler", "AndroidAuto-")

        /**
         * Whether a head unit's Bluetooth name marks a wireless adapter, by the adapters' usual
         * names (case-sensitive substrings). It gives those a short first-message
         * timeout on the first try only ([DONGLE_FIRST_MESSAGE_TIMEOUT_MS]): a quick redial helps an
         * adapter that missed the first connection.
         */
        fun isDongle(bluetoothName: String?): Boolean = bluetoothName != null && DONGLE_NAMES.any { it in bluetoothName }

        /**
         * [Options.phoneStartDelayMs] outside of tests: a head unit gets 5 s to start by itself before we ask. Those
         * that do take 4 s at most in the logs so far, but for one (#232), which takes our request well.
         */
        const val PHONE_START_DELAY_MS = 5_000L

        /** error_message of WifiConnectionStatus(PHONE_WIFI_DISABLED), meant for the driver. */
        internal const val PHONE_WIFI_DISABLED_MESSAGE = "Turn on Wi-Fi on your phone to use wireless Android Auto"

        /**
         * The WifiVersionResponse.status stricter version rules would give, only logged (we always
         * answer SUCCESS): a request without a version (major 0) and WPP 1 and 4 to 6 pass, 2, 3
         * and 7+ get NO_COMPATIBLE_VERSION, and below 4.5 one of the head unit's channels must be
         * usable (see [channelsUsable]) or it is NO_SUPPORTED_WIFI_CHANNELS.
         */
        internal fun versionStatus(major: Int, minor: Int, headUnitChannels: List<Int>, phoneFrequencies: Set<Int>?): Int = when {
            major == 0 -> WppStatus.SUCCESS
            major != 1 && major !in 4..6 -> WppStatus.NO_COMPATIBLE_VERSION
            major > 4 || (major == 4 && minor >= 5) -> WppStatus.SUCCESS
            !channelsUsable(headUnitChannels, phoneFrequencies) -> WppStatus.NO_SUPPORTED_WIFI_CHANNELS
            else -> WppStatus.SUCCESS
        }

        /** [s] without one pair of surrounding double quotes. */
        internal fun unquoted(s: String): String =
            if (s.length > 1 && s.startsWith('"') && s.endsWith('"')) s.substring(1, s.length - 1) else s

        /**
         * The channel check of WifiVersionRequest.supported_wifi_channels: passes if any entry is
         * one the phone's Wi-Fi can use, below 2400 (channel numbers, not frequencies: not
         * checkable) or exactly 5000 (a placeholder some head units send). So a head unit that lists
         * no channel fails it, unless the phone's frequencies are unknown (null): then it passes.
         */
        internal fun channelsUsable(headUnitChannels: List<Int>, phoneFrequencies: Set<Int>?): Boolean =
            phoneFrequencies == null || headUnitChannels.any { it < 2400 || it == 5000 || it in phoneFrequencies }

        /**
         * Every frequency (MHz) of the Wi-Fi bands a phone supports, for [Options.phoneWifiFrequencies]:
         * apps only learn the bands, not which channels the phone may use where it is.
         */
        fun bandFrequencies(band24GHz: Boolean, band5GHz: Boolean, band6GHz: Boolean): Set<Int> = buildSet {
            if (band24GHz) addAll(2400..2500)
            if (band5GHz) addAll(5150..5895)
            if (band6GHz) addAll(5925..7125)
        }
    }
}
