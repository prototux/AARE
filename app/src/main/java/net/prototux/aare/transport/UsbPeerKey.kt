package net.prototux.aare.transport

/**
 * What a trusted certificate is keyed on for USB: the accessory strings the head unit reports.
 * The head unit chooses them, so a new certificate under a known key still needs the user's Trust.
 */
internal object UsbPeerKey {
    /**
     * Some head units send a Java array reference as their serial (`[B@1a2b3c`): the address of a
     * byte array in the car's own software, new at each connection. Keyed on it, the car looked new
     * every time and asked for Trust again (#452). Such a serial says nothing about the car, so it
     * is left out; any other serial is kept as before, so no car trusted today loses its trust.
     */
    private val ARRAY_REFERENCE = Regex("""\[[BCDFIJSZ]@[0-9a-fA-F]+""")

    fun of(manufacturer: String?, model: String?, serial: String?): String {
        val stable = serial.orEmpty().takeUnless { ARRAY_REFERENCE.matches(it) }.orEmpty()
        return "usb:$manufacturer|$model|$stable"
    }
}
