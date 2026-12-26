package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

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

    // A car that knows its level to half a percent: a step is 500 Wh of 100 kWh.

    private var before = 0L

    /** [level] in half percents, at [minute]; on the road ([speed] in m/s) until then. */
    private fun halves(level: Int, minute: Double, speed: Float = 20f, full: Int = 100_000) {
        val at = (minute * 60_000).toLong()
        for (t in before..at step 10_000) meter.speed(speed, t)
        before = at
        meter.level((level * full / 200.0).roundToInt(), at, full)
    }

    @Test fun thePowerOfHalfPercents() {
        for (n in 0..6) halves(160 - n, n * 1.5)
        assertEquals("500 Wh in a minute and a half", 20_000f, meter.use(540_000).powerW!!, 50f)
        assertEquals(500, meter.use(540_000).stepWh)
    }

    @Test fun aLevelThatWaversIsNoCharging() {
        halves(160, 0.0); halves(159, 1.0); halves(158, 2.0); halves(157, 3.0)
        halves(158, 3.2); halves(157, 3.3); halves(158, 3.5); halves(157, 3.9)
        assertEquals(30_000f, meter.use(234_000).powerW!!, 50f)
        halves(156, 4.0)
        assertEquals(30_000f, meter.use(240_000).powerW!!, 50f)
        assertEquals("from the first level to the last", 2_000, meter.use(240_000).usedWh)
    }

    @Test fun aLevelThatClimbsOnTheRoadIsNoCharging() {
        for (n in 0..4) halves(160 + n, n * 0.5)
        assertNull(meter.use(120_000).powerW)
        for (n in 1..6) halves(164 - n, 2 + n * 1.5)
        assertTrue(meter.use(660_000).powerW!! > 0)
        assertEquals("only what went after the climb", 3_000, meter.use(660_000).usedWh)
    }

    @Test fun chargingInHalfPercents() {
        halves(100, 0.0, speed = 0f)
        for (n in 1..5) halves(100 + n, n * 0.5, speed = 0f)
        assertEquals(-60_000f, meter.use(150_000).powerW!!, 100f)
        assertEquals(0, meter.use(150_000).usedWh)
    }

    @Test fun whatAFullBatteryHoldsMayChange() {
        halves(160, 0.0); halves(159, 1.0, full = 99_960); halves(159, 1.5); halves(158, 2.0, full = 99_960); halves(157, 3.0, full = 99_920)
        assertEquals(30_000f, meter.use(180_000).powerW!!, 100f)
    }

    @Test fun theConsumptionTakesSomeSteps() {
        for (n in 0..4) halves(160 - n, n * 1.5)
        assertNull("4 of them", meter.use(360_000).per100Km)
        halves(155, 7.5)
        assertEquals("2.5 kWh over 9 km", 27.8f, meter.use(450_000).per100Km!!, 0.3f)
        halves(156, 8.0)
        assertEquals("the same while it wavers", 27.8f, meter.use(480_000).per100Km!!, 0.3f)
    }

    @Test fun reversingIsAWayToo() {
        meter.speed(-2f, 0)
        meter.speed(0f, 10_000)
        meter.level(500, 10_000)
        assertEquals(20f, meter.use(10_000).drivenM, 0.01f)
    }
}
