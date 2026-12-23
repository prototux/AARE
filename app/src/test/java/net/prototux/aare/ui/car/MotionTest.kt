package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    /** Never to less than half at once (that skips pixels), and in the end just the size asked for, in the picture's shape. */
    @Test fun aPictureShrinksByHalves() {
        for ((w, h) in listOf(128 to 128, 512 to 512, 1000 to 640, 333 to 777)) for (px in listOf(48, 56, 111)) {
            val sizes = shrinkingSizes(w, h, px)
            var before = minOf(w, h)
            for ((a, b) in sizes) {
                val side = minOf(a, b)
                assertTrue("$w x $h to $px: $sizes", side * 2 >= before && side < before)
                assertEquals(w.toDouble() / h, a.toDouble() / b, 0.03)
                before = side
            }
            assertEquals(px, before)
        }
    }

    @Test fun oneNoLargerStaysAsItIs() {
        assertEquals(emptyList<Any>(), shrinkingSizes(48, 48, 48))
        assertEquals(emptyList<Any>(), shrinkingSizes(40, 96, 48))
    }
}
