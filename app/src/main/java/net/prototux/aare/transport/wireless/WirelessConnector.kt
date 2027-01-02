package net.prototux.aare.transport.wireless

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.net.InetAddresses
import android.net.Network
import android.os.Build
import android.os.ParcelUuid
import android.system.ErrnoException
import android.system.OsConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.aap.PinStore
import net.prototux.aare.aap.Promise
import net.prototux.aare.aap.SocketTransport
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.concurrentSet
import net.prototux.aare.aap.wireless.AA_WIRELESS_UUID
import net.prototux.aare.aap.wireless.JoinResult
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WppCertificateRefusedException
import net.prototux.aare.aap.wireless.WirelessBootstrap
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.aap.wireless.WppEndpoint
import net.prototux.aare.aap.wireless.WppSetup
import net.prototux.aare.aap.wireless.WppStatus
import net.prototux.aare.aap.wireless.WppTls
import net.prototux.aare.aap.wireless.WppVersion
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import net.prototux.aare.car.CarProtocols

/**
 * Wireless connection setup failed; [message] says at which step. [quickTry]: it was an adapter's
 * quick first try (see [WirelessBootstrap.isDongle]), which is meant to be redialled at once.
 */
class WirelessException(
    message: String,
    cause: Throwable? = null,
    val quickTry: Boolean = false,
    /** Nothing on the head unit took the Bluetooth connection: often it hasn't finished starting up. */
    val serviceUnreachable: Boolean = false,
    /** On the head unit's network, but its projection server took none of the TCP connections. */
    val serverUnreachable: Boolean = false,
) : IOException(message, cause)

/** Runtime permissions the user has not granted (yet). Request [missing] and try again. */
/**
 * Android refused to bind AARE's socket to the head unit's Wi-Fi network: a VPN that doesn't let
 * apps use another network than its own (no bypass) is the usual reason. Excluding the car's
 * address range from the VPN doesn't help then; excluding AARE from the VPN app does.
 */
class WirelessVpnBlockedException(cause: Throwable) : IOException(
    "the phone's VPN doesn't let AARE use the car's Wi-Fi (${cause.message}): add AARE to the VPN app's " +
        "excluded apps (split tunnelling), or turn the VPN off", cause)

class WirelessPermissionException(val missing: List<String>) :
    SecurityException("wireless Android Auto needs the permission(s): ${missing.joinToString { it.substringAfterLast('.') }}")

/**
 * Wireless Android Auto, phone side: Bluetooth RFCOMM to the head unit's Android Auto service,
 * the [WirelessBootstrap] exchange over it, joining the head unit's Wi-Fi, then a TCP connection
 * to its AAP server. The phone is the client at every step. The head unit must be bonded (paired)
 * and is usually already connected for calls (HFP) when this runs.
 *
 * With [Options.wppTcp], on Android 11+, a head unit that offered WPP over TCP gets the same exchange
 * over TLS on its network instead (see [WppTcpConfigs], docs/decisions.md).
 */
@SuppressLint("MissingPermission") // every entry point calls requirePermissions()
class WirelessConnector(context: Context, private val log: AapLog, private val options: Options = Options()) {

    class Options(
        val rfcommAttempts: Int = 3,
        /** Joining the head unit's network, including the time the user takes to approve it. */
        val joinTimeoutMs: Long = 40_000,
        /**
         * Joining a stored network for WPP over TCP: short, since Bluetooth is the way back when the
         * car's access point is not there. A network from a WifiSetupInfo gets [joinTimeoutMs].
         */
        val tcpJoinTimeoutMs: Long = 10_000,
        /** Gearhead: 10 s, 3 tries. The head unit's server may come up a bit after its Wi-Fi. */
        val tcpConnectTimeoutMs: Int = 10_000,
        val tcpAttempts: Int = 3,
        /** Pin the BSSID the head unit sent: lets Android skip the approval dialog next time. */
        val matchBssid: Boolean = true,
        val bootstrap: WirelessBootstrap.Options = WirelessBootstrap.Options(),
        /**
         * Runs right before the Wi-Fi network request (Android 10+), e.g. to have it approved without
         * Android's dialog; the handle it returns is closed once the request is answered.
         */
        val preApproveWifi: ((WifiCredentials) -> AutoCloseable?)? = null,
        /** Wait for the head unit's network to show up in a scan before requesting it (vehicles.json `changingWifi`). */
        val awaitWifiScan: Boolean = false,
        /** What WPP over TCP needs; null runs WPP over RFCOMM only. */
        val wppTcp: WppTcp? = null,
    )

