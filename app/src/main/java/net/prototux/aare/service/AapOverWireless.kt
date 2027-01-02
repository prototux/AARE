package net.prototux.aare.service

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.net.wifi.WifiManager
import android.os.Build
import java.util.Locale
import kotlinx.coroutines.flow.update
import net.prototux.aare.DiagAapLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.aap.wireless.WirelessBootstrap
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.car.PhoneBluetoothAddress
import net.prototux.aare.car.VehicleOverrides
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.transport.wireless.HandshakeChoice
import net.prototux.aare.transport.wireless.WirelessConnector

/** Bluetooth bootstrap, join the car's Wi-Fi, TCP to its AAP server. */
internal class AapOverWireless(
    shared: ServiceShared,
    private val aap: AapStarter,
    private val approval: CarWifiApproval,
    private val certs: CertificateStore,
    private val button: CarConnectButton,
) : ServicePart(shared), WirelessProtocol {
    override fun prepare(adapter: BluetoothAdapter, device: BluetoothDevice): WirelessSeries? {
        val address = device.address
        val known = KnownHeadUnits(context)
        // Wireless projection doesn't start with head units known not to support it, going by who
        // the head unit said it was last time (vehicles.json `wireless: false`, unless the car's
        // "Car quirks" page allows it); never with one that already worked wirelessly.
        known.skipWireless(address) {
            VehicleOverrides.effective(VehicleOverrides.forHeadUnit(context, it), known.quirks(address))?.wireless == false
        }?.let { denied ->
            log("wireless: ${denied.name.ifBlank { address }} doesn't do wireless Android Auto (vehicles.json), not connecting")
            return null
        }
        val rules = rulesBeforeSession(context, address)
        val changingWifi = rules?.changingWifi == true
        if (changingWifi) log("wireless: this car names its Wi-Fi anew each time: waiting for it in a scan, retrying longer while it is connected")
        val handshake = handshake(address)
        // One connector for the whole series of attempts: it keeps what it learnt from one
        // attempt for the next (which head units wait for the phone to ask them to start, an
        // adapter's one quick first try), and the handshake stays the same throughout.
        val connector = connector(address, handshake, runCatching { adapter.name }.getOrNull(), changingWifi, rules?.wirelessPings)
        // An adapter expects a quick dial, and has no hands-free or music of its own to wait for.
        val adapterDialled = handshake == WirelessHandshake.ADAPTER || WirelessBootstrap.isDongle(runCatching { device.name }.getOrNull())
        val firstDialWorked = if (adapterDialled || !connector.dialsBluetooth(device)) null else connector::firstDialWorked
        return WirelessSeries(connector.missingPermissions(), changingWifi, firstDialWorked) {
            aap.start(connector.connect(device), LinkKind.WIRELESS, peerKey = address, wirelessHandshake = handshake)
            button.watch(address, connector.setupLink)
        }
    }

    /**
     * The connector for a series of wireless attempts. Pass the phone's stable id as the WPP device
     * serial and phone_info.instance_id: strict head units (#46) want the serial in the version
     * response before they send the WifiStartRequest, and Google's receiver library ignores every
     * phone message except pings and version responses until phone_info carries an instance id.
     * The adapter handshake leaves both out. A car associated as a companion device can have its
     * Wi-Fi request approved without Android's dialog ([CarWifiApproval]).
     */
    private fun connector(address: String, handshake: WirelessHandshake, phoneName: String?, changingWifi: Boolean, pings: Boolean?) =
        WirelessConnector(context, DiagAapLog, WirelessConnector.Options(bootstrap = WirelessBootstrap.Options(
            deviceSerial = settings.link.instanceId, instanceId = settings.link.instanceId, deviceName = phoneName,
            phoneBluetoothAddress = PhoneBluetoothAddress.find(context, settings)?.uppercase(Locale.ROOT),
            phoneWifiFrequencies = ::phoneWifiFrequencies, handshake = handshake, phonePings = pings),
            preApproveWifi = { credentials -> approval.approve(address, credentials) }, awaitWifiScan = changingWifi,
            wppTcp = wppTcp(handshake, changingWifi)))

    /** The frequencies of the Wi-Fi bands this phone supports, for the bootstrap's (logged only) channel check. */
    private fun phoneWifiFrequencies(): Set<Int>? {
        val wifi = context.getSystemService(WifiManager::class.java) ?: return null
        return runCatching {
            WirelessBootstrap.bandFrequencies(
                band24GHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wifi.is24GHzBandSupported() else true,
                band5GHz = wifi.is5GHzBandSupported(),
                band6GHz = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi.is6GHzBandSupported(),
            )
        }.getOrNull()
    }

    /**
     * What the Wi-Fi setup over the car's network needs: for "Faster wireless reconnect" (opt-in), and
     * without it only for a car that offers no other way. Null for the cars it can't work with: the
     * adapter handshake has its own fixed messages, and a car that names its Wi-Fi anew each time has
     * no network to come back to. A head unit certificate that isn't trusted yet gets the usual Trust
     * prompt; the connection carries on over Bluetooth meanwhile.
     */
    private fun wppTcp(handshake: WirelessHandshake, changingWifi: Boolean): WirelessConnector.WppTcp? {
        if (handshake == WirelessHandshake.ADAPTER || changingWifi) return null
        return WirelessConnector.WppTcp(identity = { certs.pick(settings.link.certificateIndex).identity }, pins = PinnedHeadUnits(context),
            always = settings.link.wppOverTcp,
            onUntrusted = { refusal -> main.post { if (!destroyed) untrusted(refusal) } })
    }

    /**
     * WPP over TCP refused the head unit's certificate (new or changed): the same Trust prompt as for
     * AAP. The connection goes on over Bluetooth; once trusted, the next one uses TCP.
     */
    private fun untrusted(refusal: UntrustedCar) {
        log("wireless: the head unit showed a setup certificate that isn't trusted yet: SHA-256 ${refusal.fingerprint}")
        notifications.askTrust(refusal)
        state.update { it.copy(pendingTrust = refusal) }
    }

    /**
     * The handshake for a connection to [address] (Wireless compatibility), logged with why when it
     * isn't the standard one. The adapter order is only ever the driver's choice, see [HandshakeChoice].
     */
    private fun handshake(address: String): WirelessHandshake {
        val compatibility = settings.link.wirelessCompatibility
        val remembered = settings.link.wirelessHandshakes[address.uppercase()]
        val handshake = HandshakeChoice.pick(compatibility, remembered)
        if (handshake == WirelessHandshake.ADAPTER) {
            val why = if (compatibility == HandshakeChoice.ADAPTER) "set in the settings" else "it worked last time with this car"
            log("wireless: wireless adapter handshake ($why)")
        }
        return handshake
    }
}

/** Refused while the connection was being set up (WPP over TCP), not by a session: one that runs says nothing about it. */
internal val UntrustedCar.refusedDuringSetup: Boolean get() = peerKey.startsWith(WirelessConnector.WPP_PIN_PREFIX)
