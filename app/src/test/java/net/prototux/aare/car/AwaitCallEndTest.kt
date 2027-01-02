package net.prototux.aare.car

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwaitCallEndTest {
    @Test
    fun goesOnOnceTheCallHasEnded() = runBlocking {
        var looks = 0
        assertTrue(awaitCallEnd(limitMs = 10_000, everyMs = 1) { ++looks < 4 })
        assertEquals(4, looks)
    }

    @Test
    fun givesUpOnACallThatGoesOn() = runBlocking { assertFalse(awaitCallEnd(limitMs = 50, everyMs = 1) { true }) }
}
