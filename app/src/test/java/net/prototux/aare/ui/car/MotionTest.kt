package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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

    /** YouTube's covers are 4:3 or square, with a 16:9 film between two bars. */
    @Test fun aFilmsCoverLosesItsBars() {
        assertEquals(45, filmBar(480, 360))
        assertEquals(140, filmBar(640, 640))
        assertEquals("already a film's shape", 0, filmBar(1280, 720))
        assertEquals("wider than a film", 0, filmBar(1000, 400))
        assertTrue(allBlack(intArrayOf(0xFF000000.toInt(), 0xFF0A0C08.toInt())))
        assertTrue(!allBlack(intArrayOf(0xFF000000.toInt(), 0xFF203040.toInt())))
    }

    @Test fun aPictureIsMadeSmallerOncePerSize() {
        var made = 0
        val small = MadeOnce<StringBuilder> { picture, px -> if (px >= 100) picture else StringBuilder("$picture in $px").also { made++ } }
        val icon = StringBuilder("icon")
        val first = small.of(icon, 48)
        assertSame(first, small.of(icon, 48))
        assertEquals("icon in 92", small.of(icon, 92).toString())
        assertEquals("another one has its own", "cover in 48", small.of(StringBuilder("cover"), 48).toString())
        assertEquals(3, made)
        assertSame("large enough as it is", icon, small.of(icon, 100))
        // A size that changes all the time doesn't fill the memory.
        for (px in 1..50) small.of(icon, px)
        assertTrue(first !== small.of(icon, 48))
    }
}
