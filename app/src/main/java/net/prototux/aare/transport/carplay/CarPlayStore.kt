package net.prototux.aare.transport.carplay

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import net.prototux.aare.BuildConfig
import net.prototux.aare.Settings
import net.prototux.aare.car.PhoneBluetoothAddress
import net.prototux.aare.carplay.accessory.AccessoryHabits
import net.prototux.aare.carplay.link.CarPart
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.session.SessionHabits

/**
 * Who this phone is to CarPlay cars, and the cars it was paired with, by Bluetooth address. In a
 * private preferences file of its own: the phone's secret must never get into a settings backup.
 */
internal class CarPlayStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("carplay", Context.MODE_PRIVATE)

    /** Made the first time. Cars know the phone by it, so a new one means pairing each again. */
    fun identity(): PhoneIdentity = synchronized(LOCK) {
        val id = prefs.getString("phone_id", null)
        val secret = prefs.getString("phone_secret", null)?.let(::decode)
        if (id != null && secret != null) return PhoneIdentity(id, secret)
        PhoneIdentity.new().also { new -> prefs.edit(commit = true) { putString("phone_id", new.id); putString("phone_secret", encode(new.secret)) } }
    }

    /**
     * The phone's Bluetooth address: cars know it by that one. Null if nobody can tell. Once read through Shizuku or
     * root it's kept here, not in the setting of the same name: that one is sent to other cars too, which work without.
     * Not on the main thread.
     */
    fun phoneAddress(context: Context, settings: Settings): String? = PhoneBluetoothAddress.find(context, settings)
        ?: prefs.getString("phone_address", null)
        ?: PhoneBluetoothAddress.ask(context)?.also { prefs.edit { putString("phone_address", it) } }

    fun car(address: String): PairedCar? {
        val (id, key) = prefs.getString(carKey(address), null)?.split(' ', limit = 2)?.takeIf { it.size == 2 } ?: return null
        return decode(key)?.let { PairedCar(String(decode(id) ?: return null), it) }
    }

    fun remember(address: String, car: PairedCar) = prefs.edit(commit = true) { putString(carKey(address), "${encode(car.id.toByteArray())} ${encode(car.publicKey)}") }

    fun forget(address: String) = prefs.edit(commit = true) { remove(carKey(address)); CarPart.entries.forEach { remove(brokenKey(address, it)) } }

    /** How the session with this car has to go. What it once ended the session over gets another chance with each version of AARE. */
    fun sessionHabits(address: String) = SessionHabits(microphone = works(address, CarPart.MICROPHONE), cluster = works(address, CarPart.CLUSTER))
    private fun works(address: String, part: CarPart) = prefs.getInt(brokenKey(address, part), 0) != BuildConfig.VERSION_CODE

    fun breaks(address: String, part: CarPart) = prefs.edit { putInt(brokenKey(address, part), BuildConfig.VERSION_CODE) }

    /** What a kind of car turned out to want, by its [key][net.prototux.aare.carplay.accessory.AccessoryIdentity.key]. */
    fun habits(kind: String): AccessoryHabits {
        fun length(key: String) = prefs.getInt("$key $kind", 0).takeIf { it > 0 }
        return AccessoryHabits(challengeLength = length("challenge"), challengeLengthInside = length("challenge inside"))
    }

    fun remember(kind: String, habits: AccessoryHabits) = prefs.edit {
        habits.challengeLength?.let { putInt("challenge $kind", it) }
        habits.challengeLengthInside?.let { putInt("challenge inside $kind", it) }
    }

    private fun carKey(address: String) = "car ${address.uppercase()}"
    private fun brokenKey(address: String, part: CarPart) = "no ${part.name.lowercase()} ${address.uppercase()}"
    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(text: String): ByteArray? = try { Base64.decode(text, Base64.NO_WRAP) } catch (_: IllegalArgumentException) { null }

    private companion object { val LOCK = Any() }
}
