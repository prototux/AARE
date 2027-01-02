package net.prototux.aare.carplay.accessory

/** Who the car says it is on the accessory link, and which messages it knows. */
class AccessoryIdentity internal constructor(m: ControlMessage) {
    val name = m.string(0).orEmpty()
    val model = m.string(1).orEmpty()
    val manufacturer = m.string(2).orEmpty()
    val firmware = m.string(4).orEmpty()
    val hardware = m.string(5).orEmpty()
    /** Messages it will send, and those it takes. They show what a car has, never what it lacks. */
    val sends: Set<Int> = m.u16s(6).toSet()
    val takes: Set<Int> = m.u16s(7).toSet()
    val languages: List<String> = m.strings(13)
    /** It lists itself as able to do this without a cable. */
    val wireless: Boolean = m.has(24)

    /** What its habits are kept under. Without the serial number: another car like it behaves alike. */
    val key: String get() = listOf(manufacturer, model, name).joinToString("|")

    /** Some cars close the link on a message they didn't list; those list many. */
    internal fun minds(id: Int): Boolean = takes.size >= LONG_LIST && id !in takes

    /** Not asked for its Wi-Fi: both its lists are long, and neither has anything on Wi-Fi. */
    internal val keepsWifiToItself: Boolean
        get() = sends.size >= LONG_LIST && takes.size >= LONG_LIST && (sends + takes).none { it ushr 8 == Messages.WIFI ushr 8 }

    override fun toString() = "$manufacturer $model \"$name\", firmware $firmware, hardware $hardware"

    private companion object { const val LONG_LIST = 10 }
}

enum class WifiSecurity { OPEN, WEP, WPA2, WPA3_OR_WPA2, WPA3 }

/** The car's own Wi-Fi. */
class CarWifi(val ssid: String, val passphrase: String, val security: WifiSecurity, val channel: Int?) {
    /** For the log: the name and passphrase stay out of it. */
    override fun toString() = "a network with $security, channel ${channel ?: "unknown"}"

    internal companion object {
        fun of(ssid: String?, passphrase: String?, security: Int?, channel: Int?, known: (Int?) -> WifiSecurity): CarWifi? {
            if (ssid.isNullOrEmpty()) return null
            val kind = known(security)
            // A passphrase is right and "open" wrong when a car gives both.
            return CarWifi(ssid, passphrase.orEmpty(), if (kind == WifiSecurity.OPEN && !passphrase.isNullOrEmpty()) WifiSecurity.WPA2 else kind, channel?.takeIf { it > 0 })
        }

        /** The answer to [Messages.ASK_WIFI]. */
        fun of(m: ControlMessage): CarWifi? = of(m.string(1), m.string(2), m.u8(3), m.u8(4)) {
            when (it) { 0 -> WifiSecurity.OPEN; 1 -> WifiSecurity.WEP; 3 -> WifiSecurity.WPA3_OR_WPA2; 4 -> WifiSecurity.WPA3; else -> WifiSecurity.WPA2 }
        }
    }
}

/** The car's wish to start: its Wi-Fi once more, and where to reach it there. */
class CarStart internal constructor(m: ControlMessage) {
    private val wireless = m.group(1)
    val wifi: CarWifi? = wireless?.let { w ->
        CarWifi.of(w.string(0), w.string(1), w.u8(4), w.u8(2)) { when (it) { 3 -> WifiSecurity.WPA3_OR_WPA2; 4 -> WifiSecurity.WPA3; else -> WifiSecurity.WPA2 } }
    }
    /** Some of them may not answer. Those of this network alone first: they are the ones that always do. */
    val addresses: List<String> = wireless?.strings(3).orEmpty().filter { it.isNotEmpty() }.sortedByDescending { it.startsWith("fe80", ignoreCase = true) }
    val port: Int? = m.u32(2)?.toInt()?.takeIf { it in 1..0xFFFF }
    val deviceId: String? = m.string(3)
    /** The key it must show when pairing on its network, which ties that to this Bluetooth connection. */
    val publicKey: ByteArray? = m.string(4)?.takeIf { KEY.matches(it) }?.let { k -> ByteArray(k.length / 2) { k.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }
    /** The receiver's version, the best hint to its age. */
    val version: String? = m.string(5)

    override fun toString() = "${addresses.size} address(es), port $port, version $version, ${wifi ?: "no network"}"

    private companion object { val KEY = Regex("[0-9a-fA-F]{64}") }
}

/** The phone, as it introduces itself. */
class PhoneAbout(
    val name: String,
    /** As "en" or "en-GB". */
    val language: String,
    /** The same one at every connection. */
    val id: String,
    /** Its real one: cars match it with the Bluetooth connection, and ignore a phone that gives a placeholder. */
    val bluetoothAddress: String,
) {
    init { require(BLUETOOTH.matches(bluetoothAddress) && bluetoothAddress != PLACEHOLDER) { "the phone's own Bluetooth address is needed" } }

    private companion object {
        val BLUETOOTH = Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")
        /** What Android tells apps instead of the real one. */
        const val PLACEHOLDER = "02:00:00:00:00:00"
    }
}

/** The time where the phone is. */
class PhoneTime(val seconds: Long, val zoneMinutes: Int, val summerMinutes: Int)

/** What one kind of car turned out to want, kept under [AccessoryIdentity.key]. */
data class AccessoryHabits(
    /** How long a challenge its chip takes, when its certificate tells none or another. */
    val challengeLength: Int? = null,
    /** The same for the link inside the session, where one unit takes another than over Bluetooth. */
    val challengeLengthInside: Int? = null,
) {
    internal fun challengeLength(place: AccessoryPlace) = if (place == AccessoryPlace.BLUETOOTH) challengeLength else challengeLengthInside
    internal fun with(place: AccessoryPlace, length: Int) = if (place == AccessoryPlace.BLUETOOTH) copy(challengeLength = length) else copy(challengeLengthInside = length)
}
