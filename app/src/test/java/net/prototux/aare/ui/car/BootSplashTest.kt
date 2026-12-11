package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootSplashTest {
    @Test fun frameIsAFullGridWithTheRing() {
        for (t in listOf(0f, 1.3f, 7.9f)) {
            val lines = asciiFrame(t).text.split('\n')
            assertEquals(24, lines.size)
            assertTrue(lines.all { it.length == 64 })
            // the ring is drawn, and not just a smear of the dimmest shade
            assertTrue(lines.joinToString("").count { it in "=!*#\$@" } > 20)
        }
    }
}
