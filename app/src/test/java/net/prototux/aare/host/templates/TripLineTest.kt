package net.prototux.aare.host.templates

import org.junit.Assert.assertEquals
import org.junit.Test

class TripLineTest {
    private val widths = listOf(90f, 60f, 70f) // arrival, time left, distance left

    @Test
    fun `all values show where they fit, the gaps counted`() {
        assertEquals(3, valuesThatFit(widths, gap = 14f, room = 248f))
        assertEquals(2, valuesThatFit(widths, gap = 14f, room = 247f))
    }

    @Test
    fun `a narrow map keeps the arrival, then nothing rather than half a value`() {
        assertEquals(1, valuesThatFit(widths, gap = 14f, room = 100f))
        assertEquals(0, valuesThatFit(widths, gap = 14f, room = 80f))
    }

    @Test
    fun `an app that sends no values shows no line`() = assertEquals(0, valuesThatFit(emptyList(), gap = 14f, room = 300f))
}
