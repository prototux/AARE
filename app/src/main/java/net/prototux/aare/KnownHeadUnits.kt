package net.prototux.aare

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.link.HeadUnitIdentity
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.QuirkSettings
import net.prototux.aare.car.VehicleMatch
import net.prototux.aare.car.WirelessUse
import net.prototux.aare.car.calibration.TouchCalibration
import net.prototux.aare.settings.LookPrefs
import org.json.JSONObject

/**
 * Who each head unit said it was in its last session, by Bluetooth address, on this phone only.
 * Some quirks are needed before a session tells us who the car is: projection doesn't start
 * wireless projection with head units known not to support it, looked up the same way (vehicles.json
 * `wireless: false`). Also what the user chose for it on its car's page (quirks, when to connect,
 * touch calibration, sound output, night mode), whether its knob tilts, and
 * whether the phone's Bluetooth address was asked for because of it. Forgetting a car or its
 * certificate forgets it here too, and only the [MAX] most recently seen head units are kept.
 */
class KnownHeadUnits(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("known_head_units", Context.MODE_PRIVATE)
    /** What is kept by the car's name instead ([net.prototux.aare.settings.CarsPrefs.reconnectAfterGoodbye]). */
    private val cars by lazy { Settings(context.applicationContext).cars }

    fun get(address: String): HeadUnitIdentity? = prefs.getString(key(address), null)?.let { decode(it) }

    /** [carName]: the name the car list shows for it (Settings.cars.knownCars), so that forgetting the car forgets this too. */
    fun put(address: String, id: HeadUnitIdentity, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putString(key(address), encode(id)); putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** A head unit known only by [address] (no Bluetooth address of its own: USB, the developer server), for the "Car quirks" page. */
    fun name(address: String, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** The car list's name for [address], or null when it isn't known (never seen, forgotten). */
    fun carName(address: String): String? = prefs.getString(key(address) + CAR, null)

    /**
     * [address]'s "Car quirks" choices: every one [QuirkChoice.AUTOMATIC] unless the user changed it. [car]: the car
     * list's name for it, from who knows it before it was [put] here.
     */
    fun quirks(address: String, car: String? = carName(address)): QuirkSettings =
        QuirkSettings.of({ quirk(address, car, it) }, { prefs.getString(key(address) + QUIRK + it, null)?.toIntOrNull() })

    private fun quirk(address: String, car: String?, name: String): QuirkChoice {
        if (name == QuirkSettings.RECONNECT_AFTER_GOODBYE) return car?.let(cars::reconnectAfterGoodbye) ?: QuirkChoice.AUTOMATIC
        val stored = prefs.getString(key(address) + QUIRK + name, null)
        if (stored != null || name != QuirkSettings.SCALE_TOUCHES) return QuirkChoice.of(stored)
        // Once kept as its opposite, "use touches as sent".
        return when (QuirkChoice.of(prefs.getString(key(address) + TOUCHES_AS_SENT, null))) {
            QuirkChoice.ON -> QuirkChoice.OFF
            QuirkChoice.OFF -> QuirkChoice.ON
            QuirkChoice.AUTOMATIC -> QuirkChoice.AUTOMATIC
        }
    }

    fun setQuirks(address: String, quirks: QuirkSettings) {
        if (address.isBlank()) return
        carName(address)?.let { cars.setReconnectAfterGoodbye(it, quirks.reconnectAfterGoodbye) }
        prefs.edit {
            (quirks.byName() - QuirkSettings.RECONNECT_AFTER_GOODBYE).forEach { (name, choice) ->
                if (choice == QuirkChoice.AUTOMATIC) remove(key(address) + QUIRK + name) else putString(key(address) + QUIRK + name, choice.pref)
            }
            remove(key(address) + TOUCHES_AS_SENT) // read into scaleTouches
            val ask = key(address) + QUIRK + QuirkSettings.ASK_PROJECTION_SECONDS
            quirks.askProjectionSeconds?.let { putString(ask, it.toString()) } ?: remove(ask)
        }
    }

    /** When AARE connects to [address] wirelessly: by itself unless the user chose otherwise, also before its first connection. */
    fun wirelessUse(address: String): WirelessUse = WirelessUse.of(quirks(address).wireless, prefs.getBoolean(key(address) + WHEN_ASKED, false))

    fun setWirelessUse(address: String, use: WirelessUse) {
        if (address.isBlank()) return
        setQuirks(address, quirks(address).copy(wireless = use.quirk))
        prefs.edit { if (use.waits) putBoolean(key(address) + WHEN_ASKED, true) else remove(key(address) + WHEN_ASKED); seen(address) }
        trim()
    }

    /** The head units AARE only connects to when the user asks ([WirelessUse.WHEN_ASKED]). */
    fun whenAsked(): List<String> = prefs.all.filter { (k, v) -> k.endsWith(WHEN_ASKED) && v == true }.keys
        .map { it.removeSuffix(WHEN_ASKED) }.filter { wirelessUse(it) == WirelessUse.WHEN_ASKED }

    /** What AARE speaks with [address], or null for the choice made for every car (Settings.link.protocol). */
    fun protocol(address: String): CarProtocol? = CarProtocol.byId(prefs.getString(key(address) + PROTOCOL, null))

    fun setProtocol(address: String, protocol: CarProtocol?) {
        if (address.isBlank()) return
        prefs.edit { if (protocol == null) remove(key(address) + PROTOCOL) else { putString(key(address) + PROTOCOL, protocol.id); seen(address) } }
        trim()
    }

    fun anySpeaks(protocol: CarProtocol): Boolean = prefs.all.any { (k, v) -> k.endsWith(PROTOCOL) && v == protocol.id }

    /** Where the sound plays in [address], or null for the choice made for every car (Settings.sound.soundOutput). */
    fun soundOutput(address: String): SoundOutput? = SoundOutput.byId(prefs.getString(key(address) + SOUND_OUTPUT, null))

    fun setSoundOutput(address: String, output: SoundOutput?) {
        if (address.isBlank()) return
        prefs.edit { if (output == null) remove(key(address) + SOUND_OUTPUT) else putString(key(address) + SOUND_OUTPUT, output.id) }
    }

    /** Where the car screen's night mode comes from in [address] (LookPrefs.NIGHT_SOURCES), or null for the choice made for every car. */
    fun nightSource(address: String): String? = prefs.getString(key(address) + NIGHT_SOURCE, null)?.takeIf { it in LookPrefs.NIGHT_SOURCES }

    fun setNightSource(address: String, source: String?) {
        if (address.isBlank()) return
        prefs.edit { if (source == null) remove(key(address) + NIGHT_SOURCE) else putString(key(address) + NIGHT_SOURCE, source) }
    }

    /** Whether some car gets the sound through AARE by its own choice. */
    fun anyThroughCar(): Boolean = prefs.all.any { (k, v) -> k.endsWith(SOUND_OUTPUT) && v == SoundOutput.CAR.id }

    /** The touch calibration the user measured on [address], or null for the automatic mapping. */
    fun calibration(address: String): TouchCalibration? = TouchCalibration.decode(prefs.getString(key(address) + CALIBRATION, null))

    /** Saves (or with null, removes) [address]'s touch calibration. [carName]: see [put]. */
    fun setCalibration(address: String, c: TouchCalibration?, carName: String) {
        if (address.isBlank()) return
        prefs.edit {
            if (c == null) remove(key(address) + CALIBRATION) else putString(key(address) + CALIBRATION, c.encode())
            putString(key(address) + CAR, carName); seen(address)
        }
        trim()
    }

    /** Whether [address]'s own knob or buttons have ever tilted (sent a D-pad direction), see CarFocusVisibility.tilt. */
    fun tilts(address: String): Boolean = prefs.getBoolean(key(address) + TILTS, false)

    /** [address] has sent a tilt: known from the start of its next sessions. [carName]: see [put]. */
    fun markTilts(address: String, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putBoolean(key(address) + TILTS, true); putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** Whether the user was asked for the phone's Bluetooth address because of [address], which didn't show the picture. */
    fun askedPhoneAddress(address: String): Boolean = prefs.getBoolean(key(address) + ASKED_PHONE_ADDRESS, false)

    /** [carName]: see [put]. */
    fun markAskedPhoneAddress(address: String, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putBoolean(key(address) + ASKED_PHONE_ADDRESS, true); putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** Whether [address] is told the phone's Bluetooth address where AARE had to read it itself: it didn't show the picture without. */
    fun tellsPhoneAddress(address: String): Boolean = prefs.getBoolean(key(address) + TELL_PHONE_ADDRESS, false)

    /** [carName]: see [put]. */
    fun markTellsPhoneAddress(address: String, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putBoolean(key(address) + TELL_PHONE_ADDRESS, true); putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** Head units with a saved touch calibration: address to the car list's name for it. */
    fun calibrated(): Map<String, String> = prefs.all.keys.filter { it.endsWith(CALIBRATION) }
        .map { it.removeSuffix(CALIBRATION) }.associateWith { carName(it) ?: it }

    /** A wireless session to [address] got as far as service discovery once: it does work wirelessly. [carName]: see [put]. */
    fun markWirelessWorked(address: String, carName: String) {
        if (address.isBlank()) return
        prefs.edit { putBoolean(key(address) + WIRELESS_WORKED, true); putString(key(address) + CAR, carName); seen(address) }
        trim()
    }

    /** How many more first wireless dials to [address] wait for its hands-free or music (DialTiming): it didn't take one lately. */
    fun drivesToWait(address: String): Int = prefs.getInt(key(address) + DRIVES_TO_WAIT, 0)

    fun setDrivesToWait(address: String, drives: Int) {
        if (address.isBlank()) return
        prefs.edit { if (drives == 0) remove(key(address) + DRIVES_TO_WAIT) else putInt(key(address) + DRIVES_TO_WAIT, drives) }
    }

    /** Everything known about [address] (a trusted certificate forgotten: Bluetooth addresses only mean something here). */
    fun forget(address: String) {
        val k = key(address)
        prefs.edit { prefs.all.keys.filter { it.substringBefore('#') == k }.forEach { remove(it) } }
    }

    /** Every head unit shown in the car list as [carName], the last one seen first. A car can be two: one over USB, one wireless. */
    fun addressesOf(carName: String): List<String> = prefs.all.filter { (k, v) -> k.endsWith(CAR) && v == carName }.keys
        .map { it.substringBefore('#') }.sortedByDescending { prefs.getLong(it + SEEN, 0L) }

    fun forgetCar(carName: String) = addressesOf(carName).forEach(::forget)

    private fun SharedPreferences.Editor.seen(address: String) {
        putLong(key(address) + SEEN, System.currentTimeMillis())
    }

    /** Drops the head units seen longest ago beyond [MAX]. */
    private fun trim() {
        val all = prefs.all
        val seen = all.keys.map { it.substringBefore('#') }.distinct().associateWith { (all[it + SEEN] as? Long) ?: 0L }
        val gone = oldest(seen, MAX)
        if (gone.isNotEmpty()) prefs.edit { all.keys.filter { it.substringBefore('#') in gone }.forEach { remove(it) } }
    }

    fun wirelessWorked(address: String): Boolean = prefs.getBoolean(key(address) + WIRELESS_WORKED, false)

    /**
     * Whether to leave out wireless for [address], given what its known identity resolves to
     * ([deniedByRule]): never for an address a wireless session already worked with, whatever a
     * rule says.
     */
    fun skipWireless(address: String, deniedByRule: (HeadUnitIdentity) -> Boolean): HeadUnitIdentity? =
        skipWireless(wirelessWorked(address), get(address), deniedByRule)

    companion object {
        private const val WIRELESS_WORKED = "#wireless_worked"
        private const val DRIVES_TO_WAIT = "#drives_to_wait"
        private const val CAR = "#car"
        private const val SEEN = "#seen"
        private const val QUIRK = "#quirk_"
        private const val TOUCHES_AS_SENT = "#quirk_touch_on_visible_area"
        private const val CALIBRATION = "#touch_calibration"
        private const val TILTS = "#tilts"
        private const val ASKED_PHONE_ADDRESS = "#asked_phone_address"
        private const val TELL_PHONE_ADDRESS = "#tell_phone_address"
        private const val SOUND_OUTPUT = "#sound_output"
        private const val NIGHT_SOURCE = "#night_source"
        private const val PROTOCOL = "#protocol"
        private const val WHEN_ASKED = "#when_asked"
        /** Head units kept: more than a phone meets, few enough to stay a small file. */
        const val MAX = 32

        /** The addresses to drop so that at most [max] stay: those [seen] (address to time) longest ago. */
        fun oldest(seen: Map<String, Long>, max: Int): Set<String> =
            if (seen.size <= max) emptySet() else seen.entries.sortedBy { it.value }.take(seen.size - max).map { it.key }.toSet()

        private fun key(address: String) = address.trim().uppercase()

        /** The head unit to leave wireless out for, or null: see the instance [skipWireless]. */
        fun skipWireless(worked: Boolean, known: HeadUnitIdentity?, deniedByRule: (HeadUnitIdentity) -> Boolean): HeadUnitIdentity? =
            if (worked) null else known?.takeIf(deniedByRule)

        fun encode(id: HeadUnitIdentity): String = JSONObject()
            .put("make", id.make).put("model", id.model).put("name", id.name).put("year", id.year)
            .put("headUnitMake", id.headUnitMake).put("headUnitModel", id.headUnitModel).put("headUnitBuild", id.headUnitBuild)
            .apply { id.protocol?.let { (major, minor) -> put("protocol", "$major.$minor") } }
            .toString()

        /** Null for anything unreadable: a quirk is then simply not known before the session. */
        fun decode(json: String): HeadUnitIdentity? = runCatching {
            val o = JSONObject(json)
            HeadUnitIdentity(
                make = o.optString("make"), model = o.optString("model"), name = o.optString("name"), year = o.optString("year"),
                headUnitMake = o.optString("headUnitMake"), headUnitModel = o.optString("headUnitModel"),
                headUnitBuild = o.optString("headUnitBuild"),
                protocol = o.optString("protocol").takeIf { it.isNotEmpty() }?.let { VehicleMatch.version(it) },
            )
        }.getOrNull()
    }
}
