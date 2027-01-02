package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Test

/** Non-square car pixels. */
class PixelAspectTest {
    @Test fun theHeadUnitsValueIsOffByDefault() {
        assertEquals(1f, PixelAspect.factor(null, 11_500, useReported = false), 0f)
        assertEquals(1f, PixelAspect.factor(null, 11_000, useReported = false), 0f)
        // A rule's value (the built-in table for older head units) still applies.
        assertEquals(1.15f, PixelAspect.factor(1.15f, null, useReported = false), 1e-6f)
    }

    @Test fun theHeadUnitsValueIsUsedWhenAskedFor() {
        assertEquals(1.15f, PixelAspect.factor(null, 11_500, useReported = true), 1e-6f)
        assertEquals(0.9f, PixelAspect.factor(null, 9_000, useReported = true), 1e-6f)
        assertEquals(1f, PixelAspect.factor(null, null, useReported = true), 0f)
        // A vehicles.json rule (the built-in table) sets it for a unit that can't say.
        assertEquals(1.15f, PixelAspect.factor(1.15f, null, useReported = true), 1e-6f)
    }

    @Test fun anOverrideWinsAndNonsenseIsIgnored() {
        assertEquals(1f, PixelAspect.factor(1f, 11_500, useReported = true), 0f)
        assertEquals(1f, PixelAspect.factor(null, 0, useReported = true), 0f)
        assertEquals(1f, PixelAspect.factor(null, 100_000, useReported = true), 0f)
    }

    @Test fun wideSquarePixelsWidenTheLayoutTallOnesHeightenIt() {
        assertEquals(1472 to 720, PixelAspect.logicalSize(1280, 720, 1.15f))
        assertEquals(800 to 533, PixelAspect.logicalSize(800, 480, 0.9f))
        assertEquals(800 to 480, PixelAspect.logicalSize(800, 480, 1f))
    }
}
