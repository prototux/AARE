package net.prototux.aare.launch

import net.prototux.aare.launch.LaunchOutcome.Failed
import net.prototux.aare.launch.LaunchOutcome.Started
import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchOutcomeTest {
    @Test
    fun aDisplayIdIsAStart() {
        for (id in listOf(0, 1, 7, Int.MAX_VALUE)) assertEquals("$id", Started, launchOutcome(id))
    }

    @Test
    fun eachCodeIsItsFailure() {
        assertEquals(Failed(LaunchFailure.NO_DISPLAY), launchOutcome(LaunchCode.NO_DISPLAY))
        assertEquals(Failed(LaunchFailure.NOT_STARTED), launchOutcome(LaunchCode.NOT_STARTED))
        assertEquals(Failed(LaunchFailure.NO_HELPER), launchOutcome(LaunchCode.NO_HELPER))
    }

    /** The first two cross the binder: they are what the helper returns, whatever the names become. The third is the app's, and stays clear of them. */
    @Test
    fun theCodesKeepTheirValues() {
        assertEquals(-1, LaunchCode.NO_DISPLAY)
        assertEquals(-2, LaunchCode.NOT_STARTED)
        assertEquals(-3, LaunchCode.NO_HELPER)
    }

    @Test
    fun anUnknownNegativeCodeIsNoDisplayNeverAStart() {
        for (code in listOf(-4, -100, Int.MIN_VALUE)) assertEquals("$code", Failed(LaunchFailure.NO_DISPLAY), launchOutcome(code))
    }
}
