package net.prototux.aare.transport

/**
 * What a trusted certificate is keyed on for USB: the accessory strings the head unit reports.
 * The head unit chooses them, so a new certificate under a known key still needs the user's Trust.
 */
internal object UsbPeerKey {
    private const val PREFIX = "usb:"

    /**
     * Some head units send a Java array reference as their serial (`[B@1a2b3c`): the address of a
     * byte array in the car's own software, new at each connection. Keyed on it, the car looked new
     * every time and asked for Trust again (#452). Such a serial says nothing about the car, so it
     * is left out; any other serial is kept as before, so no car trusted today loses its trust.
     */
    private val ARRAY_REFERENCE = Regex("""\[[BCDFIJSZ]@[0-9a-fA-F]+""")

    fun of(manufacturer: String?, model: String?, serial: String?): String {
        val stable = serial.orEmpty().takeUnless { ARRAY_REFERENCE.matches(it) }.orEmpty()
        return "$PREFIX$manufacturer|$model|$stable"
    }

    /**
     * Whether [peerKey] is a head unit on USB and the user trusts exactly the certificate [sha256] for one on USB,
     * whatever strings that one reported: some report others at each connection, and asked for Trust again every time
     * (#695). [pins]: every trusted certificate by key. Those on USB are only there by a tap on Trust, unlike a wireless
     * head unit's first one, so only they count.
     */
    fun trustedOverUsb(pins: Map<String, Set<String>>, peerKey: String, sha256: String): Boolean =
        peerKey.startsWith(PREFIX) && pins.any { (key, trusted) -> key.startsWith(PREFIX) && sha256 in trusted }

    /**
     * What stays trusted for the other head units on USB when the user takes back the trust in [peerKey], for those it
     * changes: not its certificates, or it would still be accepted for having them ([trustedOverUsb]).
     */
    fun afterForgetting(pins: Map<String, Set<String>>, peerKey: String): Map<String, Set<String>> {
        if (!peerKey.startsWith(PREFIX)) return emptyMap()
        val gone = pins[peerKey].orEmpty()
        return pins.filter { (key, trusted) -> key != peerKey && key.startsWith(PREFIX) && trusted.any { it in gone } }
            .mapValues { (_, trusted) -> trusted - gone }
    }
}
