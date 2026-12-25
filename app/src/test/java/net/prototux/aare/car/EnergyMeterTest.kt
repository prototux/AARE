package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The power and consumption of an electric car, from the level of its battery alone. */
class EnergyMeterTest {
    private val meter = EnergyMeter()

    /** [seconds] at [kw], the level sent every second in steps of [step] Wh; from [wh]. Returns what is left. */
    private fun drive(from: Int, seconds: Int, kw: Double, wh: Double, step: Int = 1, speed: Float = 20f): Double {
        for (s in from..from + seconds) {
            meter.speed(speed, s * 1000L)
            meter.level(((wh - kw * 1000 * (s - from) / 3600) / step).toInt() * step, s * 1000L)
        }
        return wh - kw * 1000 * seconds / 3600
    }

    @Test fun thePowerOfASteadyDrive() {
        drive(0, 60, kw = 20.0, wh = 60_000.0)
        assertEquals(20_000f, meter.use(60_000).powerW!!, 400f)
    }

    @Test fun aCarThatCountsInHundredsOfWh() {
        drive(0, 90, kw = 20.0, wh = 60_050.0, step = 100)
        assertEquals(20_000f, meter.use(90_000).powerW!!, 1_200f)
    }

    @Test fun itFollowsTheFoot() {
        val left = drive(0, 60, kw = 10.0, wh = 60_000.0)
        drive(60, 25, kw = 50.0, wh = left)
        assertEquals(50_000f, meter.use(85_000).powerW!!, 1_500f)
    }

    @Test fun chargingIsBelowZeroAndNotTheDrives() {
        drive(0, 60, kw = -100.0, wh = 30_000.0, speed = 0f)
        assertEquals(-100_000f, meter.use(60_000).powerW!!, 2_000f)
        assertEquals(0, meter.use(60_000).usedWh)
    }

    @Test fun whatTheBrakesGiveBackCounts() {
        val left = drive(0, 60, kw = 30.0, wh = 60_000.0)
        drive(60, 30, kw = -30.0, wh = left)
        assertEquals(250f, meter.use(90_000).usedWh.toFloat(), 3f)
    }

    @Test fun oneChangeIsNotEnoughToTell() {
        meter.level(500, 0)
        meter.level(500, 10_000)
        assertNull(meter.use(10_000).powerW)
        meter.level(499, 20_000)
        assertNull(meter.use(20_000).powerW)
    }

    @Test fun standingStillItComesDownToNothing() {
        drive(0, 60, kw = 20.0, wh = 60_000.0)
        assertEquals(0f, meter.use(200_000).powerW!!, 0f)
    }

    @Test fun aLongPauseIsNotAveragedOver() {
        val left = drive(0, 60, kw = 20.0, wh = 60_000.0)
        meter.level(left.toInt() - 500, 3_600_000)
        assertNull(meter.use(3_600_000).powerW)
    }

    @Test fun theConsumptionOfADrive() {
        drive(0, 90, kw = 14.4, wh = 60_000.0)
        assertNull("too short to say", meter.use(90_000).per100Km)
        drive(90, 210, kw = 14.4, wh = 60_000.0 - 360)
        assertEquals(6_000f, meter.use(300_000).drivenM, 50f)
        assertEquals(20f, meter.use(300_000).per100Km!!, 0.5f)
    }
}
