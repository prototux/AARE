package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.UUID
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.transport.wireless.HandshakeChoice

/** How AARE meets a car: the protocol, the wireless connection, and who it says it is. */
class LinkPrefs internal constructor(private val prefs: SharedPreferences) {
    /** What AARE speaks with cars, unless the car has its own choice (KnownHeadUnits.protocol). */
    var protocol: CarProtocol
        get() = CarProtocol.byId(prefs.getString("protocol", null)) ?: CarProtocol.AAP
        set(v) = prefs.edit { putString("protocol", v.id) }

    /** Connect wirelessly to bonded head units that advertise wireless Android Auto. */
    var wireless: Boolean by prefs.boolean(WIRELESS_KEY, true)

    /**
     * For cars associated as companion devices (CarCompanion): have Shizuku approve the car's Wi-Fi
     * network request, so Android's "connect to device" dialog doesn't come back (WifiApproval).
     * The network stays AARE's own app-only one. Off by default.
     */
    var companionWifiShizuku: Boolean by prefs.boolean("companion_wifi_shizuku", false)

    /**
     * The wireless bootstrap's order of answers (HandshakeChoice): [HandshakeChoice.AUTO] (the
     * standard order, or the one that last worked with that car), [HandshakeChoice.BUILT_IN] (what
     * AARE always did) or [HandshakeChoice.ADAPTER]. The adapter order is never guessed.
     */
    var wirelessCompatibility: String by prefs.text("wireless_compatibility", HandshakeChoice.AUTO)

    /**
     * The handshake that last reached service discovery, per head unit Bluetooth address (for Auto).
     * TODO: move into KnownHeadUnits once #233 is merged.
     */
    val wirelessHandshakes: Map<String, WirelessHandshake>
        get() = HandshakeChoice.parse(wirelessHandshakeEntries)

    fun rememberWirelessHandshake(address: String, handshake: WirelessHandshake) {
        val entries = HandshakeChoice.remember(wirelessHandshakeEntries, address, handshake)
        prefs.edit { putString("wireless_handshakes", entries.joinToString("\n")) }
    }

    private val wirelessHandshakeEntries: List<String>
        get() = prefs.getString("wireless_handshakes", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    /**
     * Reconnect to cars that offer it with WPP over TCP: the Wi-Fi setup over the car's network
     * instead of Bluetooth (WirelessConnector). Off: Bluetooth first every time, nothing stored; only
     * a car that offers no other way is still set up over its network.
     */
    var wppOverTcp: Boolean by prefs.boolean("wpp_over_tcp", false)

    /**
     * The phone's own Bluetooth MAC, for the car's in-session pairing handshake. Android hides it
     * from apps on most devices, and some head units withhold the projected screen until they know
     * which phone is connected, so the user can set it (Settings > About phone > Status). Empty: try
     * to read it, else skip.
     */
    var phoneBluetoothAddress: String by prefs.text("phone_bt_address", "")

    /** The same, as AARE read it through Shizuku or root; empty if it never did. Only told to cars that need it (PhoneBluetoothAddress.own). */
    var phoneBluetoothAddressRead: String by prefs.text("phone_bt_address_read", "")

    /**
     * When the car's Bluetooth answers AARE's pairing request and the phone isn't paired with it,
     * pair with that car (and only it) through Shizuku instead of Android's dialog, accepting only
     * the passkey the car sent over Android Auto (PairingCheck, BluetoothAutoPair). Android 12+. Off by default.
     */
    var autoPairCarBluetooth: Boolean by prefs.boolean("auto_pair_car_bluetooth", false)

    /**
     * Apply the fixes AARE ships for specific head units (the built-in vehicles.json rules marked
     * `optIn`: no wireless, video size, mixed navigation voice, EV fuel type, pixel aspect, "Exit to
     * car" naming). Off: every car behaves as it did before they were shipped, unless the user's
     * own vehicles.json turns them on for it.
     */
    var builtInCarFixes: Boolean by prefs.boolean("builtin_car_fixes", false)

    /** Stable random id sent to head units so they recognise this phone. */
    val instanceId: String
        get() = prefs.getString("instance_id", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("instance_id", it) } }

    /** Index of the certificate to offer first (rotates after a head unit rejects one). */
    var certificateIndex: Int by prefs.int("cert_index", 0)

    companion object {
        const val WIRELESS_KEY = "wireless"
    }
}