    /**
     * WPP over TCP's TLS: [identity] is the phone certificate of the AAP session (also used for the
     * same), [pins] the trusted head unit certificates (see [WppTls]). [onUntrusted] gets a head unit
     * certificate the phone refused, for the user to trust (from the attempt's thread); the attempt
     * carries on over Bluetooth meanwhile. [always]: the driver's setting, which keeps where a head
     * unit serves it and starts there the next time. Without it nothing is stored or counted, and
     * only a head unit that offers no other way gets it ([WirelessBootstrap.Options.loneSetupInfoWaitMs]).
     */
    class WppTcp(val identity: () -> PhoneIdentity, val pins: PinStore, val always: Boolean = true, val onUntrusted: (UntrustedCar) -> Unit = {})

    private val context = context.applicationContext
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val tcpConfigs = WppTcpConfigs(this.context)
    /** WPP over TCP runs from Android 11 on only. */
    private val canRunTcp = options.wppTcp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    private val wppOverTcp = canRunTcp && options.wppTcp?.always == true

    /**
     * Bonded devices that publish the Android Auto wireless service. Devices whose services are
     * not known yet get an SDP query (answered later by ACTION_UUID), so a head unit paired a
     * moment ago may only show up on the next call; [refresh] queries every bonded device, for
     * head units that enabled wireless after pairing (phones cache SDP results).
     */
    fun findHeadUnits(refresh: Boolean = false): List<BluetoothDevice> {
        requirePermissions(bluetoothPermissions())
        val adapter = adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices.orEmpty().filter { device ->
            if (refresh) {
                WirelessAutoStarter.recordSdpQuery(context, device.address, pending = true)
                device.fetchUuidsWithSdp()
            } else {
                WirelessAutoStarter.querySdpIfNeeded(context, device, log, "scan", connected = false)
            }
            CarProtocols(context).isCar(device)
        }
    }

    /**
     * Bonded head units offering wireless Android Auto that are already connected over Bluetooth.
     * For the case where the car was connected before AARE could react to the ACL-connect
     * broadcast (#56): we can't wait for an edge that already passed, so we look at the current
     * state. Connected devices whose UUIDs are missing get a throttled SDP query so ACTION_UUID
     * can start the session a moment later.
     */
    @SuppressLint("MissingPermission")
    fun findConnectedHeadUnits(): List<BluetoothDevice> {
        requirePermissions(bluetoothPermissions())
        val adapter = adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        val connected = adapter.bondedDevices.orEmpty().filter { isConnected(it) }
        return connected.filter { device ->
            val uuids = runCatching { device.uuids }.getOrNull()
            if (CarProtocols(context).isCar(device)) {
                log.i("wireless: probe found connected head unit ${WirelessAutoStarter.deviceLabel(device)} uuids=${WirelessAutoStarter.formatUuids(uuids)}")
                true
            } else {
                val sdp = WirelessAutoStarter.querySdpIfNeeded(context, device, log, "probe", connected = true)
                if (!sdp) {
                    log.i("wireless: probe skipping ${WirelessAutoStarter.deviceLabel(device)} uuids=${WirelessAutoStarter.formatUuids(uuids)} sdp=skipped")
                }
                false
            }
        }
    }

    /**
     * Connects to [device] and returns the AAP byte pipe. Cancelling the coroutine aborts the
     * attempt and releases everything it set up. Must run while the app is in the foreground (an
     * activity or a foreground service): Android refuses Wi-Fi requests from background apps.
     */
    suspend fun connect(device: BluetoothDevice): Transport {
        val attempt = Attempt(device)
        val result = CompletableDeferred<Transport>()
        thread(name = "aa-wireless-connect", isDaemon = true) {
            try {
                result.complete(attempt.run())
            } catch (t: Throwable) {
                result.completeExceptionally(t)
            }
        }
        try {
            return result.await()
        } catch (e: CancellationException) {
            attempt.abort()
            throw e
        }
    }

    /** Blocking variant of [connect], for callers that already have a worker thread. */
    fun connectBlocking(device: BluetoothDevice): Transport = Attempt(device).run()

    /** Permissions [connect] needs on this Android version; the UI can request the missing ones. */
    fun requiredPermissions(): List<String> = bluetoothPermissions() + wifiPermissions()

    fun missingPermissions(): List<String> = requiredPermissions().filter { !granted(it) }

    /** The link the last [connect] was set up over, as long as its session runs. */
    @Volatile var setupLink: SetupLink? = null
        private set

    /**
     * Whether the head unit took this connector's very first Bluetooth dial and said where to go on.
     * Null while that isn't known, and for one that was cancelled.
     */
    @Volatile var firstDialWorked: Boolean? = null
        private set

