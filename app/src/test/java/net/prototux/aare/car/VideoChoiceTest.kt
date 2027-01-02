package net.prototux.aare.car

import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer
import org.junit.Assert.assertEquals
import org.junit.Test

/** Choosing among the head unit's video offers by the size the car shows. */
class VideoChoiceTest {
    private val h264 = VideoCodecKind.H264

    private fun offer(width: Int, height: Int, widthMargin: Int = 0, heightMargin: Int = 0) =
        VideoOffer(width, height, fps = 30, codecName = "H264_BP", widthMargin = widthMargin, heightMargin = heightMargin)

    @Test fun aWideScreenOffered1080WithMarginsFitsA720Limit() {
        val offers = listOf(offer(1280, 720), offer(1920, 1080, heightMargin = 360))
        assertEquals(1, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 720, prefer60 = false, codec = h264))
    }

    @Test fun withoutMarginsTheLimitStillApplies() {
        val offers = listOf(offer(1280, 720), offer(1920, 1080))
        assertEquals(0, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 720, prefer60 = false, codec = h264))
    }

    /** vehicles.json videoResolutions (800x480 for Subaru's Harman units). */
    @Test fun listedResolutionsAreTheOnlyOnesPicked() {
        val offers = listOf(offer(1280, 720), offer(800, 480))
        assertEquals(1, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 1080, prefer60 = false, codec = h264, resolutions = setOf("800x480")))
        assertEquals(0, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 1080, prefer60 = false, codec = h264, resolutions = null))
    }

    @Test fun listedResolutionsTheCarDoesntOfferAreIgnored() {
        val offers = listOf(offer(1280, 720), offer(1920, 1080))
        assertEquals(0, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 720, prefer60 = false, codec = h264, resolutions = setOf("800x480")))
    }

    /** Ford's 15.5" portrait screen (1920x1080, 878 px of margin, #105), if a car also offered 1440p in that shape. */
    @Test fun aFordShaped1440pNeedsTheHigherLimit() {
        val offers = listOf(offer(1920, 1080, widthMargin = 878), offer(2560, 1440, widthMargin = 1170))
        assertEquals(0, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 1080, prefer60 = false, codec = h264))
        assertEquals(1, VideoChoice.chooseVideo(offers, emptyList(), maxHeight = 1440, prefer60 = false, codec = h264))
        // Only 1080p offered: a higher limit changes nothing.
        assertEquals(0, VideoChoice.chooseVideo(offers.take(1), emptyList(), maxHeight = 1440, prefer60 = false, codec = h264))
    }

    @Test fun theOffersAreDescribedForTheLog() {
        val offers = listOf(offer(1920, 1080, widthMargin = 878), offer(1280, 720))
        assertEquals("#0 1920x1080@30 (shows 1042x1080) 0dpi H264_BP, #1 1280x720@30 0dpi H264_BP", VideoChoice.describeOffers(offers))
    }

    @Test fun theVisibleSizeIsTheResolutionLessTheMargins() {
        assertEquals(1920 to 720, VideoChoice.visibleSize(offer(1920, 1080, heightMargin = 360)))
        assertEquals(1280 to 720, VideoChoice.visibleSize(offer(1280, 720)))
    }
}
