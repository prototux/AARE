package net.prototux.aare.carplay.meeting

import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

/** Where on its network the car takes CarPlay connections. Not every one of the [addresses] has to answer. */
class Receiver(
    val addresses: List<InetAddress>,
    val port: Int,
    /** Its version, null when it isn't told ahead. */
    val version: String? = null,
    /** It can be paired with, null when it doesn't say. */
    private val canPair: Boolean? = null,
) {
    /** It's from before cars paired, and talks without encryption. */
    val isOld: Boolean get() = canPair == false || canPair == null && version?.startsWith("210.") == true

    override fun toString() = "${addresses.size} address(es), port $port, version ${version ?: "unknown"}${if (isOld) ", without pairing" else ""}"

    companion object {
        /** An address as cars write it. Never asks a name server; null when it isn't an address. [on] is the car's network, which those valid only there need. */
        fun address(text: String, on: NetworkInterface?): InetAddress? {
            // Some cars fill them up to a fixed length, some add their own name for the network.
            val plain = text.trim { it <= ' ' }.substringBefore('%')
            if (!(V4.matches(plain) || ':' in plain && V6.matches(plain))) return null
            val address = try { InetAddress.getByName(plain) } catch (_: java.net.UnknownHostException) { return null }
            return if (address is Inet6Address && address.isLinkLocalAddress && on != null) Inet6Address.getByAddress(null, address.address, on.index) else address
        }

        private val V4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val V6 = Regex("[0-9a-fA-F:.]+")
    }
}

/** A receiver as it announces itself on its network. */
class CarRecord(found: Receiver, text: Map<String, String>) {
    /** As a number, which is how the car gives it when it invites. */
    val deviceId: Long? = text["deviceid"]?.let(::deviceNumber)
    private val features: Long? = text["features"]?.let(::features)
    val receiver = Receiver(found.addresses, found.port, text["srcvers"], canPair = features?.let { it shr 38 and 1 == 1L })

    /** Null when it doesn't say. */
    val isCar: Boolean? get() = features?.let { it shr 32 and 1 == 1L }
    /** It asks the phone to connect, rather than waiting for it. */
    val invites: Boolean get() = features?.let { it shr 37 and 1 == 1L } ?: true

    override fun toString() = "$receiver, features ${features?.toString(16) ?: "unknown"}"

    internal companion object {
        /** "AA:BB:CC:DD:EE:FF" as a number. */
        fun deviceNumber(text: String): Long? = text.replace(":", "").takeIf { it.length == 12 }?.toLongOrNull(16)

        /** Two halves, the low one first: "0x44540380,0x61". */
        private fun features(text: String): Long? {
            val halves = text.split(',').map { it.trim().removePrefix("0x").toLongOrNull(16) ?: return null }
            return halves[0] or ((halves.getOrNull(1) ?: 0) shl 32)
        }
    }
}
