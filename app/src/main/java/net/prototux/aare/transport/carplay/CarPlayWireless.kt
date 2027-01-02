package net.prototux.aare.transport.carplay

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.wireless.JoinResult
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WppSecurityMode
import net.prototux.aare.car.CarConnector
import net.prototux.aare.car.SessionRules
import net.prototux.aare.carplay.accessory.AccessoryConnection
import net.prototux.aare.carplay.accessory.AccessoryHabits
import net.prototux.aare.carplay.accessory.AccessoryIdentity
import net.prototux.aare.carplay.accessory.AccessoryListener
import net.prototux.aare.carplay.accessory.CarStart
import net.prototux.aare.carplay.accessory.CarWifi
import net.prototux.aare.carplay.accessory.PhoneAbout
import net.prototux.aare.carplay.accessory.PhoneNews
import net.prototux.aare.carplay.accessory.PhoneTime
import net.prototux.aare.carplay.accessory.WifiSecurity
import net.prototux.aare.carplay.link.CarPlayLink
import net.prototux.aare.carplay.link.CarPlayVisit
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.meeting.dns.LocalRecords
import net.prototux.aare.carplay.net.SessionSettings
import net.prototux.aare.carplay.session.AccessoryMemory
import net.prototux.aare.carplay.session.PhoneDescription
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.transport.wireless.HeadUnitNetwork
import net.prototux.aare.transport.wireless.WirelessException

/**
 * Wireless CarPlay, up to where a session can start: the car tells its Wi-Fi over Bluetooth, the
 * phone joins that and waits for the car's invitation there.
 */
@SuppressLint("MissingPermission") // the service checks WirelessConnector.missingPermissions() first
internal class CarPlayWireless(context: Context, private val log: AapLog, private val services: CarPlayServices, private val options: Options) {
    class Options(
        val phoneName: String,
        /** The phone's real one. */
        val bluetoothAddress: String,
        val preApproveWifi: ((WifiCredentials) -> AutoCloseable?)? = null,
    )

    private val context = context.applicationContext
    private val store = CarPlayStore(this.context)

    /** Cancelling it leaves the car's network and hangs up. Needs the app in the foreground, as Android refuses Wi-Fi requests from others. */
    suspend fun connect(adapter: BluetoothAdapter, device: BluetoothDevice): Arrived {
        val visit = Trip(device, adapter)
        val result = CompletableDeferred<Arrived>()
        thread(name = "carplay-connect", isDaemon = true) {
            try { result.complete(visit.run()) } catch (t: Throwable) { visit.leave(); result.completeExceptionally(t) }
        }
        try { return result.await() } catch (e: CancellationException) { visit.leave(); throw e }
    }

    /** On the car's network, and invited. Closed by the session's end, or by whoever makes none of it. */
    interface Arrived : CarConnector, Closeable

