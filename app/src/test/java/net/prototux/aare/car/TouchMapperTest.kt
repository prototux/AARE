package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchMapperTest {
    /** Builds a mapper the way CarSession does, from a video frame and its margins: for a car whose touches are scaled, or [asSent]. */
    private fun mapper(touchW: Int, touchH: Int, videoW: Int, videoH: Int, marginX: Int, marginY: Int) =
        TouchMapper(touchW, touchH, ProjectionLayout.of(videoW, videoH, marginX, marginY, null, null), scaled = true)

    private fun asSent(touchW: Int, touchH: Int, videoW: Int, videoH: Int, marginX: Int, marginY: Int) =
        TouchMapper(touchW, touchH, ProjectionLayout.of(videoW, videoH, marginX, marginY, null, null))

    /** Whatever touchscreen a car declares, its touches are pixels of what it shows: [frame] less [margin]. */
    @Test
    fun theDeclaredPanelDoesntMoveATouch() {
        class Car(val panel: Pair<Int, Int>, val frame: Pair<Int, Int>, val margin: Pair<Int, Int> = 0 to 0)
        val cars = listOf(
            Car(1280 to 720, 1280 to 720), // the same: most cars
            Car(0 to 0, 1920 to 1080, 0 to 360), // none
            Car(-1 to 480, 1920 to 1080, 0 to 360),
            Car(800 to 480, 1920 to 1080, 0 to 440), // smaller than the picture
            Car(1024 to 600, 1280 to 720),
            Car(800 to 480, 1280 to 720),
            Car(1200 to 1244, 1920 to 1080, 878 to 0), // larger, of the same shape
            Car(1920 to 1080, 1280 to 720),
            Car(1280 to 720, 1280 to 720, 256 to 120),
            Car(1280 to 720, 1280 to 720, 0 to 245), // larger, of another shape
            Car(1920 to 1080, 1920 to 1080, 0 to 360),
            Car(2000 to 810, 1920 to 1080, 108 to 388),
            Car(800 to 480, 800 to 480, 0 to 160),
            Car(800 to 686, 800 to 480),
            Car(800 to 450, 1280 to 720, 618 to 0), // wider and lower
            Car(480 to 800, 800 to 480), // turned
            Car(32767 to 32767, 1280 to 720),
        )
        for (car in cars) {
            val name = "${car.panel} on ${car.frame} less ${car.margin}"
            val m = asSent(car.panel.first, car.panel.second, car.frame.first, car.frame.second, car.margin.first, car.margin.second)
            val left = car.margin.first / 2
            val top = car.margin.second / 2
            val right = car.frame.first - car.margin.first - 1
            val bottom = car.frame.second - car.margin.second - 1
            for ((x, y) in listOf(0 to 0, right to 0, 0 to bottom, right to bottom, right / 2 to bottom / 2)) {
                m.observe(x, y) // no touch changes where the next one lands
                assertEquals(name, (x + left).toFloat(), m.mapX(x), 0.001f)
                assertEquals(name, (y + top).toFloat(), m.mapY(y), 0.001f)
            }
        }
    }

    /** Margins the car sends side by side, not as a sum split in two. */
    @Test
    fun asSentCountsFromTheTopLeftOfWhatTheCarShows() {
        val m = TouchMapper(1920, 1080, ProjectionLayout.of(1920, 1080, 0, 0, net.prototux.aare.link.Sides(100, 40, 20, 200), null))
        assertEquals(100f, m.mapX(0), 0.001f)
        assertEquals(40f, m.mapY(0), 0.001f)
        assertEquals(1899f, m.mapX(1799), 0.001f)
        assertEquals(880f, m.mapY(1079), 0.001f) // past what it shows: the edge
    }

    @Test
    fun zeroSizedHyundaiPanelUsesVisibleVideoCoordinates() {
        val m = mapper(0, 0, 1920, 1080, 0, 360)
        assertEquals(1920, m.panelWidth)
        assertEquals(720, m.panelHeight)
        // Actual first touch from the Kona log. Previously (1384320, 261540).
        assertEquals(721f, m.mapX(721), 0.001f)
        assertEquals(543f, m.mapY(363), 0.001f)
        assertEquals(180f, m.mapY(0), 0.001f)
        assertEquals(899f, m.mapY(719), 0.001f)
    }

    @Test
    fun validPanelStillScalesIntoVisibleVideoAndOffsetsMargins() {
        val m = mapper(1280, 480, 1920, 1080, 0, 360)
        assertEquals(960f, m.mapX(640), 0.001f)
        assertEquals(540f, m.mapY(240), 0.001f)
    }

    @Test
    fun dimensionsFallBackIndependentlyWithoutDiscardingValidAxis() {
        val missingWidth = mapper(-1, 480, 1920, 1080, 0, 360)
        assertEquals(721f, missingWidth.mapX(721), 0.001f)
        assertEquals(540f, missingWidth.mapY(240), 0.001f)
        val missingHeight = mapper(1280, 0, 1920, 1080, 0, 360)
        assertEquals(960f, missingHeight.mapX(640), 0.001f)
        assertEquals(543f, missingHeight.mapY(363), 0.001f)
    }

    @Test
    fun fallbackWithHorizontalAndVerticalMargins() {
        val m = mapper(0, 0, 1280, 720, 256, 120)
        assertEquals(128f, m.mapX(0), 0.001f)
        assertEquals(60f, m.mapY(0), 0.001f)
        assertEquals(640f, m.mapX(512), 0.001f)
        assertEquals(360f, m.mapY(300), 0.001f)
    }

    /**
     * Ford SYNC 4 (Mustang Mach-E, #74): a 1920x1080 frame with 878 px of width margin (visible
     * 1042x1080), the unit declares a 1200x1244 panel but reports touches in visible-area pixels.
     * The declared panel is strictly larger than the visible area and the same shape, so the mapper
     * recognises the visible-pixel case and maps 1:1 + margin — the bottom rail (y up to 1062) and
     * the far right edge become reachable, which scaling by 1200x1244 would put ~13% short.
     */
    @Test
    fun fordVisiblePixelPanelMapsOneToOneIntoVisibleArea() {
        val m = mapper(1200, 1244, 1920, 1080, 878, 0)
        assertEquals(1042, m.panelWidth)
        assertEquals(1080, m.panelHeight)
        assertEquals(439f, m.mapX(0), 0.001f)        // left edge sits past the left margin
        assertEquals(1462f, m.mapX(1023), 0.001f)    // far-right tap: 1023 + 439
        assertEquals(0f, m.mapY(0), 0.001f)
        assertEquals(1062f, m.mapY(1062), 0.001f)    // bottom rail is reachable
    }

    /**
     * A Zlink unit declares a 1280x720 panel on a 1280x720 frame and 134 px of margin above and
     * below (visible 1280x452). The reports are pixels of that strip, not of the 720-tall frame.
     * Scaling 720 into 452 lands the centre (raw y 226) near 276, about 84 px high, and the miss
     * grows toward the bottom. The margins stay: they are the rows the unit shows, and dropping
     * them draws the UI into the band it crops.
     */
    @Test
    fun panelEqualToTheFrameMapsOneToOneAsSent() {
        val m = asSent(1280, 720, 1280, 720, 0, 268)
        assertEquals(1280, m.panelWidth)
        assertEquals(452, m.panelHeight)             // y is the strip, not the declared 720
        assertEquals(0f, m.mapX(0), 0.001f)
        assertEquals(134f, m.mapY(0), 0.001f)        // top of the strip
        assertEquals(640f, m.mapX(640), 0.001f)
        assertEquals(360f, m.mapY(226), 0.001f)      // centre
        assertEquals(1279f, m.mapX(1279), 0.001f)
        assertEquals(585f, m.mapY(451), 0.001f)      // bottom of the strip
    }

    /**
     * Citroën, Marelli IVI2020 (#172): an 800x480 panel declared, 1920x640 of the 1920x1080 frame shown.
     * Real taps on known places land there as sent; counted in the panel, hundreds of pixels beside.
     */
    @Test
    fun citroenTapsLandWhereTheFingerWasAsSent() {
        val taps = listOf((246 to 78) to (230 to 297), (1688 to 95) to (1690 to 297), (1686 to 534) to (1690 to 783),
            (241 to 555) to (230 to 783), (961 to 313) to (960 to 540))
        for ((raw, target) in taps) {
            val m = asSent(800, 480, 1920, 1080, 0, 440)
            assertEquals(target.first.toFloat(), m.mapX(raw.first), 30f)
            assertEquals(target.second.toFloat(), m.mapY(raw.second), 30f)
        }
        // The first tap of a session, counted in the declared panel.
        assertEquals(590f, mapper(800, 480, 1920, 1080, 0, 440).mapX(246), 1f)
    }

    /** At a lower resolution too: the car is told which picture it gets, and counts in that one. */
    @Test
    fun asSentHoldsForTheResolutionInUse() {
        val m = TouchMapper(1920, 1080, ProjectionLayout.of(1280, 720, 0, 0, null, null), nativeWidth = 1920, nativeHeight = 1080)
        assertEquals(640f, m.mapX(640), 0.001f)
        assertEquals(360f, m.mapY(360), 0.001f)
    }

    @Test
    fun theLogSaysWhereATouchLandsEitherWay() {
        assertEquals("246,78 (declared 800x480, visible 1920x640; counted in 800x480, lands at 590,324; as sent 246,298)",
            mapper(800, 480, 1920, 1080, 0, 440).explain(246, 78))
        assertEquals("246,78 (declared 800x480, visible 1920x640; used as sent; as sent 246,298; in the declared panel 590,324)",
            asSent(800, 480, 1920, 1080, 0, 440).explain(246, 78))
        assertEquals("246,78 (declared 0x0, visible 1920x640; used as sent; as sent 246,298)",
            asSent(0, 0, 1920, 1080, 0, 440).explain(246, 78))
    }

    /** Scaled, a unit that declares the same: its whole panel onto the visible area. */
    @Test
    fun panelEqualToTheFrameIsScaledOnAUnitThatNeedsIt() {
        val m = mapper(1280, 720, 1280, 720, 0, 268)
        assertEquals(720, m.panelHeight)
        assertEquals(134f, m.mapY(0), 0.001f)
        assertEquals(360f, m.mapY(360), 0.5f)        // centre
        assertEquals(585f, m.mapY(719), 1f)          // bottom of the strip
    }

    /** A panel genuinely larger than the visible area, but a different shape, is scaled down (not visible-pixels). */
    @Test
    fun honestLargerPanelOfDifferentShapeIsDownscaled() {
        val m = mapper(2000, 2000, 1920, 1080, 878, 0)
        assertEquals(2000, m.panelWidth)             // treated as a real panel, not visible pixels
        assertEquals(960f, m.mapX(1000), 0.001f)     // 1000 * 1042/2000 + 439
        assertEquals(540f, m.mapY(1000), 0.001f)     // 1000 * 1080/2000
    }

    /** A coordinate beyond the declared panel proves it is too small: that axis falls back to visible. */
    @Test
    fun underDeclaredPanelLatchesToVisibleArea() {
        val m = mapper(100, 100, 1000, 1000, 0, 0)
        assertEquals(100, m.panelWidth)
        m.observe(500, 50)                           // x past the 100-px panel, y within it
        assertEquals(1000, m.panelWidth)             // x axis latched to the visible area
        assertEquals(100, m.panelHeight)             // y axis untouched
        assertEquals(500f, m.mapX(500), 0.001f)
    }

    /** Mapped output is clamped to the visible area, so a stray report never dispatches off-surface. */
    @Test
    fun outputIsClampedToTheVisibleArea() {
        val m = mapper(1000, 1000, 1000, 1000, 0, 0)
        assertEquals(1000f, m.mapX(1200), 0.001f)    // beyond the right edge clamps to it
        assertTrue(m.mapX(-20) >= 0f)                // never negative
    }

    /**
     * #269: the car offers 1080p, its panel is 1920x1080, and a lower resolution was picked (720p).
     * The panel is larger than the stream's visible area, but it's the car's screen: scale it,
     * don't take it for visible-area pixels (which put every tap 1.5x off).
     */
    @Test
    fun lowerResolutionStillScalesTheCarsOwnPanel() {
        val m = TouchMapper(1920, 1080, ProjectionLayout.of(1280, 720, 0, 0, null, null), nativeWidth = 1920, nativeHeight = 1080, scaled = true)
        assertEquals(1920, m.panelWidth)
        assertEquals(640f, m.mapX(960), 0.001f)
        assertEquals(360f, m.mapY(540), 0.001f)
        assertEquals(1280f, m.mapX(1919), 1f)
    }

    /** A Mach-E-like unit (touches in its visible pixels) with a lower stream: map from its own visible area. */
    @Test
    fun visiblePixelUnitWithALowerStreamMapsFromItsVisibleArea() {
        val m = TouchMapper(1200, 1244, ProjectionLayout.of(781, 810, 0, 0, null, null), nativeWidth = 1042, nativeHeight = 1080, scaled = true)
        assertEquals(1042, m.panelWidth)
        assertEquals(1080, m.panelHeight)
        assertEquals(390.5f, m.mapX(521), 0.5f)
        assertEquals(810f, m.mapY(1080), 0.5f)
    }
}
