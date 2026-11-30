package net.prototux.aare.car

import net.prototux.aare.car.CallToCarPlan.Device
import net.prototux.aare.car.CallToCarPlan.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallToCarPlanTest {
    private val earpiece = Device(1, 1, "", "phone earpiece")
    private val speaker = Device(2, 2, "", "phone speaker")
    private val car = Device(10, CallToCarPlan.TYPE_BLUETOOTH_SCO, "00:11:22:33:44:55", "car")
    private val headset = Device(11, CallToCarPlan.TYPE_BLUETOOTH_SCO, "AA:BB:CC:DD:EE:FF", "headset")

    private fun List<Step>.requests() = filterIsInstance<Step.Request>()
    private fun List<Step>.logs() = filterIsInstance<Step.Log>().map { it.line }

    @Test
    fun picksTheCarsAddressOverAnotherHeadset() {
        assertEquals(car, CallToCarPlan.pickCar(listOf(earpiece, headset, car), "00:11:22:33:44:55"))
    }

    @Test
    fun matchesAnAnonymizedAddressOnItsLastTwoBytes() {
        val hidden = car.copy(address = "XX:XX:XX:XX:44:55")
        assertEquals(hidden, CallToCarPlan.pickCar(listOf(headset, hidden), "00:11:22:33:44:55"))
    }

    @Test
    fun fallsBackToTheFirstScoDevice() {
        assertEquals(headset, CallToCarPlan.pickCar(listOf(earpiece, headset, car), null))
        assertEquals(headset, CallToCarPlan.pickCar(listOf(headset), "00:11:22:33:44:55"))
        assertNull(CallToCarPlan.pickCar(listOf(earpiece, speaker), null))
    }

    @Test
    fun waitsForTheCarThenAsksOnceWithARetry() {
        val plan = CallToCarPlan(route = true)
        plan.offHook(0, atSessionStart = true)
        assertTrue(plan.devices(100, listOf(earpiece, speaker), earpiece, null).requests().isEmpty())
        val steps = plan.devices(4_000, listOf(earpiece, speaker, car), earpiece, null)
        assertEquals(listOf(Step.Request(car, again = false)), steps.requests())
        assertTrue(Step.ScheduleRetry in steps)
        assertTrue(steps.logs().any { it.contains("car hands-free available +4000 ms") })
        // A further device change before it settles doesn't ask again.
        assertTrue(plan.devices(4_100, listOf(earpiece, speaker, car), speaker, null).requests().isEmpty())
        assertEquals(listOf(Step.Request(car, again = true)), plan.retry(listOf(earpiece, car), speaker, null).requests())
        // No third time.
        assertTrue(plan.retry(listOf(earpiece, car), speaker, null).isEmpty())
    }

    @Test
    fun noRetryOnceTheCallIsOnTheCar() {
        val plan = CallToCarPlan(route = true)
        plan.offHook(0, atSessionStart = false)
        plan.devices(10, listOf(earpiece, car), earpiece, null)
        val on = plan.devices(800, listOf(earpiece, car), car, null)
        assertTrue(on.logs().any { it == "call to car: on the car's hands-free +800 ms" })
        assertTrue(plan.retry(listOf(earpiece, car), car, null).isEmpty())
    }

    @Test
    fun neverAsksWhenAndroidPutItOnTheCarItself() {
        val plan = CallToCarPlan(route = true)
        plan.offHook(0, atSessionStart = false)
        val steps = plan.devices(50, listOf(earpiece, car), car, null)
        assertTrue(steps.requests().isEmpty())
        assertTrue(steps.logs().any { it.endsWith("(Android did it)") })
        assertEquals(listOf("call to car: call ended +900 ms"), plan.end(900, sessionEnded = false).logs())
    }

    @Test
    fun leavesTheCallAloneAfterTheUserMovesItOffTheCar() {
        val plan = CallToCarPlan(route = true)
        plan.offHook(0, atSessionStart = false)
        plan.devices(10, listOf(earpiece, car), earpiece, null)
        plan.devices(500, listOf(earpiece, car), car, null)
        plan.devices(9_000, listOf(earpiece, speaker, car), speaker, null)
        assertTrue(plan.retry(listOf(earpiece, speaker, car), speaker, null).isEmpty())
        assertTrue(plan.devices(9_500, listOf(earpiece, speaker, car), earpiece, null).requests().isEmpty())
    }

    @Test
    fun onlyLogsWithRoutingOff() {
        val plan = CallToCarPlan(route = false)
        plan.offHook(0, atSessionStart = false)
        val steps = plan.devices(10, listOf(earpiece, car), earpiece, null)
        assertTrue(steps.requests().isEmpty())
        assertFalse(Step.ScheduleRetry in steps)
        assertTrue(plan.retry(listOf(earpiece, car), earpiece, null).isEmpty())
        val end = plan.end(20, sessionEnded = true)
        assertFalse(Step.Clear in end)
    }

    @Test
    fun clearsTheRouteAtTheEndOnlyAfterAsking() {
        val plan = CallToCarPlan(route = true)
        plan.offHook(0, atSessionStart = false)
        plan.devices(10, listOf(earpiece, car), earpiece, null)
        val end = plan.end(5_000, sessionEnded = true)
        assertTrue(Step.Clear in end)
        assertEquals(listOf("call to car: session ended during the call +5000 ms, route given back to Android"), end.logs())
        // Ended: nothing until the next call, which starts afresh.
        assertTrue(plan.devices(6_000, listOf(earpiece, car), earpiece, null).isEmpty())
        assertTrue(plan.end(6_000, sessionEnded = false).isEmpty())
        plan.offHook(10_000, atSessionStart = false)
        assertEquals(1, plan.devices(10_100, listOf(earpiece, car), earpiece, null).requests().size)
    }

    @Test
    fun logsEachDeviceChangeOnce() {
        val plan = CallToCarPlan(route = false)
        assertEquals(listOf("call to car: call off-hook"), plan.offHook(0, atSessionStart = false).logs())
        assertTrue(plan.offHook(5, atSessionStart = false).isEmpty())
        assertEquals(listOf("call to car: call device now phone earpiece +10 ms"), plan.devices(10, listOf(earpiece), earpiece, null).logs())
        assertTrue(plan.devices(20, listOf(earpiece), earpiece, null).isEmpty())
        assertEquals(listOf("call to car: call device now phone speaker +30 ms"), plan.devices(30, listOf(earpiece, speaker), speaker, null).logs())
    }
}
