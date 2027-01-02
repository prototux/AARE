package net.prototux.aare.service

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundTypesTest {
    private val needed = 0b0011
    private val mic = 0b0100
    private val location = 0b1000

    @Test fun `both extra types are tried first, then each, then none`() {
        assertEquals(listOf(needed or mic or location, needed or mic, needed or location, needed), foregroundTypeAttempts(needed, mic, location))
    }

    @Test fun `nothing is tried twice`() {
        assertEquals(listOf(needed or mic, needed), foregroundTypeAttempts(needed, mic, 0))
        assertEquals(listOf(needed or location, needed), foregroundTypeAttempts(needed, 0, location))
        assertEquals(listOf(needed), foregroundTypeAttempts(needed, 0, 0))
    }
}
