package net.prototux.aare.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CarPreviewScaleTest {
    @Test fun aWideCarFitsThePhonesWidth() = assertEquals(0.75f, previewScale(900f, 400f, 1200, 400), 1e-4f)

    @Test fun aTallerCarFitsThePhonesHeight() = assertEquals(0.5f, previewScale(900f, 400f, 1200, 800), 1e-4f)

    @Test fun nothingToFitLeavesItAlone() {
        assertEquals(1f, previewScale(900f, 400f, 0, 400), 0f)
        assertEquals(1f, previewScale(0f, 400f, 1200, 400), 0f)
    }

    @Test fun hostedAppsGetTheDensityTheyAreDrawnAt() {
        // 1700 x 640 dp into 2400 x 1080 px: 1.41 px per dp -> 226 dpi.
        assertEquals(226, previewDpi(2400, 1080, 1700, 640))
        // A small window: not below 120.
        assertEquals(120, previewDpi(600, 300, 1700, 640))
        assertEquals(160, previewDpi(2400, 1080, 0, 640))
    }
}
