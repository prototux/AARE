package net.prototux.aare.ui.car

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldPictureTest {
    private object Frames : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R { delay(4); return onFrame(System.nanoTime()) }
    }

    private class Shot : ImageBitmap {
        override val width = 1042
        override val height = 784
        override val colorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    private fun held(test: suspend CoroutineScope.(HeldPicture) -> Unit) = runBlocking { withContext(Frames) { test(HeldPicture(this)) } }

    @Test fun `it hides the live picture until the app is done, and then goes`() = held { picture ->
        picture.hold { Shot() }
        assertTrue(picture.holds)
        delay(HeldPicture.HOLD_MS - 100)
        assertTrue("let go before the app and Android are done", picture.holds)
        delay(600)
        assertFalse(picture.holds)
    }

    @Test fun `cards folded and opened at once keep the first picture, as the live one isn't ready`() = held { picture ->
        var taken = 0
        picture.hold { taken++; Shot() }
        delay(HeldPicture.HOLD_MS - 100)
        picture.hold { taken++; Shot() }
        delay(HeldPicture.HOLD_MS - 100)
        assertTrue("the time starts again with each change", picture.holds)
        assertEquals(1, taken)
    }

    @Test fun `no picture to hold leaves the live one`() = held { picture ->
        picture.hold { null }
        assertFalse(picture.holds)
    }

    @Test fun `a map goes along with the cards, a film that makes room for them is cut off`() {
        // The F-150 Lightning's screen: the row of cards folded and open, and a column beside the map.
        assertTrue(HeldPicture.stretches(IntSize(1042, 784), Size(1042f, 895f)))
        assertTrue(HeldPicture.stretches(IntSize(1042, 895), Size(1042f, 784f)))
        assertTrue(HeldPicture.stretches(IntSize(741, 991), Size(931f, 991f)))
        assertFalse(HeldPicture.stretches(IntSize(1042, 992), Size(1042f, 586f)))
    }
}
