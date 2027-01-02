package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.ButtonFill
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.PlayLook
import net.prototux.aare.ui.theme.PlayShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayButtonsTest {
    @Test fun aaresOwnButtonsStayItsOwn() {
        assertTrue(PlayLook().plain)
        // The order, the arrows and the pad don't change a button by itself.
        assertTrue(PlayLook(first = true, arrows = true, wheel = true).plain)
        assertFalse(PlayLook(fill = ButtonFill.OUTLINED).plain)
        assertFalse(PlayLook(skips = ButtonFill.GLOSS).plain)
        assertFalse(PlayLook(shape = PlayShape.SQUARE).plain)
        assertEquals(PlayWidths(76.dp, 76.dp, null), playWidths(PlayShape.ROUND, 300.dp, 76.dp, skips = true))
    }

    @Test fun theOrder() {
        assertEquals(listOf(PlayKey.PREVIOUS, PlayKey.PLAY, PlayKey.NEXT), PlayLook().order(skips = true))
        assertEquals(listOf(PlayKey.PLAY, PlayKey.PREVIOUS, PlayKey.NEXT), PlayLook(first = true).order(skips = true))
        assertEquals(listOf(PlayKey.PLAY), PlayLook(first = true).order(skips = false))
    }

    @Test fun buttonsFitAndAreNeverTooSmallToHit() {
        for (shape in PlayShape.entries) for (touch in listOf(54.dp, 76.dp, 99.dp)) for (w in 60..1400 step 7) {
            val width = w.dp
            if (width < touch) continue
            val skips = mediaSkipsFit(width, touch)
            val b = playWidths(shape, width, touch, skips)
            assertTrue("$shape $w", b.play >= touch && b.skip >= touch)
            val gap = b.gap ?: 0.dp
            assertTrue("$shape $w", gap >= 0.dp)
            assertTrue("$shape $w $b", (if (skips) b.play + b.skip * 2 + gap * 2 else b.play) <= width + 0.01.dp)
        }
    }

    @Test fun aWidePlayButtonIsAboutHalfTheRow() {
        val b = playWidths(PlayShape.WIDE, 336.dp, 76.dp, skips = true)
        assertEquals(165f, b.play.value, 2f)
        assertEquals(76.dp, b.skip)
        val square = playWidths(PlayShape.SQUARE, 404.dp, 76.dp, skips = true)
        assertEquals(square.play, square.skip)
        assertEquals(14.dp, square.gap)
    }

    @Test fun thePadNeedsItsRoom() {
        assertEquals(0.dp, playWheelSize(240.dp, 76.dp))
        assertEquals(250.dp, playWheelSize(250.dp, 76.dp))
        assertEquals(76.dp * WHEEL_MOST, playWheelSize(600.dp, 76.dp))
        // Previous and next don't lie over play, and stay on the pad.
        for (touch in listOf(54.dp, 76.dp, 99.dp)) {
            val size = touch * WHEEL_LEAST
            assertTrue(size * WHEEL_SIDE >= touch)
            assertTrue(size * WHEEL_SIDE + touch / 2 <= size / 2 + 0.01.dp)
        }
    }

    @Test fun aGlossyButtonsSymbolReadsAsOnAPlainOne() {
        for (theme in CarThemes.all) for (scheme in listOf(theme.day, theme.night)) {
            val base = scheme.primary.copy(alpha = 1f)
            val need = minOf(READABLE, coverContrast(scheme.onPrimary, base))
            val g = playGloss(base, scheme.onPrimary)
            assertTrue(theme.id, coverContrast(scheme.onPrimary, g.top) >= need)
            assertTrue(theme.id, coverContrast(scheme.onPrimary, g.bottom) >= need)
            // Under the light at the symbol's upper edge a symbol needs 3:1.
            assertTrue(theme.id, coverContrast(scheme.onPrimary, lerp(g.top, Color.White, g.shine * SHINE_AT_SYMBOL)) >= 3f)
        }
    }
}
