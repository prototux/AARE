package net.prototux.aare.ui.car

import net.prototux.aare.car.CarData
import net.prototux.aare.obd.ObdReadings
import org.junit.Assert.assertEquals
import org.junit.Test

class CarDataTilesTest {
    private val full = GlanceValues(speedKmh = 87f, fuelPercent = 18, rangeKm = 210f, batteryPercent = 60f, outsideC = 6f,
        tyresKpa = listOf(230f, 232f), rpm = 2100f, coolantC = 90f, odometerKm = 84_000f)

    @Test fun `four tiles at most, the most useful first`() =
        assertEquals(listOf(GlanceTile.SPEED, GlanceTile.FUEL, GlanceTile.BATTERY, GlanceTile.OUTSIDE), glanceTiles(full))

    @Test fun `what the car doesn't send leaves its place to the next`() =
        assertEquals(listOf(GlanceTile.SPEED, GlanceTile.TYRES, GlanceTile.RPM, GlanceTile.COOLANT),
            glanceTiles(full.copy(fuelPercent = null, rangeKm = null, batteryPercent = null, outsideC = null)))

    @Test fun `a range without a level is enough for the fuel tile`() =
        assertEquals(listOf(GlanceTile.FUEL), glanceTiles(GlanceValues(rangeKm = 210f)))

    @Test fun `a car that sends nothing has no tiles`() = assertEquals(emptyList<GlanceTile>(), glanceTiles(glanceValues(CarData.State(connected = true), null)))

    @Test fun `the adapter fills in for the car`() {
        val v = glanceValues(CarData.State(connected = true), ObdReadings(speed = 50f, fuel = 42.7f, outside = 11f, coolant = 88f))
        assertEquals(GlanceValues(speedKmh = 50f, fuelPercent = 42, outsideC = 11f, coolantC = 88f), v)
    }
}
