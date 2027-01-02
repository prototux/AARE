package net.prototux.aare.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.ParcelUuid
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.Settings
import net.prototux.aare.transport.carplay.CarPlayServices
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * What AARE speaks with a car: one choice for every car (Settings.link.protocol), and one per car that
 * replaces it (KnownHeadUnits.protocol). Another protocol is an entry here, a module that speaks it,
 * and a [CarConnector] the service starts it with.
 */
enum class CarProtocol(val id: String) {
    AAP("aap"),
    /** Experimental. */
    CARPLAY("carplay");

    companion object {
        fun byId(id: String?): CarProtocol? = entries.firstOrNull { it.id == id }
    }
}

/** Which protocol goes with which car, and which Bluetooth devices are cars at all. */
class CarProtocols(private val settings: Settings, private val known: KnownHeadUnits) {
    constructor(context: Context) : this(Settings(context), KnownHeadUnits(context))

    fun of(address: String): CarProtocol = known.protocol(address) ?: settings.link.protocol

    /** AARE may have to speak it at the next drive. */
    fun mayNeed(protocol: CarProtocol): Boolean = settings.link.protocol == protocol || known.anySpeaks(protocol)

    /** Whether [device] takes a wireless connection in the protocol chosen for it, by the services Android has cached of it. Needs BLUETOOTH_CONNECT. */
    @SuppressLint("MissingPermission")
    fun isCar(device: BluetoothDevice): Boolean = isCar(device.address, device.uuids)

    fun isCar(address: String, services: Array<out ParcelUuid>?): Boolean = when (of(address)) {
        CarProtocol.AAP -> WirelessConnector.hasAaUuid(services)
        // Some of these cars only call, and offer nothing to be called by: then the choice made for the car tells.
        CarProtocol.CARPLAY -> known.protocol(address) == CarProtocol.CARPLAY || speaksCarPlay(services)
    }

    /** The paired devices to choose a protocol for. None without the right to see them. */
    @SuppressLint("MissingPermission")
    fun paired(context: Context): List<BluetoothDevice> = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .filter { known.protocol(it.address) != null || known.carName(it.address) != null || mayBeCar(it.uuids, it.bluetoothClass?.deviceClass) }
    } catch (_: SecurityException) { emptyList() }

    companion object {
        /** By what it offers, or by what it says it is: some cars offer nothing. */
        internal fun mayBeCar(services: Array<out ParcelUuid>?, kind: Int?): Boolean = WirelessConnector.hasAaUuid(services) || speaksCarPlay(services) ||
            kind == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || kind == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE

        private fun speaksCarPlay(services: Array<out ParcelUuid>?) = services.orEmpty().any { it.uuid == CarPlayServices.CAR }
    }
}
