package net.prototux.aare.car

import net.prototux.aare.car.VideoWatch.FocusAction
import net.prototux.aare.car.VideoWatch.StallAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoWatchTest {
    /**
     * The session's timer for the focus check: a tick after each wait, for as long as the watch asks.
     * The times are the helper's own (it waits [VideoWatch.focusRetryMs] itself): they show the
     * order of the answers, and only [theRealIntervals] pins the wait.
     */
    private class FocusRun(private val watch: VideoWatch, var nowMs: Long = 0) {
        val log = mutableListOf<Pair<Long, FocusAction>>()

        /** Runs the ticks until the watch has nothing more to wait for. [heardAtMs]: when the car answers. */
        fun run(heardAtMs: Long? = null) {
            watch.onVideoStart()
            do {
                nowMs += watch.focusRetryMs
                val action = watch.onFocusTick(focusHeard = heardAtMs != null && nowMs >= heardAtMs)
                log += nowMs to action
            } while (action is FocusAction.AskFocus)
        }
    }

    @Test fun theRealIntervals() {
        val w = VideoWatch()
        assertEquals(3_000L, w.focusRetryMs)
        assertEquals(500L, w.stallCheckMs)
    }

    @Test fun asksThreeTimesThenGivesUpOnce() {
        val w = VideoWatch()
        val run = FocusRun(w)
        run.run()
        assertEquals(
            listOf(
                3_000L to FocusAction.AskFocus(1, 3),
                6_000L to FocusAction.AskFocus(2, 3),
                9_000L to FocusAction.AskFocus(3, 3),
                12_000L to FocusAction.GaveUp,
            ),
            run.log,
        )
        // The model's own guard, not something the session did before: no tick is posted after a
        // give-up, so this can't be reached from there.
        assertEquals(FocusAction.None, w.onFocusTick(focusHeard = false))
        assertEquals(FocusAction.None, w.onFocusTick(focusHeard = false))
    }

    @Test fun anAnswerBeforeTheFirstCheckMeansNoAsk() {
        val run = FocusRun(VideoWatch())
        run.run(heardAtMs = 200)
        assertEquals(listOf(3_000L to FocusAction.None), run.log)
    }

    @Test fun anAnswerStopsTheAsksAndNeverGivesUp() {
        val w = VideoWatch()
        val run = FocusRun(w)
        run.run(heardAtMs = 7_000)
        assertEquals(
            listOf(3_000L to FocusAction.AskFocus(1, 3), 6_000L to FocusAction.AskFocus(2, 3), 9_000L to FocusAction.None),
            run.log,
        )
        assertEquals(FocusAction.None, w.onFocusTick(focusHeard = true))
    }

    @Test fun anAnswerAfterTheLastAskIsNotAGiveUp() {
        val run = FocusRun(VideoWatch())
        run.run(heardAtMs = 11_000)
        assertEquals(FocusAction.None, run.log.last().second)
        assertEquals(4, run.log.size)
    }

    @Test fun aRestartedVideoAsksAfresh() {
        val w = VideoWatch()
        FocusRun(w).run()
        val again = FocusRun(w, nowMs = 60_000)
        again.run()
        assertEquals(60_000L + 3_000L to FocusAction.AskFocus(1, 3), again.log.first())
        assertEquals(FocusAction.GaveUp, again.log.last().second)
    }

    @Test fun aRestartMidwayCountsFromZero() {
        val w = VideoWatch()
        w.onVideoStart()
        assertEquals(FocusAction.AskFocus(1, 3), w.onFocusTick(false))
        assertEquals(FocusAction.AskFocus(2, 3), w.onFocusTick(false))
        w.onVideoStart()
        assertEquals(FocusAction.AskFocus(1, 3), w.onFocusTick(false))
    }

    @Test fun theFocusLogLines() {
        assertEquals("video focus: no answer from the car, asking again (2/3)", FocusAction.AskFocus(2, 3).line)
        assertEquals("video focus: the car never answered", FocusAction.GaveUp.line(startedAnyway = false))
        // A car whose video waits for the focus: started anyway once the asks are over.
        assertEquals("video focus: the car never answered, starting the video anyway", FocusAction.GaveUp.line(startedAnyway = true))
    }

    /** Silent or on its own screen: the watch hears of neither, only of a picture that is shown. */
    @Test fun aCarThatNeverSaidItShowsThePicture() {
        val w = VideoWatch()
        w.onVideoStart()
        assertTrue(w.neverShown(touches = 0))
        assertFalse("somebody touches it", w.neverShown(touches = 1))
        assertTrue("only looked at after the last ask's answer", w.notShownMs > 12_000)
    }

    @Test fun aPictureShownOnceStaysShown() {
        val w = VideoWatch()
        w.onVideoStart()
        assertTrue(w.onShown())
        assertFalse("told once", w.onShown())
        w.onVideoStart() // a restarted stream
        assertFalse(w.neverShown(touches = 0))
    }

    @Test fun askedOnceMoreAfterTheCarsPairingAnswer() {
        val w = VideoWatch()
        assertFalse("the start asks by itself", w.askAfterPairing(touches = 0))
        w.onVideoStart()
        assertTrue(w.askAfterPairing(touches = 0))
        // Some cars answer three times.
        assertFalse(w.askAfterPairing(touches = 0))
        w.onVideoStart()
        assertFalse(w.askAfterPairing(touches = 0))
    }

    /** The driver may have left for the radio: their screen isn't taken back. */
    @Test fun notAskedAfterThePairingAnswerOnceThePictureWasShown() {
        val said = VideoWatch().apply { onVideoStart(); onShown() }
        assertFalse(said.askAfterPairing(touches = 0))
        val touched = VideoWatch().apply { onVideoStart() }
        assertFalse(touched.askAfterPairing(touches = 3))
    }

    @Test fun aStallPastTheThresholdRedrawsAtEveryTick() {
        val w = VideoWatch()
        w.frameAt(10_000)
        assertEquals(StallAction.None, w.onStallTick(10_500, focused = true))
        assertEquals("exactly the threshold is not a stall", StallAction.None, w.onStallTick(11_000, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 1_001, first = true), VideoWatch().apply { frameAt(0) }.onStallTick(1_001, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 1_500, first = true), w.onStallTick(11_500, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 2_000, first = false), w.onStallTick(12_000, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 2_500, first = false), w.onStallTick(12_500, focused = true))
    }

    @Test fun onlyTheFirstRedrawOfAStallIsLogged() {
        assertEquals("video: no frame from the encoder for 1500 ms; redrawing the car screen", StallAction.Redraw(1_500, first = true).line)
        assertNull(StallAction.Redraw(2_000, first = false).line)
    }

    @Test fun aFrameClearsTheStallAndTheNextOneIsLoggedAgain() {
        val w = VideoWatch()
        w.frameAt(0)
        assertTrue((w.onStallTick(1_500, focused = true) as StallAction.Redraw).first)
        w.frameAt(1_600)
        assertEquals(StallAction.None, w.onStallTick(2_000, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 1_400, first = true), w.onStallTick(3_000, focused = true))
    }

    @Test fun noRedrawWithoutFocus() {
        val w = VideoWatch()
        w.frameAt(0)
        assertEquals(StallAction.None, w.onStallTick(1_500, focused = false))
        assertEquals(StallAction.None, w.onStallTick(60_000, focused = false))
    }

    @Test fun theFocusAnswerRestartsTheCount() {
        val w = VideoWatch()
        w.frameAt(0)
        assertEquals(StallAction.None, w.onStallTick(30_000, focused = false))
        w.frameAt(30_000) // the car gives its screen: the paused encoder's silence doesn't count
        assertEquals(StallAction.None, w.onStallTick(30_500, focused = true))
        assertEquals(StallAction.Redraw(quietMs = 1_500, first = true), w.onStallTick(31_500, focused = true))
    }

    @Test fun losingFocusDuringAStallDoesNotLogItAgain() {
        val w = VideoWatch()
        w.frameAt(0)
        assertTrue((w.onStallTick(1_500, focused = true) as StallAction.Redraw).first)
        assertEquals(StallAction.None, w.onStallTick(2_000, focused = false))
        // No frame in between: still the same stall.
        assertEquals(StallAction.Redraw(quietMs = 2_500, first = false), w.onStallTick(2_500, focused = true))
    }

    @Test fun aFrameEndsAStallEvenWithoutFocus() {
        val w = VideoWatch()
        w.frameAt(0)
        assertTrue((w.onStallTick(1_500, focused = true) as StallAction.Redraw).first)
        w.frameAt(1_600)
        assertEquals(StallAction.None, w.onStallTick(2_000, focused = false))
        // A new stall, so it is logged again.
        assertEquals(StallAction.Redraw(quietMs = 1_400, first = true), w.onStallTick(3_000, focused = true))
    }
}
