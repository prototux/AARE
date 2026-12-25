package net.prototux.aare.car

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryWarmUpTest {
    private val announced = ArrayList<Boolean>()
    private val lines = ArrayList<String>()
    private var levelWh = 60_000
    private var nowMs = 0L

    private fun warmUp(scope: CoroutineScope) = BatteryWarmUp(scope, { announced += it },
        car = { CarData.State(energyModel = CarData.Timed(CarData.EnergyModel(levelWh, 100_000, null, null, 4f), 0)) },
        clock = { nowMs }, log = { lines += it }, repeatMs = 1)

    private fun test(body: suspend CoroutineScope.(BatteryWarmUp) -> Unit) = runBlocking { withTimeout(5_000) { body(warmUp(this)) } }

    @Test
    fun theChargerIsNamedAgainAndAgainAndTakenBackOnce() = test { w ->
        w.set(true)
        assertTrue(w.on.value)
        while (announced.size < 3) delay(1)
        w.set(false)
        w.set(false)
        delay(20)
        assertFalse(w.on.value)
        assertEquals(1, announced.count { !it })
        assertFalse(announced.last())
    }

    @Test
    fun itEndsByItself() = test { w ->
        w.set(true)
        while (announced.isEmpty()) delay(1)
        nowMs = BatteryWarmUp.LONGEST_MS
        while (w.on.value) delay(1)
        assertFalse(announced.last())
    }

    @Test
    fun aNearlyEmptyBatteryIsLeftAlone() = test { w ->
        w.set(true)
        while (announced.isEmpty()) delay(1)
        levelWh = 14_000
        while (w.on.value) delay(1)
        announced.clear()
        w.set(true)
        delay(20)
        assertFalse(w.on.value)
        assertTrue(announced.isEmpty())
    }

    @Test
    fun theLogFollowsTheTemperature() = test { w ->
        w.set(true)
        while (announced.isEmpty()) delay(1)
        // Closely at first, when a car that takes it starts; then every few minutes.
        nowMs = BatteryWarmUp.FIRST_LOG_MS
        while (lines.size < 2) delay(1)
        nowMs = BatteryWarmUp.CLOSELY_MS
        while (lines.size < 3) delay(1)
        nowMs += BatteryWarmUp.LOG_MS - 1
        delay(20)
        assertEquals(3, lines.size)
        w.set(false)
        assertTrue(lines[1], lines[1].startsWith("battery warm-up: on for 20 s") && "battery 4.0 °C" in lines[1])
        assertTrue(lines[2], lines[2].startsWith("battery warm-up: on for 2 min"))
    }
}
