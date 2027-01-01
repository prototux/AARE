package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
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

    @Test fun aLowCardDropsItsCoverRow() {
        // 800x480 with a map and three cards: 251 dp, where the buttons were left about 39 dp high.
        assertTrue(mediaCardLow(251.dp, 76.dp))
        assertTrue(mediaCardLow(192.dp, 76.dp))
        assertFalse(mediaCardLow(288.dp, 76.dp))
        // Smaller touch targets need less.
        assertFalse(mediaCardLow(270.dp, 54.dp))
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
