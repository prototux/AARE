package net.prototux.aare.media

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CoverLook
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.PlayLook
import net.prototux.aare.ui.theme.PlayShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLookTest {
    private fun plan(place: CoverPlace, width: Int, height: Int, reflection: Boolean = false) =
        playerPlan(CoverLook(place, reflection = reflection), width.dp, height.dp, texts = 318.dp, rowTexts = 264.dp)

    @Test fun withoutAWishItsAsBefore() {
        for (w in 300..1900 step 100) for (h in 300..1900 step 90) {
            assertEquals(PlayerPlan(if (h > w) PlayerCover.ABOVE else PlayerCover.SIDE), plan(CoverPlace.SMALL, w, h))
        }
    }

    @Test fun theRowWhereThereIsTheHeight() {
        val wide = plan(CoverPlace.ROW, 1136, 508, reflection = true)
        assertEquals(PlayerCover.ROW, wide.cover)
        assertEquals(188f, wide.size.value, 2f)
        assertTrue(wide.centred)
        // 800x480: the cover at the side is the larger one.
        assertEquals(PlayerPlan(PlayerCover.SIDE), plan(CoverPlace.ROW, 656, 364, reflection = true))
        assertEquals(PlayerCover.ROW, plan(CoverPlace.ROW, 672, 1100, reflection = true).cover)
    }

    @Test fun theMiddleBesideAnotherApp() {
        assertEquals(PlayerPlan(PlayerCover.ABOVE, centred = true), plan(CoverPlace.MIDDLE, 576, 488))
        // The whole of a wide screen: larger at the side.
        assertEquals(PlayerPlan(PlayerCover.SIDE), plan(CoverPlace.MIDDLE, 1136, 508))
        assertEquals(PlayerPlan(PlayerCover.ABOVE, centred = true), plan(CoverPlace.MIDDLE, 672, 1100))
    }

    @Test fun noButtonIsSmallerThanItsTouchTarget() {
        val touch: Dp = 76.dp
        assertEquals(PlayerKeys(96.dp, touch), playerKeys(PlayLook(), 900.dp, touch, 96.dp))
        for (shape in PlayShape.entries) for (w in 260..1900 step 20) {
            val k = playerKeys(PlayLook(shape = shape), w.dp, touch, 96.dp)
            assertTrue("$shape $w", k.play >= touch && k.other >= touch)
            assertTrue("$shape $w", k.play + k.other * 2 <= w.dp)
        }
    }
}
