package net.prototux.aare.car

import net.prototux.aare.link.CarChrome
import org.junit.Assert.assertEquals
import org.junit.Test
import net.prototux.aare.settings.LookPrefs

class CarChromeTest {
    private val clockOnly = CarChrome(clock = true, phoneSignal = false, battery = false)

    @Test
    fun followTheCarHidesWhatTheCarDraws() {
        assertEquals(CarChrome.ALL, CarChrome.shown(LookPrefs.CHROME_AUTO, CarChrome.NONE))
        assertEquals(CarChrome(clock = false, phoneSignal = true, battery = true), CarChrome.shown(LookPrefs.CHROME_AUTO, clockOnly))
        assertEquals(CarChrome.NONE, CarChrome.shown(LookPrefs.CHROME_AUTO, CarChrome.ALL))
        // An unknown stored value follows the car too.
        assertEquals(CarChrome.ALL, CarChrome.shown("", CarChrome.NONE))
    }

    @Test
    fun alwaysShowAndAlwaysHideIgnoreTheCar() {
        for (car in listOf(CarChrome.NONE, clockOnly, CarChrome.ALL)) {
            assertEquals(CarChrome.ALL, CarChrome.shown(LookPrefs.CHROME_SHOW, car))
            assertEquals(CarChrome.NONE, CarChrome.shown(LookPrefs.CHROME_HIDE, car))
        }
    }
}
