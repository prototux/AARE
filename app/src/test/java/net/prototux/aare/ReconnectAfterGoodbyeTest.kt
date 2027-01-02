package net.prototux.aare

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.QuirkSettings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which cars are connected to again over USB once they said goodbye: those known before it was a choice, and as their page says. */
class ReconnectAfterGoodbyeTest {
    /** A phone with its own settings. */
    private class Phone {
        private val files = HashMap<String, MemoryPrefs>()
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = files.getOrPut(name) { MemoryPrefs() }
        }
        val settings = Settings(context)
        val known = KnownHeadUnits(context)

        /** AARE starts, and [car] connects. */
        fun meet(car: String, address: String = "usb:$car") {
            settings.settleDefaults()
            known.name(address, car)
            settings.cars.rememberCar(car)
        }
        fun choose(car: String, choice: QuirkChoice) = known.addressesOf(car).forEach { known.setQuirks(it, known.quirks(it).copy(reconnectAfterGoodbye = choice)) }
        fun choice(car: String) = settings.cars.reconnectAfterGoodbye(car)
        fun restore(from: Phone) {
            val file = JSONObject(SettingsBackup.export(from.settings.all).toString())
            settings.restore(SettingsBackup.import(file).values)
        }
    }

    /** One that was used with the version before, with [car]. */
    private fun updated(car: String) = Phone().apply { settings.cars.rememberCar(car); settings.settleDefaults() }

    @Test fun onlyCarsKnownBeforeAreComeBackTo() {
        val phone = updated("Skoda")
        phone.meet("Renault")
        assertTrue(phone.settings.cars.reconnectedBefore("Skoda"))
        assertFalse(phone.settings.cars.reconnectedBefore("Renault"))
        // Nor at the next start, when both are known.
        phone.settings.settleDefaults()
        assertFalse(phone.settings.cars.reconnectedBefore("Renault"))
    }

    @Test fun onANewInstallNoCarIs() {
        val phone = Phone()
        phone.meet("Renault")
        phone.settings.settleDefaults()
        assertFalse(phone.settings.cars.reconnectedBefore("Renault"))
    }

    @Test fun theCarsPageDecides() {
        val phone = updated("Skoda")
        phone.meet("Skoda")
        phone.meet("Skoda", address = "00:14:09:A6:C1:A7")
        phone.choose("Skoda", QuirkChoice.OFF)
        assertEquals(QuirkChoice.OFF, phone.known.quirks("usb:Skoda").reconnectAfterGoodbye)
        assertEquals(QuirkChoice.OFF, phone.known.quirks("00:14:09:A6:C1:A7").reconnectAfterGoodbye)
        // Another choice for it leaves this one.
        phone.known.setQuirks("usb:Skoda", phone.known.quirks("usb:Skoda").copy(wireless = QuirkChoice.OFF))
        assertEquals(QuirkChoice.OFF, phone.choice("Skoda"))
        phone.choose("Skoda", QuirkChoice.AUTOMATIC)
        assertEquals(QuirkSettings(wireless = QuirkChoice.OFF), phone.known.quirks("usb:Skoda"))
        assertTrue(phone.settings.cars.reconnectedBefore("Skoda"))
    }

    @Test fun aBackupCarriesBoth() {
        val old = updated("Skoda")
        old.meet("Renault")
        old.choose("Renault", QuirkChoice.ON)
        val new = Phone().apply { settings.settleDefaults() }
        new.restore(old)
        new.settings.settleDefaults()
        assertTrue(new.settings.cars.reconnectedBefore("Skoda"))
        assertFalse(new.settings.cars.reconnectedBefore("Renault"))
        // Before the car connected to this phone, which is when its first session asks.
        assertEquals(QuirkChoice.ON, new.known.quirks("usb:Renault", "Renault").reconnectAfterGoodbye)
    }

    @Test fun aRestoredFileLeavesThisPhonesOtherCars() {
        val phone = updated("Skoda")
        phone.meet("Renault")
        phone.choose("Renault", QuirkChoice.ON)
        phone.meet("Opel")
        phone.choose("Opel", QuirkChoice.ON)
        val other = updated("Mazda")
        other.meet("Opel")
        other.choose("Opel", QuirkChoice.OFF)
        phone.restore(other)
        assertEquals(listOf(true, true, false), listOf("Skoda", "Mazda", "Opel").map(phone.settings.cars::reconnectedBefore))
        assertEquals(listOf(QuirkChoice.ON, QuirkChoice.OFF, QuirkChoice.AUTOMATIC), listOf("Renault", "Opel", "Mazda").map(phone::choice))
    }

    @Test fun aForgottenCarIsANewOne() {
        val phone = updated("Skoda")
        phone.meet("Skoda")
        phone.choose("Skoda", QuirkChoice.ON)
        phone.settings.cars.forgetReconnect("Skoda")
        assertFalse(phone.settings.cars.reconnectedBefore("Skoda"))
        assertEquals(QuirkChoice.AUTOMATIC, phone.choice("Skoda"))
    }
}
