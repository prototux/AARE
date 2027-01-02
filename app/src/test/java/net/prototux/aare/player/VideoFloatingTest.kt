package net.prototux.aare.player

import androidx.compose.ui.unit.dp
import net.prototux.aare.host.CarRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFloatingTest {

    @Test
    fun shortScreenCapsFloatingHeight() {
        // Wide, short head unit (e.g. Mazda ultrawide minus margins): a square video at Large (40%)
        // would be 560 dp tall without the height cap; it must never exceed maxHeightDp.
        val restW = floatingRestWidthDp(maxWidthDp = 1400f, maxHeightDp = 360f, ratio = 1f, sizeIndex = 2)
        assertTrue("rest width $restW must not exceed height * ratio", restW <= 360f + 1e-3f)
        assertEquals(360f, restW, 1e-3f)

        // Expanded (tapped / knob focused) also stays inside the usable height.
        val bigW = floatingTargetWidthDp(maxWidthDp = 1400f, maxHeightDp = 360f, ratio = 16f / 9f, sizeIndex = 2, expanded = true)
        assertTrue("expanded height ${bigW / (16f / 9f)} must fit inside 360 dp", bigW / (16f / 9f) <= 360f + 1e-3f)
    }

    @Test
    fun narrowScreenAllowsShrinkingBelowMinimumFloor() {
        // When 60% of the width is smaller than the 256 dp floor, the minimum gives way instead of throwing.
        val restW = floatingRestWidthDp(maxWidthDp = 300f, maxHeightDp = 600f, ratio = 16f / 9f, sizeIndex = 0)
        assertEquals(180f, restW, 1e-3f)
    }

    @Test
    fun normalScreenUsesPresetSharesAndDoublesOnExpand() {
        val small = floatingRestWidthDp(maxWidthDp = 1200f, maxHeightDp = 700f, ratio = 16f / 9f, sizeIndex = 0)
        val medium = floatingRestWidthDp(maxWidthDp = 1200f, maxHeightDp = 700f, ratio = 16f / 9f, sizeIndex = 1)
        val large = floatingRestWidthDp(maxWidthDp = 1200f, maxHeightDp = 700f, ratio = 16f / 9f, sizeIndex = 2)
        assertEquals(264f, small, 1e-3f)
        assertEquals(360f, medium, 1e-3f)
        assertEquals(480f, large, 1e-3f)

        val expanded = floatingTargetWidthDp(maxWidthDp = 1200f, maxHeightDp = 700f, ratio = 16f / 9f, sizeIndex = 1, expanded = true)
        assertEquals(720f, expanded, 1e-3f)
    }

    @Test
    fun onALayoutDrawnSmallerTheMinimumGrowsWithTheButtons() {
        // Half the car's density: twice the dp on screen, and a button takes twice as many of them.
        fun small(driving: Boolean, scale: Float) =
            floatingTargetWidthDp(maxWidthDp = 1600f, maxHeightDp = 900f, ratio = 16f / 9f, sizeIndex = 0, expanded = false, driving = driving, touchScale = scale)
        for (driving in listOf(false, true)) {
            assertEquals(352f, small(driving, 1f), 1e-3f)
            assertEquals(512f, small(driving, 2f), 1e-3f)
            assertTrue("three buttons side by side", (small(driving, 2f) - 28f) / 3f >= 76f * 2f)
        }
        // A narrow screen still wins over the minimum.
        assertEquals(180f, floatingRestWidthDp(maxWidthDp = 300f, maxHeightDp = 600f, ratio = 16f / 9f, sizeIndex = 0, touchScale = 2f), 1e-3f)
    }

    @Test
    fun whileDrivingItIsSmallAndNeverGrows() {
        fun width(size: Int, expanded: Boolean, driving: Boolean) =
            floatingTargetWidthDp(maxWidthDp = 1200f, maxHeightDp = 700f, ratio = 16f / 9f, sizeIndex = size, expanded = expanded, driving = driving)
        for (size in SIZE_SHARES.indices) for (expanded in listOf(false, true))
            assertEquals(width(0, expanded = false, driving = false), width(size, expanded, driving = true), 1e-3f)
    }

    @Test
    fun knobStepsThroughCornersAndDockStop() {
        // Without docking: 4 corners wrap clockwise and counter-clockwise.
        assertEquals(FloatingMoveStop(3, false), nextFloatingStop(corner = 2, docking = false, canDock = false, delta = 1))
        assertEquals(FloatingMoveStop(0, false), nextFloatingStop(corner = 3, docking = false, canDock = false, delta = 1))
        assertEquals(FloatingMoveStop(3, false), nextFloatingStop(corner = 0, docking = false, canDock = false, delta = -1))

        // With docking: corner 3 -> docking -> corner 0.
        assertEquals(FloatingMoveStop(3, true), nextFloatingStop(corner = 3, docking = false, canDock = true, delta = 1))
        assertEquals(FloatingMoveStop(0, false), nextFloatingStop(corner = 3, docking = true, canDock = true, delta = 1))
        assertEquals(FloatingMoveStop(3, false), nextFloatingStop(corner = 3, docking = true, canDock = true, delta = -1))
        assertEquals(FloatingMoveStop(0, true), nextFloatingStop(corner = 0, docking = false, canDock = true, delta = -1))
    }

    @Test
    fun itDocksOnlyWhereItCanBeSeen() {
        fun beside(app: String?, width: Int, split: Boolean = true) = VideoDock.of(app, splitOn = split, contentWidth = width.dp, cardOnScreen = false)
        assertEquals(VideoDock.BESIDE, beside("media:music", width = 1184))
        // Too narrow for two panes: the second isn't drawn.
        assertNull(beside("media:music", width = 704))
        assertNull(beside("media:music", width = 1184, split = false))
        // Not beside itself, nor beside the launcher.
        assertNull(beside(CarRuntime.VIDEOS_ID, width = 1184))
        assertNull(beside(null, width = 1184))
        // The dashboard's card, on any screen.
        assertEquals(VideoDock.CARD, VideoDock.of(null, splitOn = false, contentWidth = 704.dp, cardOnScreen = true))
    }

    @Test
    fun cornerPropertyRoundTripsAllFourCorners() {
        val saved = VideoFloatingPlace.corner
        try {
            for (c in 0..3) {
                VideoFloatingPlace.corner = c
                assertEquals(c, VideoFloatingPlace.corner)
            }
            VideoFloatingPlace.corner = 0
            assertFalse(VideoFloatingPlace.right)
            assertFalse(VideoFloatingPlace.bottom)
            VideoFloatingPlace.corner = 2
            assertTrue(VideoFloatingPlace.right)
            assertTrue(VideoFloatingPlace.bottom)
        } finally {
            VideoFloatingPlace.corner = saved
        }
    }

    @Test
    fun openPlayingReplacesTopPlayPageAndPreservesQueue() {
        val saved = VideosMemory.stack
        try {
            val a = VideoItem("https://example.invalid/a", "A", liveChannelId = "ch-a")
            val b = VideoItem("https://example.invalid/b", "B", liveChannelId = "ch-b")
            VideosMemory.stack = listOf(VideoPage.Home, VideoPage.Playing(a, listOf(a, b)))
            VideosMemory.openPlaying(b, listOf(a, b))
            assertEquals(listOf(VideoPage.Home, VideoPage.Playing(b, listOf(a, b))), VideosMemory.stack)

            // When not currently on a Playing page, appends Playing on top of browse stack.
            VideosMemory.stack = listOf(VideoPage.Home)
            VideosMemory.openPlaying(a, listOf(a))
            assertEquals(listOf(VideoPage.Home, VideoPage.Playing(a, listOf(a))), VideosMemory.stack)
        } finally {
            VideosMemory.stack = saved
        }
    }
}
