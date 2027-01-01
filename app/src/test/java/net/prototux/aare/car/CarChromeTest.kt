package net.prototux.aare.car

import net.prototux.aare.Settings
import net.prototux.aare.link.CarChrome
import org.junit.Assert.assertEquals
import org.junit.Test

class CarChromeTest {
    private val clockOnly = CarChrome(clock = true, phoneSignal = false, battery = false)

    @Test
    fun followTheCarHidesWhatTheCarDraws() {
        assertEquals(CarChrome.ALL, CarChrome.shown(Settings.CHROME_AUTO, CarChrome.NONE))
        assertEquals(CarChrome(clock = false, phoneSignal = true, battery = true), CarChrome.shown(Settings.CHROME_AUTO, clockOnly))
        assertEquals(CarChrome.NONE, CarChrome.shown(Settings.CHROME_AUTO, CarChrome.ALL))
        // An unknown stored value follows the car too.
        assertEquals(CarChrome.ALL, CarChrome.shown("", CarChrome.NONE))
    }

    @Test
    fun alwaysShowAndAlwaysHideIgnoreTheCar() {
        for (car in listOf(CarChrome.NONE, clockOnly, CarChrome.ALL)) {
            assertEquals(CarChrome.ALL, CarChrome.shown(Settings.CHROME_SHOW, car))
            assertEquals(CarChrome.NONE, CarChrome.shown(Settings.CHROME_HIDE, car))
        }
    }
}
