package net.prototux.aare.transport.wireless

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a phone away from a car that is still on tries to get back to it. The signals are those of 31 December, F-150 Lightning. */
class CarReturnTest {
    private val leftAt80 = CarWifi("car", null, strongest = -42, last = -80)
    private val droppedInTheCar = CarWifi("car", null, strongest = -42, last = -47)

    private val looks = ArrayDeque<CarLook>()
    private val pauses = mutableListOf<Long>()
    private val said = mutableListOf<String>()
    private var waits = 0
    private var overAfterPauses = Int.MAX_VALUE

    private fun await(car: CarWifi, triesLeft: Boolean = true, vararg found: CarLook): Boolean {
        looks += found
        val back = CarReturn(look = { looks.removeFirst() }, pause = { pauses += it }, over = { pauses.size >= overAfterPauses }, log = { said += it })
        return runBlocking { back.await(car, triesLeft) { waits++ } }
    }

    @Test fun theSignalsInTheTruckAreNotAwayAndThoseFromTheHouseAre() {
        for (dbm in -49..-42) assertFalse("$dbm", CarRange.away(dbm, atCar = -42))
        for (dbm in -86..-79) assertTrue("$dbm", CarRange.away(dbm, atCar = -42))
    }

    /** One whose Wi-Fi is weak in its own seats: far below that only. */
    @Test fun aCarHeardWeaklyIsNotTakenAsLeft() {
        assertFalse(CarRange.away(-80, atCar = -70))
        assertTrue(CarRange.away(-90, atCar = -70))
    }

    @Test fun backTakesMoreThanTheSwingOfASignal() {
        for (atCar in listOf(-42, -60, -70)) for (dbm in -100..-20) {
            assertFalse("$dbm at $atCar", CarRange.away(dbm, atCar) && CarRange.back(dbm, atCar))
        }
        assertFalse(CarRange.back(-72, atCar = -42))
        assertTrue(CarRange.back(-67, atCar = -42))
    }

    /** Interference on the road: no time lost to a scan. */
    @Test fun aLinkThatBrokeInTheCarIsTriedAgainAtOnce() {
        assertFalse(await(droppedInTheCar))
        assertEquals(0, waits)
    }

    @Test fun awayItWaitsUntilTheCarIsNearAgain() {
        assertTrue(await(leftAt80, true, CarLook.Heard(-82), CarLook.Heard(-79), CarLook.Silent, CarLook.Heard(-72), CarLook.Heard(-55)))
        assertEquals(1, waits)
        assertEquals(List(4) { CarReturn.SOON_MS }, pauses)
        assertEquals(2, said.size)
    }

    @Test fun backAlreadyItDoesNotWait() {
        assertFalse(await(leftAt80, true, CarLook.Heard(-50)))
        assertEquals(0, pauses.size)
    }

    /** Its Wi-Fi may be starting again: the tries go on, and only without any left it is waited for. */
    @Test fun aCarNotHeardIsTriedAsLongAsThereAreTries() {
        assertFalse(await(leftAt80, true, CarLook.Silent))
        assertTrue(await(droppedInTheCar, false, CarLook.Silent, CarLook.Silent, CarLook.Heard(-45)))
        assertEquals(1, waits)
    }

    /** As before there was a wait. */
    @Test fun withoutAScanTheTriesDecide() {
        assertFalse(await(leftAt80, true, CarLook.Blind))
        assertFalse(await(leftAt80, false, CarLook.Blind))
        assertEquals(0, waits)
    }

    @Test fun scansThatStopWorkingEndTheWait() {
        assertTrue(await(leftAt80, true, CarLook.Heard(-80), CarLook.Blind, CarLook.Blind, CarLook.Silent, CarLook.Blind, CarLook.Blind, CarLook.Blind))
        assertEquals(0, looks.size)
    }

    /** Connected by hand, or the car switched off. */
    @Test fun whenItIsOverNothingIsLookedForAnyMore() {
        overAfterPauses = 2
        assertTrue(await(leftAt80, true, CarLook.Heard(-80), CarLook.Heard(-80), CarLook.Heard(-40)))
        assertEquals(1, looks.size)
    }

    @Test fun afterTenMinutesItLooksLessOften() {
        val found = Array<CarLook>(CarReturn.SOON_LOOKS + 3) { CarLook.Silent } + CarLook.Heard(-45)
        assertTrue(await(droppedInTheCar, false, *found))
        assertEquals(List(CarReturn.SOON_LOOKS) { CarReturn.SOON_MS } + List(3) { CarReturn.LATER_MS }, pauses)
    }

    @Test fun theBestSignalOfTheSameNetworkIsKept() {
        val first = CarWifi.heard(null, "car", "aa", -60)
        val near = CarWifi.heard(first, "car", "aa", -42)
        assertEquals(CarWifi("car", "aa", strongest = -42, last = -80), CarWifi.heard(near, "car", "aa", -80))
        assertEquals(CarWifi("other", null, strongest = -80, last = -80), CarWifi.heard(near, "other", null, -80))
    }
}
