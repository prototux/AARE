package net.prototux.aare.launch

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fingers on a launched app's picture reach it as a phone's own screen would tell of them. */
class FingersTest {
    private val told = ArrayList<String>()
    private val fingers = Fingers { downTime, eventTime, action, all ->
        val name = when (action and 0xff) {
            MotionEvent.ACTION_DOWN -> "down"
            MotionEvent.ACTION_UP -> "up"
            MotionEvent.ACTION_MOVE -> "move"
            MotionEvent.ACTION_CANCEL -> "cancel"
            MotionEvent.ACTION_POINTER_DOWN -> "another down #${action shr 8}"
            MotionEvent.ACTION_POINTER_UP -> "another up #${action shr 8}"
            else -> "?"
        }
        told += "$name@$downTime/$eventTime " + all.joinToString { "${it.id}:${it.x.toInt()},${it.y.toInt()}" }
    }

    private fun came(id: Long, x: Int, y: Int) = Fingers.Report(id, x.toFloat(), y.toFloat(), pressed = true, came = true)
    private fun stays(id: Long, x: Int, y: Int) = Fingers.Report(id, x.toFloat(), y.toFloat(), pressed = true, came = false)
    private fun gone(id: Long, x: Int, y: Int) = Fingers.Report(id, x.toFloat(), y.toFloat(), pressed = false, came = false)

    @Test fun aTapAndADrag() {
        fingers.take(10, listOf(came(7, 1, 2)))
        fingers.take(20, listOf(stays(7, 3, 4)))
        fingers.take(30, listOf(gone(7, 3, 5)))
        assertEquals(listOf("down@10/10 0:1,2", "move@10/20 0:3,4", "up@10/30 0:3,5"), told)
    }

    @Test fun aPinch() {
        fingers.take(10, listOf(came(7, 100, 100)))
        fingers.take(15, listOf(stays(7, 100, 100), came(8, 200, 200)))
        fingers.take(20, listOf(stays(7, 90, 90), stays(8, 210, 210)))
        fingers.take(30, listOf(gone(7, 90, 90), stays(8, 211, 211)))
        fingers.take(35, listOf(stays(8, 220, 220)))
        fingers.take(40, listOf(gone(8, 220, 220)))
        assertEquals(listOf(
            "down@10/10 0:100,100",
            "another down #1@10/15 0:100,100, 1:200,200",
            "move@10/20 0:90,90, 1:210,210",
            "another up #0@10/30 0:90,90, 1:211,211",
            "move@10/35 1:220,220",
            "up@10/40 1:220,220",
        ), told)
    }

    @Test fun aFingerThatComesBackGetsTheFreeId() {
        fingers.take(10, listOf(came(1, 0, 0), came(2, 5, 5)))
        fingers.take(20, listOf(gone(1, 0, 0), stays(2, 5, 5)))
        fingers.take(30, listOf(stays(2, 5, 5), came(3, 9, 9)))
        assertEquals("another down #1@10/30 1:5,5, 0:9,9", told.last())
    }

    @Test fun fingersThatRestSayNothing() {
        fingers.take(10, listOf(came(1, 0, 0)))
        assertTrue(fingers.take(20, listOf(stays(1, 0, 0))))
        assertEquals(1, told.size)
    }

    @Test fun aFingerFromBesideThePictureIsNotTheApps() {
        assertFalse(fingers.take(10, listOf(stays(1, 0, 0))))
        assertFalse(fingers.take(20, listOf(gone(1, 0, 0))))
        assertEquals(emptyList<String>(), told)
    }

    @Test fun aPictureThatGoesAwayCancels() {
        fingers.cancel(5)
        fingers.take(10, listOf(came(1, 1, 1), came(2, 2, 2)))
        told.clear()
        fingers.cancel(20)
        fingers.cancel(30)
        assertEquals(listOf("cancel@10/20 0:1,1, 1:2,2"), told)
    }
}