    /** From the first word over Bluetooth until the phone leaves the car's network. */
    private inner class Trip(private val device: BluetoothDevice, private val adapter: BluetoothAdapter) {
        /** What to close when it's over, the last opened first: the Wi-Fi goes after all that runs over it. */
        private val open = ArrayDeque<Closeable>()
        private var over = false
        private val wifi = LinkedBlockingQueue<Result<CarWifi>>()
        @Volatile private var start: CarStart? = null
        private var visit: CarPlayVisit? = null
        private var on: NetworkInterface? = null
        /** Known once a session is made of it, before the car says who it is. */
        private var rules: (() -> SessionRules)? = null
        private val news = PhoneNews()

        fun run(): Arrived {
            val socket = bluetooth()
            keep { socket.close() }
            val accessory = AccessoryConnection(socket.inputStream, socket.outputStream, about(), ::time, { store.habits(it.key) }, Accessory(), SystemClock::elapsedRealtime, news)
            keep(accessory::close)
            accessory.start(SPEAK_FIRST_MS)
            val its = (wifi.poll(WIFI_MS, TimeUnit.MILLISECONDS) ?: throw WirelessException("the car didn't tell its Wi-Fi")).getOrThrow()
            return arrive(join(its))
        }

        /** Cars that dial do it soon after they connect, and some then don't expect a call themselves. */
        private fun bluetooth(): BluetoothSocket {
            services.take(device.address, CAR_DIALS_MS)?.let { return it }
            runCatching { adapter.cancelDiscovery() }
            val socket = device.createRfcommSocketToServiceRecord(CarPlayServices.CAR)
            keep { socket.close() }
            try { socket.connect() } catch (e: IOException) {
                // It may have dialled meanwhile.
                services.take(device.address, 0)?.let { return it }
                throw WirelessException("the car didn't answer over Bluetooth: ${e.message}", e, serviceUnreachable = true)
            }
            log.i("carplay: dialled the car")
            return socket
        }

        private fun join(its: CarWifi): HeadUnitNetwork {
            val net = HeadUnitNetwork(context, log, JOIN_MS, matchBssid = false, options.preApproveWifi, linkLocalWillDo = true)
            keep(net::release)
            when (val joined = net.join(its.credentials())) {
                is JoinResult.Failed -> throw WirelessException("couldn't join the car's Wi-Fi: ${joined.message}", WirelessBootstrapException(joined.message, joinFailed = true))
                is JoinResult.Joined -> return net
            }
        }

        private fun arrive(net: HeadUnitNetwork): Arrived {
            val network = net.network ?: throw WirelessException("lost the car's Wi-Fi")
            val its = CarWifiNetwork(network)
            keep(its)
            net.loss.then { log.w("carplay: the car's Wi-Fi is gone"); its.close() }
            val here = interfaceOf(network) ?: throw WirelessException("the car's Wi-Fi has no interface")
            hearEveryone()
            val records = LocalRecords(its.toEveryone(LocalRecords.PORT), here, INSTANCE, "phone-${options.bluetoothAddress.takeLast(5).replace(":", "").lowercase()}", { log.i("carplay: $it") })
            val visit = CarPlayVisit(records, ServerSocket(0), options.bluetoothAddress, connect = { to, listener -> link(its, here, to, listener) },
                onNote = { log.i("carplay: $it") }, onOver = ::leave)
            synchronized(open) { this.visit = visit; on = here }
            keep(visit)
            start?.let { told(it) }
            val first = try { visit.arrive() } catch (e: IOException) { throw WirelessException(e.message.orEmpty(), e, serverUnreachable = true) }
            log.i("carplay: on the car's Wi-Fi, connecting to $first")
            return object : Arrived {
                override fun close() = visit.close()
                override val name = "CarPlay over Wi-Fi"
                override fun connect(listener: CarLinkListener, rules: () -> SessionRules): CarLink { this@Trip.rules = rules; return visit.link(first, listener) }
            }
        }

        private fun link(its: CarWifiNetwork, here: NetworkInterface, to: Receiver, listener: CarLinkListener) = CarPlayLink(its, to, SessionSettings(
            phone = PhoneDescription(options.phoneName, options.bluetoothAddress, wifiAddressFrom(here.inetAddresses.toList()) ?: NO_ADDRESS),
            identity = store.identity(), known = store.car(device.address), expectedKey = start?.publicKey, habits = store.sessionHabits(device.address), encoder = ::AacEncoder,
            accessory = AccessoryMemory(about(), ::time, { store.habits(it.key) }, { car, habits -> store.remember(car.key, habits) }, news)),
            bluetoothAddress = device.address, listener, remember = { store.remember(device.address, it) }, soundThroughCar = { rules?.invoke()?.soundThroughCar != false },
            knownAs = runCatching { device.name }.getOrNull().orEmpty(), onMicrophoneBreaks = { store.microphoneBreaks(device.address) })

        private fun told(start: CarStart) {
            val (visit, here) = synchronized(open) { (visit ?: return) to on }
            val addresses = start.addresses.mapNotNull { Receiver.address(it, here) }
            visit.told(start.port?.let { port -> Receiver(addresses, port, start.version).takeIf { addresses.isNotEmpty() } }, start.deviceId)
        }

        private inner class Accessory : AccessoryListener {
            override fun onIdentity(car: AccessoryIdentity) {}
            override fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits) = store.remember(car.key, habits)
            override fun onWifi(wifi: CarWifi) { this@Trip.wifi += Result.success(wifi) }
            override fun onStart(start: CarStart) { this@Trip.start = start; told(start) }
            override fun onNote(line: String) = log.i("carplay: $line")
            /** Only before the phone is on its Wi-Fi: many cars hang up once the session runs there. */
            override fun onEnded(why: String) { wifi += Result.failure(WirelessException("the car's Bluetooth connection ended: $why", serviceUnreachable = true)); log.i("carplay: Bluetooth: $why") }
        }

        /** The phone doesn't pass on messages for everyone unless asked to, to save power. */
        private fun hearEveryone() {
            val lock = runCatching { context.getSystemService(WifiManager::class.java)?.createMulticastLock("AARE:car")?.apply { setReferenceCounted(false); acquire() } }.getOrNull() ?: return
            keep { lock.release() }
        }

        private fun interfaceOf(network: Network): NetworkInterface? =
            context.getSystemService(ConnectivityManager::class.java).getLinkProperties(network)?.interfaceName?.let(NetworkInterface::getByName)

        private fun keep(what: Closeable) {
            val late = synchronized(open) { if (!over) open.addFirst(what); over }
            if (late) { close(what); throw WirelessException("cancelled") }
        }

        fun leave() {
            val all = synchronized(open) { if (over) return; over = true; open.toList().also { open.clear() } }
            wifi += Result.failure(WirelessException("cancelled"))
            // Some of it waits for the other side, and this may be the app's main thread.
            thread(name = "carplay-leave", isDaemon = true) { all.forEach(::close) }
        }

        private fun close(what: Closeable) { try { what.close() } catch (e: Exception) { log.d("carplay: closing: $e") } }
    }

    private fun about() = PhoneAbout(options.phoneName, Locale.getDefault().toLanguageTag(), store.identity().id, options.bluetoothAddress.uppercase())

    private fun time(): PhoneTime {
        val now = System.currentTimeMillis(); val zone = TimeZone.getDefault()
        val summer = if (zone.inDaylightTime(java.util.Date(now))) zone.dstSavings else 0
        return PhoneTime(now / 1000, zone.rawOffset / 60_000, summer / 60_000)
    }

    internal companion object {
        private const val CAR_DIALS_MS = 8_000L
        private const val SPEAK_FIRST_MS = 2_500L
        /** Its chip alone can take 12 s to prove what the car is. */
        private const val WIFI_MS = 40_000L
        private const val JOIN_MS = 40_000L
        private const val INSTANCE = "Phone"
        private const val NO_ADDRESS = "02:00:00:00:00:00"

        fun CarWifi.credentials(): WifiCredentials {
            val mode = when (security) {
                WifiSecurity.OPEN -> WppSecurityMode.OPEN
                WifiSecurity.WPA3 -> WppSecurityMode.WPA3_PERSONAL
                WifiSecurity.WPA3_OR_WPA2 -> WppSecurityMode.WPA2_WPA3_PERSONAL
                else -> WppSecurityMode.WPA2_PERSONAL
            }
            return WifiCredentials(ssid, passphrase, bssid = null, WppSecurityMode.toSecurity(mode, passphrase), mode, accessPointType = null)
        }
    }
}
