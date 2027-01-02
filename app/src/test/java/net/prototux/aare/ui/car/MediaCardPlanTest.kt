package net.prototux.aare.ui.car

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CoverLook
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.ProgressLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCardPlanTest {
    private fun sizes(cardWidth: Int, cardHeight: Int, progress: ProgressLook = ProgressLook.LINE, touch: Dp = 76.dp): MediaCardSizes {
        val pad = if (mediaCardLow(cardHeight.dp, touch + (trackProgressHeight(progress, CARD_LINE) - CARD_LINE))) 12.dp else 24.dp
        return MediaCardSizes(cardWidth.dp - pad * 2, cardHeight.dp - pad * 2, touch, touch, title = 34.dp, subtitle = 30.dp, times = 28.dp, gap = 12.dp)
    }

    private fun plan(
        place: CoverPlace, width: Int, height: Int, progress: ProgressLook = ProgressLook.LINE, wheel: Boolean = false, reflection: Boolean = false,
        hasArt: Boolean = true, ownBackground: Boolean = false,
    ) = mediaCardPlan(CoverLook(place, reflection = reflection), progress, wheel, hasArt, ownBackground, sizes(width, height, progress))

    /** How high everything on the card is together. */
    private fun used(p: MediaCardPlan, reflection: Boolean, s: MediaCardSizes): Dp {
        val bar = trackProgressHeight(p.progress, CARD_LINE) + (if (p.times) s.times else 0.dp)
        val buttons = if (p.wheel > 0.dp) p.wheel else s.buttons
        val below = s.gap + bar + s.gap + buttons
        return when (p.place) {
            CoverPlace.MIDDLE, CoverPlace.ROW -> p.cover * (if (reflection) 1f + REFLECTION else 1f) + COVER_GAP + s.titles + below
            CoverPlace.BESIDE ->
                if (p.progressBeside) maxOf(p.cover, s.titles + BESIDE_BAR_GAP + bar) + s.gap + buttons else maxOf(p.cover, s.titles) + below
            else -> s.titles + below
        }
    }

    @Test fun withoutAWishTheCardIsAsItWas() {
        for (w in 140..1200 step 53) for (h in 140..1200 step 53) {
            assertEquals(MediaCardPlan(CoverPlace.SMALL), plan(CoverPlace.SMALL, w, h))
            assertFalse(plan(CoverPlace.SMALL, w, h).titlesAtCover)
        }
    }

    @Test fun nothingIsSqueezedAtAnySize() {
        for (place in CoverPlace.entries) for (look in ProgressLook.entries) for (wheel in listOf(false, true)) for (reflection in listOf(false, true)) {
            for (w in 140..1400 step 37) for (h in 192..1200 step 31) {
                val s = sizes(w, h, look)
                // What AARE's own card needs without a cover.
                if (s.height < s.titles + s.gap * 2 + CARD_LINE + s.touch) continue
                val p = plan(place, w, h, look, wheel, reflection)
                assertTrue("$place $look $w x $h: $p", used(p, reflection, s) <= s.height + 0.01.dp)
                assertTrue("$place $look $w x $h: $p", p.cover <= s.width)
                if (p.wheel > 0.dp) assertTrue(p.wheel in s.touch * WHEEL_LEAST..s.width)
            }
        }
    }

    @Test fun inTheMiddleLargeWithTheTimesOnlyOnATallCard() {
        val card = plan(CoverPlace.MIDDLE, 384, 474, ProgressLook.WAVE)
        assertEquals(CoverPlace.MIDDLE, card.place)
        assertTrue(card.cover in 190.dp..240.dp)
        assertFalse(card.times)
        val tall = plan(CoverPlace.MIDDLE, 384, 696, ProgressLook.WAVE)
        assertEquals(300.dp, tall.cover)
        assertTrue(tall.times)
        // With a plain line there are none, as on AARE's own card.
        assertFalse(plan(CoverPlace.MIDDLE, 384, 696).times)
    }

    @Test fun aLowCardHasNoRoomForTheMiddle() {
        // 800x480 with three cards.
        assertEquals(CoverPlace.SMALL, plan(CoverPlace.MIDDLE, 300, 251, ProgressLook.WAVE).place)
        assertEquals(CoverPlace.SMALL, plan(CoverPlace.MIDDLE, 300, 340).place)
    }

    @Test fun aHighProgressBarGivesWayToALine() {
        assertEquals(ProgressLook.BLOCKS, plan(CoverPlace.SMALL, 300, 251, ProgressLook.BLOCKS).progress)
        assertEquals(ProgressLook.LINE, plan(CoverPlace.SMALL, 300, 192, ProgressLook.BLOCKS).progress)
    }

    @Test fun besideWithTheLineNextToItAndBlocksAcross() {
        val line = plan(CoverPlace.BESIDE, 544, 262)
        assertEquals(CoverPlace.BESIDE, line.place)
        assertTrue(line.progressBeside)
        assertEquals(2, line.titleLines(sizes(544, 262)))
        val blocks = plan(CoverPlace.BESIDE, 448, 378, ProgressLook.BLOCKS)
        assertEquals(CoverPlace.BESIDE, blocks.place)
        assertFalse(blocks.progressBeside)
        assertTrue(blocks.times)
        // No room for titles next to it.
        assertEquals(CoverPlace.SMALL, plan(CoverPlace.BESIDE, 200, 378).place)
    }

    @Test fun theRowWithThePadBelowIt() {
        val p = plan(CoverPlace.ROW, 444, 592, ProgressLook.TUBE, wheel = true, reflection = true)
        assertEquals(CoverPlace.ROW, p.place)
        assertTrue(p.cover in 110.dp..150.dp)
        assertTrue(p.wheel >= 76.dp * WHEEL_LEAST)
        // Lower, the row stays and the buttons are in a line.
        val low = plan(CoverPlace.ROW, 444, 450, ProgressLook.TUBE, wheel = true, reflection = true)
        assertEquals(CoverPlace.ROW, low.place)
        assertEquals(0.dp, low.wheel)
        // Too low for a row: one cover beside the titles.
        assertEquals(CoverPlace.BESIDE, plan(CoverPlace.ROW, 320, 276, ProgressLook.TUBE, wheel = true, reflection = true).place)
    }

    @Test fun aCoverFromEdgeToEdgeNeedsACoverAndLeavesTheUsersBackground() {
        assertEquals(CoverPlace.FULL, plan(CoverPlace.FULL, 448, 392).place)
        assertEquals(CoverPlace.SMALL, plan(CoverPlace.FULL, 448, 392, hasArt = false).place)
        assertEquals(CoverPlace.SMALL, plan(CoverPlace.FULL, 448, 392, ownBackground = true).place)
        val from = plan(CoverPlace.FULL, 448, 392).textFrom(392.dp, 24.dp, sizes(448, 392))
        assertTrue("$from", from in 0.4f..0.6f)
    }

    @Test fun aLowWideCardHasItsCoverInTheRow() {
        fun inRow(place: CoverPlace, width: Int) = sizes(width, 190).let { mediaCardInRow(CoverLook(place), plan(place, width, 190), it) }
        assertTrue(inRow(CoverPlace.BESIDE, 1240))
        assertFalse("no room for the titles", inRow(CoverPlace.BESIDE, 440))
        assertFalse("not what the theme wants", inRow(CoverPlace.SMALL, 1240))
    }
}
