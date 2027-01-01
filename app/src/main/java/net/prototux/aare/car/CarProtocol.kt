package net.prototux.aare.car

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.ParcelUuid
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.Settings
import net.prototux.aare.transport.carplay.CarPlayServices
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * What AARE speaks with a car: one choice for every car (Settings.protocol), and one per car that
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

    fun of(address: String): CarProtocol = known.protocol(address) ?: settings.protocol

    /** AARE may have to speak it at the next drive. */
    fun mayNeed(protocol: CarProtocol): Boolean = settings.protocol == protocol || known.anySpeaks(protocol)

    /** Whether [device] takes a wireless connection in the protocol chosen for it, by the services Android has cached of it. Needs BLUETOOTH_CONNECT. */
    @SuppressLint("MissingPermission")
    fun isCar(device: BluetoothDevice): Boolean = isCar(device.address, device.uuids)

    fun isCar(address: String, services: Array<out ParcelUuid>?): Boolean = when (of(address)) {
        CarProtocol.AAP -> WirelessConnector.hasAaUuid(services)
        // Some of these cars only call, and offer nothing to be called by: then the choice made for the car tells.
        CarProtocol.CARPLAY -> known.protocol(address) == CarProtocol.CARPLAY || services.orEmpty().any { it.uuid == CarPlayServices.CAR }
    }
}
