package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaIslandTest {

    @Test
    fun islandShowsOnlyWhenParkedWithVisualizerAndRoom() {
        val touch = 76.dp
        // Wide card, parked, visualizer on, track loaded: island enabled.
        assertTrue(
            mediaCardUsesIsland(
                hasBackdrop = true,
                driving = false,
                compact = false,
                narrow = false,
                hasNowPlaying = true,
                skipsFit = true,
                contentWidth = 320.dp,
                touch = touch,
            ),
        )
        // Driving: never hides buttons behind an island (pause stays one tap).
        assertFalse(
            mediaCardUsesIsland(
                hasBackdrop = true,
                driving = true,
                compact = false,
                narrow = false,
                hasNowPlaying = true,
                skipsFit = true,
                contentWidth = 320.dp,
                touch = touch,
            ),
        )
        // Visualizer backdrop off: keeps fixed buttons.
        assertFalse(
            mediaCardUsesIsland(
                hasBackdrop = false,
                driving = false,
                compact = false,
                narrow = false,
                hasNowPlaying = true,
                skipsFit = true,
                contentWidth = 320.dp,
                touch = touch,
            ),
        )
        // Compact or narrow card or no track: keeps fixed buttons.
        assertFalse(mediaCardUsesIsland(true, false, compact = true, false, true, true, 320.dp, touch))
        assertFalse(mediaCardUsesIsland(true, false, false, narrow = true, true, true, 320.dp, touch))
        assertFalse(mediaCardUsesIsland(true, false, false, false, hasNowPlaying = false, true, 320.dp, touch))
        assertFalse(mediaCardUsesIsland(true, false, false, false, true, skipsFit = false, 320.dp, touch))
        // Width fits 3 bare buttons (228 dp) but not the island's pill padding (276 dp): keeps fixed buttons.
        assertFalse(mediaCardUsesIsland(true, false, false, false, true, true, 240.dp, touch))
        assertTrue(mediaCardUsesIsland(true, false, false, false, true, true, 276.dp, touch))
    }

    @Test
    fun islandStaysUpWhilePaused() {
        assertTrue(cardIslandUp(awake = false, playing = false))
        assertTrue(cardIslandUp(awake = true, playing = true))
        assertFalse(cardIslandUp(awake = false, playing = true))
    }
}
