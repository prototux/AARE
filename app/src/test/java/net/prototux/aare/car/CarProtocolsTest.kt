package net.prototux.aare.car

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.MemoryPrefs
import net.prototux.aare.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarProtocolsTest {
    private val files = HashMap<String?, MemoryPrefs>()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = files.getOrPut(name) { MemoryPrefs() }
    }
    private val settings = Settings(context)
    private val known = KnownHeadUnits(context)
    private val cars = CarProtocols(settings, known)
    private val one = "00:14:09:A6:C1:A7"
    private val other = "AA:BB:CC:DD:EE:FF"

    @Test
    fun nothingChosen() {
        assertEquals(CarProtocol.AAP, cars.of(one))
        assertFalse(cars.mayNeed(CarProtocol.CARPLAY))
        assertFalse("a car without the service isn't one", cars.isCar(one, null))
    }

    @Test
    fun aCarsOwnChoice() {
        known.setProtocol(one, CarProtocol.CARPLAY)
        assertEquals(CarProtocol.CARPLAY, cars.of(one.lowercase())); assertEquals(CarProtocol.AAP, cars.of(other))
        assertTrue(cars.mayNeed(CarProtocol.CARPLAY))
        assertTrue("chosen for it, so it is one whatever it offers", cars.isCar(one, null))
        known.setProtocol(one, null)
        assertEquals(CarProtocol.AAP, cars.of(one)); assertFalse(cars.mayNeed(CarProtocol.CARPLAY))
    }

    @Test
    fun forEveryCar() {
        settings.protocol = CarProtocol.CARPLAY
        known.setProtocol(one, CarProtocol.AAP)
        assertEquals(CarProtocol.AAP, cars.of(one)); assertEquals(CarProtocol.CARPLAY, cars.of(other))
        assertFalse("headphones are no car", cars.isCar(other, null))
    }
}
