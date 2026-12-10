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
}
