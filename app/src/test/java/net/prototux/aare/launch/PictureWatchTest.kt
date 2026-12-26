package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Test

class PictureWatchTest {
    private var now = 0L
    private val checks = ArrayList<Pair<Long, () -> Unit>>()
    private val logged = ArrayList<String>()
    private var asked = 0
    private var startedOver = 0
    private val watch = PictureWatch("org.example, home", { now }, { ms, check -> checks += (now + ms) to check }, { asked++ }, { startedOver++ }, { logged += it })

    private fun runTo(time: Long) {
        now = time
        val due = checks.filter { it.first <= now }
        checks.removeAll(due)
        due.forEach { it.second() }
    }

    @Test
    fun aPictureInTimeIsOneLine() {
        watch.handed(800, 480, starting = false)
        now = 90
        watch.frameArrived()
        watch.drawn()
        // The pictures after it say nothing.
        watch.frameArrived()
        watch.drawn()
        runTo(5_000)
        assertEquals(listOf("app picture (org.example, home, 800x480, app running): shown after 0.09 s"), logged)
        assertEquals(0, asked)
    }

    @Test
    fun aBlackScreenIsToldAndAPictureAskedForOnce() {
        watch.handed(800, 480, starting = false)
        // The view draws as it is laid out: that is not the app's picture.
        watch.drawn()
        runTo(400)
        assertEquals(listOf("app picture (org.example, home, 800x480, app running): BLACK, no picture for 0.40 s, asking for one again"), logged)
        assertEquals(1, asked)
        runTo(700)
        watch.frameArrived()
        watch.drawn()
        assertEquals("app picture (org.example, home, 800x480, app running): came at last, after 0.70 s", logged.last())
        assertEquals(2, logged.size)
        assertEquals(1, asked)
    }

    @Test
    fun aScreenThatStaysBlackGetsANewDisplayOnce() {
        watch.handed(800, 480, starting = false)
        runTo(400)
        assertEquals(0, startedOver)
        runTo(3_400)
        assertEquals(1, startedOver)
        assertEquals("app picture (org.example, home, 800x480, app running): still BLACK after 3.40 s, opening the app on a new display", logged.last())
        // The new one is black too: not over and over.
        watch.handed(800, 480, starting = true)
        runTo(13_400)
        runTo(16_400)
        assertEquals(1, startedOver)
        // Once a picture was seen, the next black screen gets its try again.
        watch.frameArrived()
        watch.drawn()
        watch.handed(800, 600, starting = false)
        runTo(16_800)
        runTo(19_800)
        assertEquals(2, startedOver)
    }

    @Test
    fun aPictureAskedForAgainThatComesKeepsTheDisplay() {
        watch.handed(800, 480, starting = false)
        runTo(400)
        now = 900
        watch.frameArrived()
        watch.drawn()
        runTo(5_000)
        assertEquals(0, startedOver)
    }

    @Test
    fun aPictureThatCameButWasNotDrawnIsToldApart() {
        watch.handed(800, 480, starting = false)
        watch.frameArrived()
        runTo(400)
        assertEquals(listOf("app picture (org.example, home, 800x480, app running): BLACK, a picture came but was not drawn for 0.40 s, asking for one again"), logged)
        // The display works: it is not made anew.
        runTo(5_000)
        assertEquals(0, startedOver)
    }

    @Test
    fun anAppBeingStartedGetsItsTime() {
        watch.handed(800, 480, starting = true)
        runTo(3_000)
        assertEquals(emptyList<String>(), logged)
        runTo(10_000)
        assertEquals(1, logged.size)
    }

    @Test
    fun aScreenLeftBeforeItsPictureIsToldAndNotAskedFor() {
        watch.handed(800, 480, starting = false)
        now = 200
        watch.gone()
        runTo(5_000)
        assertEquals(listOf("app picture (org.example, home, 800x480, app running): left after 0.20 s without a picture"), logged)
        assertEquals(0, asked)
    }

    @Test
    fun onlyTheLastSurfaceIsWatched() {
        watch.handed(800, 480, starting = false)
        now = 300
        watch.handed(800, 600, starting = false)
        runTo(450)
        assertEquals(emptyList<String>(), logged)
        watch.frameArrived()
        watch.drawn()
        assertEquals(listOf("app picture (org.example, home, 800x600, app running): shown after 0.15 s"), logged)
    }

    /** An Android Auto screen that is built anew for another size isn't asked again, and so started over, meanwhile. */
    @Test
    fun oneThatIsBuiltAnewHasMoreTime() {
        val patient = PictureWatch("org.example, home", { now }, { ms, check -> checks += (now + ms) to check }, { asked++ }, { startedOver++ }, { logged += it }, PictureWatch.REBUILDING_MS)
        patient.handed(800, 480, starting = false)
        runTo(600)
        assertEquals(0, asked)
        patient.frameArrived()
        patient.drawn()
        runTo(5_000)
        assertEquals(listOf("app picture (org.example, home, 800x480, app running): shown after 0.60 s"), logged)
        assertEquals(0, asked)
    }
}
