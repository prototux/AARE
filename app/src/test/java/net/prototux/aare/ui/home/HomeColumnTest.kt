package net.prototux.aare.ui.home

import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeColumnTest {
    @Test fun `the picture takes the room there is, within its limits`() {
        assertEquals(300, roomyHeight(100, 300, 800))
        assertEquals(220, roomyHeight(100, 300, 220))
        assertEquals(100, roomyHeight(100, 300, 40))
    }

    @Test fun `in something that scrolls the picture has its full height`() {
        assertEquals(300, roomyHeight(100, 300, Constraints.Infinity))
    }

    @Test fun `a small phone or large text puts the tiles' words next to their icons`() {
        assertFalse(isTight(800.dp, 1f))
        assertTrue(isTight(600.dp, 1f))
        assertTrue(isTight(800.dp, 1.3f))
        // Smaller text than usual doesn't make a small screen large.
        assertTrue(isTight(600.dp, 0.85f))
    }
}
