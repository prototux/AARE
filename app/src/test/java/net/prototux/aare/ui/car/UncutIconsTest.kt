package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UncutIconsTest {
    private val green = 0xFF1F7A35.toInt()

    /** A disc of [radius] (half the icon: 1) in the colour [of] gives for a place, on nothing. */
    private fun disc(radius: Float, of: (x: Int, y: Int) -> Int) = IntArray(128 * 128) { i ->
        val (x, y) = i % 128 to i / 128
        val (dx, dy) = (x - 63.5f) / 64 to (y - 63.5f) / 64
        if (dx * dx + dy * dy <= radius * radius) of(x, y) else 0
    }

    @Test fun anIconInOneColorGoesOnInTheCorners() {
        // With a white symbol in the middle.
        assertEquals(green, edgeColor(disc(1f) { x, y -> if (x in 40..88 && y in 40..88) -1 else green }, 128, 128))
    }

    @Test fun aPictureOrASmallerIconDoesNot() {
        assertNull("light above, dark below", edgeColor(disc(1f) { _, y -> if (y < 64) -1 else green }, 128, 128))
        assertNull("it doesn't reach the edge", edgeColor(disc(0.7f) { _, _ -> green }, 128, 128))
    }
}
