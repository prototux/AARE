package net.prototux.aare.car

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.MemoryPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a car that doesn't show the picture makes AARE ask for the phone's Bluetooth address (#476, #656). */
class PhoneAddressNeededTest {
    private val prefs = MemoryPrefs()
    private val cars = KnownHeadUnits(object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    })

    @Test fun onlyForACarWithBluetoothThatCouldNotBeTold() {
        assertTrue(needsPhoneAddress(carHasBluetooth = true, known = false, asked = false))
        assertFalse(needsPhoneAddress(carHasBluetooth = false, known = false, asked = false))
        assertFalse(needsPhoneAddress(carHasBluetooth = true, known = true, asked = false))
        assertFalse(needsPhoneAddress(carHasBluetooth = true, known = false, asked = true))
    }

    @Test fun onceForEachCar() {
        assertFalse(cars.askedPhoneAddress(MAZDA))
        cars.markAskedPhoneAddress(MAZDA, "Mazda")
        assertTrue(cars.askedPhoneAddress(MAZDA))
        assertTrue(cars.askedPhoneAddress(MAZDA.lowercase()))
        assertFalse(cars.askedPhoneAddress(HONDA))
    }

    @Test fun aForgottenCarIsNewAgain() {
        cars.markAskedPhoneAddress(MAZDA, "Mazda")
        cars.forgetCar("Mazda")
        assertFalse(cars.askedPhoneAddress(MAZDA))
    }

    /** Cars that show the picture without the address aren't told it. */
    @Test fun anAddressAareReadItselfIsForTheCarThatNeedsIt() {
        assertFalse(cars.tellsPhoneAddress(MAZDA))
        cars.markTellsPhoneAddress(MAZDA, "Mazda")
        assertTrue(cars.tellsPhoneAddress(MAZDA.lowercase()))
        assertFalse(cars.tellsPhoneAddress(HONDA))
        cars.forgetCar("Mazda")
        assertFalse(cars.tellsPhoneAddress(MAZDA))
    }

    private companion object {
        const val MAZDA = "AA:BB:CC:DD:EE:01"
        const val HONDA = "AA:BB:CC:DD:EE:02"
    }
}