    /** Whether a connection to [device] begins with a Bluetooth dial, rather than on its stored network. */
    fun dialsBluetooth(device: BluetoothDevice): Boolean = !wppOverTcp || tcpConfigs.get(device.address) == null

    /** A wireless adapter got its one quick first try (see [WirelessBootstrap.isDongle]); for this connector's attempts. */
    private val dongleQuickTryUsed = AtomicBoolean(false)

    /**
     * Head units (Bluetooth addresses) that answered our version response, then sent no
     * WifiStartRequest before the message timeout: this connector's redials to them ask for one for
     * as long as it takes (see [asking]).
     */
    private val waitingForPhone: MutableSet<String> = concurrentSet()

    // ---- one connection attempt ----

    /** How a [WirelessBootstrap] run ended for the connector. */
    private sealed interface Outcome {
        class Ready(val ip: String, val port: Int) : Outcome
        class MovingToTcp(val setup: WppSetup) : Outcome
    }

    private inner class Attempt(private val device: BluetoothDevice) {
        private val aborted = AtomicBoolean(false)
        @Volatile private var rfcomm: BluetoothSocket? = null
        @Volatile private var bootstrap: WirelessBootstrap? = null
        /** The link [bootstrap] runs on, which may stay when the session ends. */
        @Volatile private var wppLink: SetupLink? = null
        @Volatile private var network: HeadUnitNetwork? = null
        /** The TLS socket of WPP over TCP. */
        @Volatile private var wpp: Socket? = null
        @Volatile private var tcp: Socket? = null
        @Volatile private var transport: Transport? = null
        /** WPP over TCP failed in this attempt: a WifiSetupInfo on the Bluetooth link that follows is declined. */
        @Volatile private var tcpFailed = false
        /** Why WPP over TCP failed with a head unit that offered nothing else ([WppTcp.always] off). */
        private var onlyWayFailed: Exception? = null
        /**
         * The head unit started its setup over while the TCP connect ran: on which exchange, and how
         * it ended. Only counts while that exchange is the current one ([bootstrap]): one over TCP
         * that failed this way must not stop the Bluetooth one after it.
         */
        @Volatile private var setupRestart: Pair<WirelessBootstrap, WirelessBootstrapException>? = null
        /** This attempt is an adapter's quick first try (see [bootstrapOptions]). */
        private var quickTry = false
        private var headUnitModel: String? = null

        private fun dialWent(well: Boolean) {
            if (firstDialWorked == null && !aborted.get()) firstDialWorked = well
        }

        fun run(): Transport {
            requirePermissions(requiredPermissions())
            val adapter = adapter ?: throw WirelessException("this phone has no Bluetooth")
            if (!adapter.isEnabled) throw WirelessException("Bluetooth is turned off")
            // A secure RFCOMM connect to an unbonded device starts pairing, and the session trusts the head
            // unit's certificate on first use because the user bonded it. BONDING: the user is pairing it now.
            if (device.bondState == BluetoothDevice.BOND_NONE) {
                throw WirelessException("${device.address} is not paired: pair the head unit in Bluetooth settings first")
            }
            try {
                // A head unit with a stored TCP configuration gets WPP over TCP, no RFCOMM.
                if (wppOverTcp) tcpConfigs.get(device.address)?.let { config -> overTcp(config)?.let { return it } }
                // Over RFCOMM; a second run after a WifiSetupInfo whose TCP attempt failed, which then
                // carries on over RFCOMM (its next WifiSetupInfo in this attempt is declined, see onSetupInfo).
                repeat(2) {
                    val socket = openRfcomm(adapter)
                    val net = newNetwork(options.joinTimeoutMs)
                    when (val outcome = bootstrap(socket.inputStream, socket.outputStream, net, link = null)) {
                        is Outcome.Ready -> return aap(net, outcome.ip, outcome.port)
                        is Outcome.MovingToTcp -> {
                            // The bootstrap closed RFCOMM and joined nothing; start over on TCP at once.
                            runCatching { socket.close() }
                            net.release()
                            val setup = outcome.setup
                            val config = WppTcpConfig(setup.endpoint, setup.credentials, setup.version, fromSetupInfo = true)
                            if (wppOverTcp) tcpConfigs.put(device.address, config)
                            overTcp(config, setup)?.let { return it }
                            log.w("wireless: WPP over TCP failed after the head unit asked for it; Bluetooth again")
                        }
                    }
                }
                throw WirelessException("the head unit asked for WPP over TCP again after it failed")
            } catch (e: Throwable) {
                // Only an outside abort turns the worker's socket errors into "cancelled": read it before marking.
                val wasAborted = aborted.getAndSet(true)
                // Not abort(): if it already ran, it missed what this thread opened after it (between a
                // checkNotAborted() and the field write), and every such path ends here.
                releaseAll()
                if (wasAborted && e !is WirelessException) throw WirelessException("cancelled", e)
                // The second Bluetooth link got nowhere either: the TCP failure before it is the one to tell and to go by.
                val why = onlyWayFailed?.takeIf { !wasAborted && noSetupOverBluetooth(e) } ?: e
                if (quickTry && !wasAborted) throw WirelessException(why.message ?: "wireless quick first try failed", why, quickTry = true)
                throw why
            }
        }

        /** Stops the attempt and releases everything it opened. Idempotent. */
        fun abort() {
            if (aborted.compareAndSet(false, true)) releaseAll()
        }

        /**
         * Releases TCP, the WPP link (RFCOMM or TLS; not one that is [kept][SetupLink.keep]) and the
         * network request (last, so a blocked join() wakes up). Safe to call more than once: every
         * close is idempotent.
         */
        private fun releaseAll() {
            transport?.let { runCatching { it.close() } }
            tcp?.let { runCatching { it.close() } }
            if (wppLink?.kept != true) {
                bootstrap?.close()
                wpp?.let { runCatching { it.close() } }
                rfcomm?.let { runCatching { it.close() } }
            }
            network?.release()
        }

        private fun newNetwork(timeoutMs: Long) = HeadUnitNetwork(context, log, timeoutMs, options.matchBssid, options.preApproveWifi,
            awaitScan = options.awaitWifiScan).also { network = it }

        /** The AAP connection on the head unit's network, once WPP told us where. */
        private fun aap(net: HeadUnitNetwork, ip: String, port: Int): Transport {
            val headUnitNetwork = net.network ?: throw WirelessException("lost the head unit's network")
            val tcpSocket = connectTcp(headUnitNetwork, ip, port) { tcp = it }
            // From here a new request from the head unit is ignored again, unless it came first.
            if (bootstrap?.sessionConnected() == false) {
                runCatching { tcpSocket.close() }
                throw setupRestarted()
            }
            val name = "wifi \"${net.ssid}\" $ip:$port (${runCatching { device.name }.getOrNull() ?: device.address})"
            val t = WirelessTransport(SocketTransport(tcpSocket, name), ::abort)
            transport = t
            // A dead Wi-Fi link otherwise only shows up as a TCP timeout much later.
            net.loss.then { t.close() }
            // Gone before the session could begin: a failed link like any other, and tried again like one.
            if (net.loss.happened) throw WirelessException("lost the head unit's network", serverUnreachable = true)
            if (aborted.get()) throw WirelessException("cancelled")
            setupLink = wppLink
            log.i("wireless: connected, $name")
            return t
        }

        /**
         * WPP over TCP: join the stored network, TLS to the head unit's WPP
         * server, the WPP exchange there, then AAP on the same network. Returns null when it failed:
         * the failure counts against TCP with this head unit (see [WppTcpConfigs]), except a
         * certificate the user has not trusted yet, a network from a WifiSetupInfo that wasn't
         * joined and without [WppTcp.always], and the caller goes on over RFCOMM. [justSent]: the
         * WifiSetupInfo [config] is from, when the head unit sent it in this attempt.
         */
        private fun overTcp(config: WppTcpConfig, justSent: WppSetup? = null): Transport? {
            val tls = options.wppTcp ?: return null
            log.i("wireless: WPP over TCP with this head unit: $config")
            // Bluetooth isn't the way back for a head unit that offers only this: time enough to approve its network.
            val net = newNetwork(if (config.fromSetupInfo) options.joinTimeoutMs else options.tcpJoinTimeoutMs)
            val joined = when (val result = net.join(config.credentials)) {
                is JoinResult.Joined -> result
                is JoinResult.Failed -> {
                    checkNotAborted()
                    val why = WirelessBootstrapException("could not join its network: ${result.message}", result.status,
                        joinFailed = result.status == WppStatus.WIFI_NETWORK_UNAVAILABLE)
                    // Often just the car's access point coming up slowly: one more strike, not the end of TCP.
                    if (config.fromSetupInfo) setupNetworkNotJoined(why, justSent != null) else countTcpFailure(config, why)
                    net.release()
                    network = null
                    return null
                }
            }
            try {
                val headUnitNetwork = net.network ?: throw WirelessException("lost the head unit's network")
                // 0.0.0.0: the head unit's server is its network's DHCP server.
                val host = config.endpoint.ip.takeUnless { it == "0.0.0.0" } ?: joined.dhcpServer ?: joined.gateway
                    ?: throw WirelessException("the head unit's network has no DHCP server for its WPP endpoint 0.0.0.0")
                val raw = connectTcp(headUnitNetwork, host, config.endpoint.port) { wpp = it }
                // Small frames that each want an answer: no Nagle delay.
                runCatching { raw.tcpNoDelay = true }
                checkNotAborted()
                // Its own pin key: the head unit's WPP certificate need not be its AAP one. Never trusted on
                // first use: the user trusts it from the "New head unit" notification (onUntrusted).
                val socket = WppTls.serve(raw, tls.identity(), tls.pins, WPP_PIN_PREFIX + device.address)
                wpp = socket
                log.i("wireless: WPP over TLS (${socket.session.protocol}) with $host:${config.endpoint.port}")
                return when (val outcome = bootstrap(socket.inputStream, socket.outputStream, net, WirelessBootstrap.TcpLink(joined, justSent?.setupToken), config)) {
                    is Outcome.Ready -> aap(net, outcome.ip, outcome.port).also { tcpConfigs.succeeded(device.address) }
                    is Outcome.MovingToTcp -> throw WirelessException("unexpected WifiSetupInfo over TCP")
                }
            } catch (e: Exception) {
                // The VPN stops the Bluetooth way just the same, and says nothing about this head unit.
                if (aborted.get() || e is WirelessVpnBlockedException) throw e
                if (e is WppCertificateRefusedException) {
                    // Waiting for the user, not a failure of TCP: the configuration stays, the next connection tries again.
                    tcpFailed = true
                    if (!wppOverTcp) onlyWayFailed = e
                    log.w("wireless: WPP over TCP: ${e.message}; trust it from the notification, trying Bluetooth")
                    tls.onUntrusted(e.refusal)
                } else {
                    countTcpFailure(config, e)
                }
                bootstrap?.close()
                transport?.let { runCatching { it.close() } }
                listOfNotNull(tcp, wpp).forEach { runCatching { it.close() } }
                net.release()
                bootstrap = null; wppLink = null; transport = null; tcp = null; wpp = null; network = null
                return null
            }
        }

        /**
         * The network of a WifiSetupInfo wasn't joined, which says nothing about TCP with its head unit:
         * nothing is counted, and where it serves TCP is forgotten, for its next WifiSetupInfo to say anew.
         * One in this same attempt is only taken when what failed was stored, not [justSent].
         */
        private fun setupNetworkNotJoined(why: Exception, justSent: Boolean) {
            if (wppOverTcp) tcpConfigs.drop(device.address)
            if (justSent) {
                tcpFailed = true
                onlyWayFailed = why
            }
            log.w("wireless: WPP over TCP: ${why.message}; trying Bluetooth")
        }

        /** Counts a failed TCP attempt against [config]'s head unit (see [WppTcpConfigs.failed]) and says what happens next. */
        private fun countTcpFailure(config: WppTcpConfig, why: Exception) {
            tcpFailed = true
            if (!wppOverTcp) {
                onlyWayFailed = why
                log.w("wireless: WPP over TCP failed: ${why.message}; trying Bluetooth")
                return
            }
            val off = tcpConfigs.failed(device.address, config.version)
            log.w("wireless: WPP over TCP failed: ${why.message}; " + (if (off) "no more TCP with this head unit at WPP ${config.version}" else "TCP again next time") +
                ", trying Bluetooth")
        }

        private fun openRfcomm(adapter: BluetoothAdapter): BluetoothSocket {
            // An ongoing discovery slows connections down a lot. Needs BLUETOOTH_SCAN on 12+.
            try {
                adapter.cancelDiscovery()
            } catch (e: SecurityException) {
                log.d("wireless: cannot cancel discovery: $e")
            }
            var last: IOException? = null
            for (attempt in 1..options.rfcommAttempts) {
                checkNotAborted()
                // Secure (authenticated, encrypted) like Gearhead; the device must be bonded. The
                // UUID is resolved over SDP by connect().
                val socket = device.createRfcommSocketToServiceRecord(AA_UUID)
                rfcomm = socket
                try {
                    socket.connect()
                    log.i("wireless: RFCOMM connected to ${device.address}")
                    return socket
                } catch (e: IOException) {
                    last = e
                    dialWent(well = false)
                    runCatching { socket.close() }
                    log.w("wireless: RFCOMM attempt $attempt/${options.rfcommAttempts} to ${device.address} failed: ${e.message}")
                    if (attempt < options.rfcommAttempts) Thread.sleep(1_000L * attempt)
                }
            }
            throw WirelessException("cannot reach the Android Auto service of ${device.address} over Bluetooth " +
                "(is wireless Android Auto enabled on the head unit? re-pairing can help)", last, serviceUnreachable = true)
        }

        /**
         * Runs the WPP exchange on its own thread, which then keeps the link for the session: over RFCOMM,
         * or over TCP with [link] (then [stored] is the configuration that got us there).
         */
        private fun bootstrap(
            input: InputStream,
            output: OutputStream,
            net: HeadUnitNetwork,
            link: WirelessBootstrap.TcpLink?,
            stored: WppTcpConfig? = null,
        ): Outcome {
            val ready = Promise<Outcome>()
            // What the head unit offered for WPP over TCP (and its version), and the credentials that got us on its network.
            var offered: Pair<WppEndpoint, WppVersion>? = null
            var joinedWith: WifiCredentials? = stored?.credentials
            val b = WirelessBootstrap(input, output, object : WirelessBootstrap.Listener {
                override fun onHeadUnitModel(model: String) { headUnitModel = model }

                override fun connectWifi(credentials: WifiCredentials): JoinResult =
                    net.join(credentials).also { if (it is JoinResult.Joined) joinedWith = credentials }

                override fun onReady(ip: String, port: Int) {
                    keep(offered, joinedWith, fromSetupInfo = stored?.fromSetupInfo == true)
                    ready.complete(Outcome.Ready(ip, port))
                }

                override fun onWppEndpoint(endpoint: WppEndpoint, version: WppVersion) {
                    offered = endpoint to version
                }

                override fun onSetupInfo(setup: WppSetup): Boolean {
                    if (tcpFailed) {
                        log.i("wireless: WPP over TCP just failed with this head unit: staying on Bluetooth for this connection")
                        return false
                    }
                    if (wppOverTcp && !tcpConfigs.allowed(device.address, setup.version)) {
                        log.i("wireless: WPP over TCP failed with this head unit at WPP ${setup.version}: staying on Bluetooth")
                        return false
                    }
                    ready.complete(Outcome.MovingToTcp(setup))
                    return true
                }

                override fun onRejected(reason: Int) {
                    log.w("wireless: the head unit refused us over TCP (reason $reason)")
                    // It does not know this phone or its token: no more TCP at this version, not one more strike.
                    if (wppOverTcp) stored?.let { tcpConfigs.refused(device.address, it.version) }
                }

                override fun onStartRequest(reason: Int?) { wppLink?.onStartRequest?.invoke(reason) }
            }, log, bootstrapOptions(link))
            bootstrap = b
            val socket: Closeable? = if (link == null) rfcomm else wpp
            val its = SetupLink(b, overBluetooth = link == null) { runCatching { socket?.close() } }
            wppLink = its
            thread(name = if (link == null) "aa-wireless-rfcomm" else "aa-wireless-wpp-tcp", isDaemon = true) {
                try {
                    b.run()
                    // Some head units (the dongle) hang up once they have our answers; the session goes on.
                    log.i("wireless: ${if (link == null) "Bluetooth bootstrap" else "WPP-over-TCP"} link ended")
                } catch (e: Throwable) {
                    ready.completeExceptionally(e)
                    // The AAP server it announced is gone: don't let the TCP attempts run out on it.
                    if (e is WirelessBootstrapException && e.setupRestarted) {
                        setupRestart = b to e
                        tcp?.let { runCatching { it.close() } }
                    }
                }
                its.ended()
                if (!ready.isDone) ready.completeExceptionally(WirelessException("bootstrap ended without result"))
            }
            return try {
                // The bootstrap bounds itself (message timeouts, our own start requests, join timeout); this is a backstop.
                ready.get(options.joinTimeoutMs + 3 * options.bootstrap.messageTimeoutMs + options.bootstrap.phoneStartRetryLimitMs, TimeUnit.MILLISECONDS)
                    .also { if (link == null) dialWent(well = true) }
            } catch (e: ExecutionException) {
                val cause = e.cause ?: e
                if (link == null && cause is WirelessBootstrapException) dialWent(well = !cause.whileNegotiating)
                if (link == null && cause is WirelessBootstrapException && cause.noStartRequest && waitingForPhone.add(device.address)) {
                    log.i("wireless: the head unit didn't start; the next attempt asks it to for longer")
                }
                throw if (cause is IOException) cause else WirelessException(cause.message ?: "wireless bootstrap failed", cause)
            } catch (e: TimeoutException) {
                throw WirelessException("wireless bootstrap took too long", e)
            }
        }

        /**
         * Stores the endpoint a head unit offered in its version request with the credentials that got
         * us onto its network, for WPP over TCP next time; not for a DYNAMIC
         * access point, whose credentials change. [fromSetupInfo]: it says so over the link a WifiSetupInfo led to.
         */
        private fun keep(offered: Pair<WppEndpoint, WppVersion>?, credentials: WifiCredentials?, fromSetupInfo: Boolean) {
            if (offered == null || credentials == null) return
            val (endpoint, version) = offered
            if (credentials.accessPointType == ACCESS_POINT_DYNAMIC) {
                log.i("wireless: not keeping WPP over TCP for this head unit: its access point is DYNAMIC")
                return
            }
            if (tcpConfigs.put(device.address, WppTcpConfig(endpoint, credentials, version, fromSetupInfo))) {
                log.i("wireless: WPP over TCP at ${endpoint.ip}:${endpoint.port} from the next connection with this head unit")
            } else {
                log.i("wireless: WPP over TCP failed with this head unit at WPP $version: not keeping its endpoint")
            }
        }

        /** [track] gets each socket before it connects, so that an abort can close it. */
        private fun connectTcp(network: Network, ip: String, port: Int, track: (Socket) -> Unit): Socket {
            // Literal addresses need no DNS; resolve anything else on the head unit's network.
            val address = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) InetAddresses.parseNumericAddress(ip)
                // Older: only literal addresses here, which InetAddress parses without DNS.
                else if (ip.all { it.isDigit() || it == '.' || it == ':' || it in 'a'..'f' || it in 'A'..'F' }) InetAddress.getByName(ip)
                else throw IllegalArgumentException(ip)
            }.getOrElse { network.getByName(ip) }
            var last: IOException? = null
            // This Haval can advertise the AAP port before it starts accepting TCP connections.
            val attempts = if (WirelessBootstrap.isHavalHeadUnit(headUnitModel)) maxOf(options.tcpAttempts, 8) else options.tcpAttempts
            for (attempt in 1..attempts) {
                checkNotAborted()
                checkSetupNotRestarted()
                // Bound to the head unit's network: it is not the default network (no internet).
                val socket = try {
                    network.socketFactory.createSocket()
                } catch (e: IOException) {
                    // Refused once, refused every time: no point in the remaining attempts.
                    throw if (isNetworkBindRefused(e)) WirelessVpnBlockedException(e) else e
                }
                track(socket)
                try {
                    // Again after publishing the socket: a restart seen just before missed it.
                    checkSetupNotRestarted()
                    socket.connect(InetSocketAddress(address, port), options.tcpConnectTimeoutMs)
                    return socket
                } catch (e: IOException) {
                    last = e
                    runCatching { socket.close() }
                    // Closed by the restart: say so rather than "Socket closed".
                    checkSetupNotRestarted()
                    log.w("wireless: TCP attempt $attempt/$attempts to $ip:$port failed: ${e.message}")
                    if (attempt < attempts) Thread.sleep(1_000)
                }
            }
            throw WirelessException("cannot connect to the head unit's Android Auto server at $ip:$port", last, serverUnreachable = true)
        }

        private fun checkNotAborted() {
            if (aborted.get()) throw WirelessException("cancelled")
        }

        /** The current exchange's restart (see [setupRestart]). */
        private fun restarted(): WirelessBootstrapException? = setupRestart?.takeIf { it.first === bootstrap }?.second

        private fun checkSetupNotRestarted() {
            if (restarted() != null) throw setupRestarted()
        }

        /** Carries the bootstrap's failure, or one like it when [sessionConnected][WirelessBootstrap.sessionConnected] saw the restart first. */
        private fun setupRestarted() = WirelessException(WirelessBootstrap.SETUP_RESTARTED,
            restarted() ?: WirelessBootstrapException(WirelessBootstrap.SETUP_RESTARTED, setupRestarted = true))

        /**
         * The bootstrap options for this attempt. A wireless adapter gets only a short wait for its
         * first message on the first attempt: a quick redial helps one that missed the connection;
         * later attempts get the normal timeout. One that sends no start request is asked for it ([asking]).
         */
        private fun bootstrapOptions(link: WirelessBootstrap.TcpLink?): WirelessBootstrap.Options {
            val name = runCatching { device.name }.getOrNull()
            val adapter = WirelessBootstrap.isDongle(name)
            var result = options.bootstrap.copy(wppOverTcp = wppOverTcp, adapter = adapter, tcp = link,
                loneSetupInfoWaitMs = if (canRunTcp && !wppOverTcp) WirelessBootstrap.LONE_SETUP_INFO_WAIT_MS else 0)
            if (adapter && link == null && dongleQuickTryUsed.compareAndSet(false, true)) {
                log.i("wireless: \"$name\" is a wireless adapter: ${WirelessBootstrap.DONGLE_FIRST_MESSAGE_TIMEOUT_MS} ms for its first message")
                result = result.copy(firstMessageTimeoutMs = WirelessBootstrap.DONGLE_FIRST_MESSAGE_TIMEOUT_MS)
                quickTry = true
            }
            return asking(result, waitedBefore = device.address in waitingForPhone)
        }
    }

    /** The TCP transport plus what keeps it alive: closing it also drops the RFCOMM link and the network request. */
    private class WirelessTransport(private val tcp: SocketTransport, private val release: () -> Unit) : Transport {
        override val name: String get() = tcp.name
        override val input: InputStream get() = tcp.input
        override val output: OutputStream get() = tcp.output
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            tcp.close()
            release()
        }
    }

    // ---- permissions ----

    private fun bluetoothPermissions(): List<String> =
        // Before Android 12 the Bluetooth permissions are install-time ones.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList()

    private fun wifiPermissions(): List<String> = buildList {
        add(Manifest.permission.CHANGE_NETWORK_STATE)
        // Wi-Fi network requests involve scans: location before Android 13, "nearby devices" since.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        else add(Manifest.permission.ACCESS_FINE_LOCATION)
        // Android 17 drops traffic to local addresses (the head unit's AAP server) without it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    private fun requirePermissions(permissions: List<String>) {
        val missing = permissions.filter { !granted(it) }
        if (missing.isNotEmpty()) throw WirelessPermissionException(missing)
    }

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        val AA_UUID: UUID = UUID.fromString(AA_WIRELESS_UUID)
        /** The pin key of a head unit's WPP certificate is this plus its Bluetooth address (see [WppTls]). */
        const val WPP_PIN_PREFIX = "wpp:"
        /** WifiInfoResponse.access_point_type DYNAMIC: the head unit changes its credentials. */
        private const val ACCESS_POINT_DYNAMIC = 1
        /** Some Android versions report 128-bit SDP UUIDs byte-reversed; Gearhead accepts both. */
        private val AA_UUID_REVERSED: UUID = UUID.fromString("669a0c20-0008-f4bd-e611-cb52007ae14d")

        /**
         * [options] with when a head unit that sends no start request is asked to start: over Bluetooth on every dial,
         * for a wireless adapter and over TCP only after a dial that ran out without one ([waitedBefore]). Only then is
         * a "not yet" waited out too: the first dial ends when it always did, so that a head unit which needs a new
         * link gets it no later.
         */
        internal fun asking(options: WirelessBootstrap.Options, waitedBefore: Boolean): WirelessBootstrap.Options {
            if (options.phoneStartDelayMs > 0) return options
            val adapter = options.adapter || options.handshake == WirelessHandshake.ADAPTER
            if (!waitedBefore && (adapter || options.tcp != null)) return options
            return options.copy(phoneStartDelayMs = WirelessBootstrap.PHONE_START_DELAY_MS, waitsOutNotYet = waitedBefore)
        }

        /** Whether [device] currently has an active Bluetooth ACL link (hidden API, false on failure). */
        fun isConnected(device: BluetoothDevice): Boolean = runCatching {
            BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean
        }.getOrDefault(false)

        /** [isConnected], or null when Android won't say (the hidden call is blocked or failed). */
        fun connectedOrUnknown(device: BluetoothDevice): Boolean? = runCatching {
            BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean
        }.getOrNull()

        /** Whether [e] is a head unit that took no Bluetooth link, or ended it before it said where to connect. */
        private fun noSetupOverBluetooth(e: Throwable): Boolean = generateSequence(e) { it.cause }.any {
            it is WirelessBootstrapException && it.whileNegotiating || it is WirelessException && it.serviceUnreachable
        }

        internal fun hasAaUuid(uuids: Array<out ParcelUuid>?): Boolean =
            uuids.orEmpty().any { it.uuid == AA_UUID || it.uuid == AA_UUID_REVERSED }

        /**
         * Whether [e] is Android refusing to bind a socket to a network with EPERM, as it does for
         * an app a VPN keeps from using any other network. The framework throws a SocketException
         * whose message (and ErrnoException cause) reads "Binding socket to network N failed:
         * EPERM (Operation not permitted)".
         */
        internal fun isNetworkBindRefused(e: Throwable): Boolean = generateSequence(e) { it.cause }.any { t ->
            val bind = t.message?.startsWith("Binding socket to network") == true
            bind && ((t is ErrnoException && t.errno == OsConstants.EPERM) || t.message?.contains("EPERM") == true)
        }
    }
}
