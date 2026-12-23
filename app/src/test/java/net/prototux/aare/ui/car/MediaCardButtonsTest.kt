package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCardButtonsTest {
    @Test fun threeFullSizeButtonsOrOnlyPlayPause() {
        assertTrue(mediaSkipsFit(228.dp, 76.dp))
        assertTrue(mediaSkipsFit(300.dp, 76.dp))
        // The narrowest media card (140 dp, less the padding): play/pause alone, never three at ~37 dp.
        assertFalse(mediaSkipsFit(112.dp, 76.dp))
        assertFalse(mediaSkipsFit(227.dp, 76.dp))
    }

    @Test fun theCoverIsOnTopWhereThereIsRoomForIt() {
        val film = 16f / 9
        // The card on the F-150 Lightning beside the map, with the weather open and the calendar minimized.
        assertEquals("the whole film", 135f, coverHeight(240f, 336f, film, 76f)!!, 0.1f)
        assertEquals("a square one is cut to the room", 136f, coverHeight(240f, 336f, 1f, 76f)!!, 0.1f)
        assertEquals("the whole square", 240f, coverHeight(240f, 600f, 1f, 76f)!!, 0.1f)
        assertEquals("a wide one to half the width", 120f, coverHeight(240f, 600f, 3f, 76f)!!, 0.1f)
        assertNull("too low", coverHeight(292f, 255f, film, 76f))
        assertNull("too wide", coverHeight(500f, 700f, film, 76f))
    }

    @Test fun aLineDoesNotEndInsideAWord() {
        val title = "МАНДРІВНИКИ. Що далі"
        assertTrue(splitsWord(title, 10))
        assertTrue("the full stop stays with its word", splitsWord(title, 11))
        assertFalse(splitsWord(title, 12))
        assertFalse(splitsWord(title, 13))
        assertFalse("after a hyphen", splitsWord("Rock-Pop", 5))
        assertFalse("written without spaces", splitsWord("\u97F3\u697D\u756A\u7D44", 2))
        assertFalse("the end of the text", splitsWord(title, title.length))
    }
}

class QueueCardTest {
    private val queue = (0..19).toList()

    @Test fun parkedShowsTheWholeQueue() = org.junit.Assert.assertEquals(queue, queueShown(queue, 5, driving = false))

    @Test fun drivingShowsTheCurrentTrackAndAFewNext() =
        org.junit.Assert.assertEquals((5..10).toList(), queueShown(queue, 5, driving = true))

    @Test fun drivingNearTheEndShowsWhatIsLeft() =
        org.junit.Assert.assertEquals(listOf(18, 19), queueShown(queue, 18, driving = true))
}
