package net.prototux.aare.service

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagAapLog
import net.prototux.aare.R
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.car.CarProtocols
import net.prototux.aare.transport.carplay.CarPlayServices
import net.prototux.aare.transport.carplay.CarPlayStore
import net.prototux.aare.transport.carplay.CarPlayWireless
import net.prototux.aare.transport.wireless.WirelessConnector
import net.prototux.aare.transport.wireless.WirelessException

/** As [AapOverWireless], in the other protocol. */
internal class CarPlayOverWireless(
    shared: ServiceShared,
    private val current: CurrentSession,
    private val approval: CarWifiApproval,
    /** The car at this address dialled the phone: it wants a connection. */
    private val onDialled: (String) -> Unit,
) : ServicePart(shared), WirelessProtocol {
    private var services: CarPlayServices? = null

    override fun prepare(adapter: BluetoothAdapter, device: BluetoothDevice): WirelessSeries {
        val missing = WirelessConnector(context, DiagAapLog).missingPermissions()
        // Without them not even its services can be offered; the series says what is missing.
        val services = if (missing.isEmpty()) openServices(adapter) else null
        return WirelessSeries(missing, changingWifi = false) {
            val own = withContext(Dispatchers.IO) { CarPlayStore(context).phoneAddress(context, settings) }
                ?: throw WirelessException(context.getString(R.string.carplay_needs_bluetooth_address))
            val name = runCatching { adapter.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL
            val carPlay = CarPlayWireless(context, DiagAapLog, services!!, CarPlayWireless.Options(name, own) { credentials -> approval.approve(device.address, credentials) })
            val connector = carPlay.connect(adapter, device)
            if (!current.start(connector, certificateName = "", LinkKind.WIRELESS, peerKey = device.address)) connector.close()
        }
    }

    /** The phone's Bluetooth services for CarPlay cars, from the first connection until the service ends: some cars call again by themselves. */
    private fun openServices(adapter: BluetoothAdapter): CarPlayServices = services ?: CarPlayServices(adapter, ::logFromAnyThread) { caller ->
        main.post { if (!destroyed && settings.link.wireless && CarProtocols(context).of(caller.address) == CarProtocol.CARPLAY) onDialled(caller.address) }
    }.also { services = it; it.open() }

    private fun logFromAnyThread(line: String) { main.post { if (!destroyed) log("carplay: $line") } }

    override fun close() {
        services?.close()
    }
}
