package net.prototux.aare.car

import net.prototux.aare.link.CarChrome
import net.prototux.aare.settings.LookPrefs

/**
 * The items the car UI shows: by default ([LookPrefs.CHROME_AUTO]) those the head unit
 * doesn't draw itself ([drawnByCar]), so the screen doesn't show two clocks; the setting
 * can also always show or always hide them.
 */
fun CarChrome.Companion.shown(setting: String, drawnByCar: CarChrome): CarChrome = when (setting) {
    LookPrefs.CHROME_SHOW -> ALL
    LookPrefs.CHROME_HIDE -> NONE
    else -> CarChrome(clock = !drawnByCar.clock, phoneSignal = !drawnByCar.phoneSignal, battery = !drawnByCar.battery)
}
