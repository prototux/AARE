package net.prototux.aare.car

import net.prototux.aare.car.MovingBySpeed.Source
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovingBySpeedTest {
    private val speed = MovingBySpeed()

    @Test
    fun nothingKnownIsNotMoving() {
        assertFalse(speed.moving(0))
        assertTrue(speed.needsPhoneGps(0))
    }

    @Test
    fun eachSourceHasItsLimit() {
        speed.reading(Source.PHONE_GPS, 1.4f, 0)
        assertFalse("a parked phone's GPS drifts", speed.moving(0))
        speed.reading(Source.PHONE_GPS, 1.5f, 1_000)
        assertTrue(speed.moving(1_000))

        val wheels = MovingBySpeed()
        wheels.reading(Source.WHEELS, 0.4f, 0)
        assertFalse(wheels.moving(0))
        wheels.reading(Source.WHEELS, 0.5f, 0)
        assertTrue(wheels.moving(0))
    }

    @Test
    fun reversingIsMoving() {
        speed.reading(Source.WHEELS, -1f, 0)
        assertTrue(speed.moving(0))
    }

    @Test
    fun staysMovingForAWhileAfterStopping() {
        speed.reading(Source.WHEELS, 14f, 0)
        speed.reading(Source.WHEELS, 0f, 1_000)
        assertTrue("a short stop", speed.moving(9_999))
        assertFalse(speed.moving(10_000))
    }

    @Test
    fun theWheelsOverruleGps() {
        speed.reading(Source.WHEELS, 0f, 0)
        speed.reading(Source.CAR_GPS, 3f, 1_000)
        speed.reading(Source.PHONE_GPS, 3f, 1_000)
        assertFalse(speed.moving(1_000))
        assertFalse(speed.needsPhoneGps(1_000))
    }

    @Test
    fun gpsTakesOverWhenTheCarStopsTelling() {
        speed.reading(Source.WHEELS, 14f, 0)
        assertTrue(speed.needsPhoneGps(5_000))
        speed.reading(Source.PHONE_GPS, 14f, 6_000)
        assertTrue("no gap between the two", speed.moving(12_000))
    }

    @Test
    fun aBrokenReadingIsIgnored() {
        speed.reading(Source.WHEELS, Float.NaN, 0)
        assertFalse(speed.moving(0))
        assertTrue(speed.needsPhoneGps(0))
    }
}
