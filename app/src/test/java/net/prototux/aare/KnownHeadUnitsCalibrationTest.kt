package net.prototux.aare

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.QuirkSettings
import net.prototux.aare.car.calibration.TouchCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The touch calibration is kept per head unit (its address), and forgetting the car forgets it. */
class KnownHeadUnitsCalibrationTest {
    private val prefs = MemoryPrefs()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }
    private val known = KnownHeadUnits(context)
    private val cal = TouchCalibration(0.0005, 0.0, 0.01, 0.0, 0.001, 0.17, 0.0, 0.2, 0.0, 0.2)

    @Test fun twoHeadUnitsWithTheSameNameKeepTheirOwn() {
        known.setCalibration("00:14:09:A6:C1:A7", cal, "Citroen")
        assertEquals(cal, known.calibration("00:14:09:a6:c1:a7"))
        assertNull(known.calibration("00:14:09:A6:C1:B8"))
        assertEquals(mapOf("00:14:09:A6:C1:A7" to "Citroen"), known.calibrated())
    }

    @Test fun forgettingTheCarForgetsItsCalibration() {
        known.setCalibration("00:14:09:A6:C1:A7", cal, "Citroen")
        known.setCalibration("AA:BB:CC:DD:EE:FF", cal, "Peugeot")
        known.forgetCar("Citroen")
        assertNull(known.calibration("00:14:09:A6:C1:A7"))
        assertEquals(cal, known.calibration("AA:BB:CC:DD:EE:FF"))
    }

    @Test fun resettingRemovesOnlyTheCalibration() {
        known.name("00:14:09:A6:C1:A7", "Citroen")
        known.setCalibration("00:14:09:A6:C1:A7", cal, "Citroen")
        known.setCalibration("00:14:09:A6:C1:A7", null, "Citroen")
        assertNull(known.calibration("00:14:09:A6:C1:A7"))
        assertEquals("Citroen", known.carName("00:14:09:A6:C1:A7"))
        assertEquals(emptyMap<String, String>(), known.calibrated())
    }

    @Test fun theTimeToAskForTheProjectionIsKeptAndForgotten() {
        val car = "00:14:09:A6:C1:A7"
        known.name(car, "Mazda")
        known.setQuirks(car, QuirkSettings(askProjectionSeconds = 90))
        assertEquals(90, known.quirks(car).askProjectionSeconds)
        known.setQuirks(car, QuirkSettings(askProjectionSeconds = 0))
        assertEquals(0, known.quirks(car).askProjectionSeconds)
        known.setQuirks(car, QuirkSettings())
        assertNull(known.quirks(car).askProjectionSeconds)
        known.setQuirks(car, QuirkSettings(askProjectionSeconds = 120))
        known.forgetCar("Mazda")
        assertNull(known.quirks(car).askProjectionSeconds)
    }

    /** "Use touches as sent" was asked the other way round: an answer is kept as what it meant. */
    @Test fun theOldTouchChoiceIsTurnedRound() {
        val car = "00:14:09:A6:C1:A7"
        val old = "$car#quirk_touch_on_visible_area"
        prefs.edit().putString(old, "off").apply()
        assertEquals(QuirkChoice.ON, known.quirks(car).scaleTouches)
        prefs.edit().putString(old, "on").apply()
        assertEquals(QuirkChoice.OFF, known.quirks(car).scaleTouches)
        known.setQuirks(car, known.quirks(car).copy(scaleTouches = QuirkChoice.AUTOMATIC))
        assertEquals(QuirkChoice.AUTOMATIC, known.quirks(car).scaleTouches)
        known.setQuirks(car, known.quirks(car).copy(scaleTouches = QuirkChoice.ON))
        assertEquals(QuirkChoice.ON, known.quirks(car).scaleTouches)
    }

    @Test fun whereNightModeComesFromIsKeptForOneCar() {
        val car = "00:14:09:A6:C1:A7"
        known.name(car, "Mazda")
        assertNull(known.nightSource(car))
        known.setNightSource(car, "sunset")
        assertEquals("sunset", known.nightSource(car))
        assertNull(known.nightSource("AA:BB:CC:DD:EE:FF"))
        known.setNightSource(car, null)
        assertNull(known.nightSource(car))
        known.setNightSource(car, "sunset")
        known.forgetCar("Mazda")
        assertNull(known.nightSource(car))
    }

    @Test fun thatAKnobTiltsIsKeptPerHeadUnitAndForgottenWithTheCar() {
        val car = "00:14:09:A6:C1:A7"
        assertEquals(false, known.tilts(car))
        known.markTilts(car, "Mazda")
        assertEquals(true, known.tilts(car.lowercase()))
        assertEquals(false, known.tilts("AA:BB:CC:DD:EE:FF"))
        known.forgetCar("Mazda")
        assertEquals(false, known.tilts(car))
    }

    @Test fun anotherBluetoothKnobIsntKnownToTilt() {
        val settings = Settings(context)
        settings.controls.bleKnobAddress = "AA:BB:CC:DD:EE:01"
        settings.controls.bleKnobTilts = true
        settings.controls.bleKnobAddress = "AA:BB:CC:DD:EE:01" // paired again
        assertEquals(true, settings.controls.bleKnobTilts)
        settings.controls.bleKnobAddress = "AA:BB:CC:DD:EE:02"
        assertEquals(false, settings.controls.bleKnobTilts)
    }

    @Test fun aCarIsAllItsHeadUnitsTheLastOneSeenFirst() {
        known.name("usb:Peugeot|3008", "Peugeot")
        known.setCalibration("AA:BB:CC:DD:EE:FF", cal, "Citroen")
        Thread.sleep(5) // the time each was seen, in ms, is the order
        known.name("00:14:09:A6:C1:A7", "Peugeot")
        assertEquals(listOf("00:14:09:A6:C1:A7", "USB:PEUGEOT|3008"), known.addressesOf("Peugeot"))
        known.forgetCar("Peugeot")
        assertEquals(emptyList<String>(), known.addressesOf("Peugeot"))
        assertEquals(listOf("AA:BB:CC:DD:EE:FF"), known.addressesOf("Citroen"))
    }
}
