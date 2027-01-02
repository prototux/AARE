package net.prototux.aare.car

import android.bluetooth.BluetoothClass
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.MemoryPrefs
import net.prototux.aare.Settings
import net.prototux.aare.privileged.FixedRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        settings.link.protocol = CarProtocol.CARPLAY
        known.setProtocol(one, CarProtocol.AAP)
        assertEquals(CarProtocol.AAP, cars.of(one)); assertEquals(CarProtocol.CARPLAY, cars.of(other))
        assertFalse("headphones are no car", cars.isCar(other, null))
    }

    @Test
    fun whatToOfferAChoiceFor() {
        assertTrue(CarProtocols.mayBeCar(null, BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO))
        assertFalse(CarProtocols.mayBeCar(null, BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES))
        assertFalse(CarProtocols.mayBeCar(null, BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET))
        assertFalse(CarProtocols.mayBeCar(null, BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER))
        assertFalse(CarProtocols.mayBeCar(null, null))
    }

    @Test
    fun thePhonesAddress() {
        assertEquals("00:14:09:A6:C1:A7", PhoneBluetoothAddress.answer(FixedRun(0, "00:14:09:a6:c1:a7\n")))
        assertNull("hidden from apps", PhoneBluetoothAddress.answer(FixedRun(0, "02:00:00:00:00:00")))
        assertNull(PhoneBluetoothAddress.answer(FixedRun(0, "null")))
        assertNull(PhoneBluetoothAddress.answer(FixedRun(255, "00:14:09:a6:c1:a7")))
    }
}
