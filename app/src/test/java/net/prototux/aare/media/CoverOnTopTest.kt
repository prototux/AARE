package net.prototux.aare.media

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverOnTopTest {
    @Test fun inPortrait() {
        assertTrue(coverOnTop(600.dp, 900.dp))
        assertTrue(coverOnTop(320.dp, 400.dp))
    }

    @Test fun onANearlySquareScreen() = assertTrue(coverOnTop(853.dp, 754.dp))

    @Test fun besideTheTextWhereThatHasRoom() {
        assertFalse(coverOnTop(1232.dp, 600.dp))
        assertFalse(coverOnTop(880.dp, 484.dp))
    }

    @Test fun besideItOnALowScreenWhereItWouldBeTiny() = assertFalse(coverOnTop(400.dp, 364.dp))
}
