package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapSpanTest {
    @Test
    fun neighboursMeetOnTheSamePixelAtAnyDensity() {
        // Three cards with no gap across 853.33 dp, at fractional densities.
        val widths = listOf(284.44f, 284.45f, 284.44f)
        for (density in listOf(1f, 1.5f, 1.75f, 2.625f, 0.85f)) {
            var left = 0f
            var lastEnd = 0
            widths.forEachIndexed { i, w ->
                val (start, length) = snapSpan(left, w, density)
                if (i > 0) assertEquals("density $density, card $i", lastEnd, start)
                lastEnd = start + length
                left += w
            }
        }
    }
}
