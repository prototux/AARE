package net.prototux.aare.car

import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusRequest.MUSIC
import net.prototux.aare.link.FocusRequest.PROMPT
import net.prototux.aare.link.FocusRequest.RELEASE
import net.prototux.aare.link.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What AARE asks the car for around its music and navigation voice, and what it takes as a grant. */
class CarAudioFocusTest {
    private var now = 0L
    private val sent = mutableListOf<Pair<FocusRequest, Boolean>>()
    private val tasks = mutableMapOf<Runnable, Long>()
    private val scheduler = object : CarAudioFocus.Scheduler {
        override fun at(timeMs: Long, task: Runnable) { tasks[task] = timeMs }
        override fun cancel(task: Runnable) { tasks.remove(task) }
    }
    private val focus = CarAudioFocus({ request, afterSound -> sent += request to afterSound }, scheduler) { now }

    /** Moves the clock to [ms], running what falls due on the way, as the main handler would. */
    private fun advanceTo(ms: Long) {
        while (true) {
            val (task, at) = tasks.entries.filter { it.value <= ms }.minByOrNull { it.value }?.toPair() ?: break
            tasks.remove(task)
            now = at
            task.run()
        }
        now = ms
    }

    private fun car(state: FocusState, unsolicited: Boolean = false, quirk: Boolean = false, askAgain: Boolean = true) =
        focus.onCarFocus(CarFocus(state, unsolicited), quirk, askAgain)

    private fun sentSince(from: Int) = sent.drop(from).map { it.first }

    @Test fun musicAsksForFullFocusAndReleasesItAfter() {
        focus.media.request(true)
        focus.media.request(false)
        assertEquals(listOf(MUSIC to SOON, RELEASE to AFTER_SOUND), sent)
    }

    @Test fun aPromptDucksThenHandsTheFocusBackToTheMusic() {
        focus.media.request(true)
        focus.guidance.request(true)
        focus.guidance.request(false)
        assertEquals(listOf(MUSIC to SOON, PROMPT to SOON,
            MUSIC to AFTER_SOUND), sent)
    }

    @Test fun musicEndingDuringAPromptLeavesTheFocusToThePrompt() {
        focus.media.request(true)
        focus.guidance.request(true)
        val before = sent.size
        focus.media.request(false)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
        focus.guidance.request(false)
        assertEquals(listOf(RELEASE), sentSince(before))
    }

    @Test fun aLossAnsweringAPromptIsAGrantForIt() {
        // The Ford answers the may-duck request with LOSS: the music lost focus so the prompt plays.
        focus.guidance.request(true)
        car(FocusState.LOSS)
        assertTrue(focus.guidance.granted)
        assertFalse(focus.media.granted)
        // A call or the car's own source taking over is no grant.
        focus.guidance.request(true)
        car(FocusState.LOSS_TRANSIENT)
        assertFalse(focus.guidance.granted)
    }

    @Test fun aTransientGainAnsweringAPromptIsNotForTheMusic() {
        focus.guidance.request(true)
        car(FocusState.GAIN_TRANSIENT)
        assertTrue(focus.guidance.granted)
        assertFalse(focus.media.granted)
        // Unless the car is known to mean music too.
        car(FocusState.GAIN_TRANSIENT, quirk = true)
        assertTrue(focus.media.granted)
    }

    @Test fun aTransientGainTheCarDecidesItselfLetsMusicPlay() {
        car(FocusState.GAIN_TRANSIENT, unsolicited = true)
        assertTrue(focus.media.granted)
    }

    @Test fun withoutAnAnswerItAsksAgainThenReleasesFirst() {
        focus.media.request(true)
        val before = sent.size
        advanceTo(1_000)
        assertEquals(listOf(MUSIC), sentSince(before))
        assertEquals(AFTER_SOUND, sent.last().second)
        advanceTo(3_000)
        assertEquals(listOf(MUSIC, RELEASE, MUSIC), sentSince(before))
    }

    @Test fun anAnswerStopsTheAsking() {
        focus.media.request(true)
        car(FocusState.GAIN)
        val before = sent.size
        advanceTo(60_000)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
        assertTrue(focus.media.granted)
    }

    @Test fun itDoesNotAskForTheMusicOverAPrompt() {
        focus.media.request(true)
        focus.guidance.request(true)
        val before = sent.size
        advanceTo(1_500)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun afterACallItReleasesThenAsksAgainAndKeepsAsking() {
        focus.askAgainAfterCall()
        assertEquals(listOf(RELEASE to AFTER_SOUND, MUSIC to AFTER_SOUND), sent)
        advanceTo(1_000)
        assertEquals(MUSIC, sent.last().first)
    }

    @Test fun aClosedSessionAsksNoMore() {
        focus.media.request(true)
        val check = tasks.keys.single()
        focus.close()
        assertTrue(tasks.isEmpty())
        // Even a check already on its way does nothing.
        val before = sent.size
        now = 1_000
        check.run()
        assertEquals(before, sent.size)
    }

    @Test fun aRefusalOfTheMusicsOwnRequestIsAskedAgainAFewTimes() {
        // The Mazda, right after the phone's mic closed: a plain LOSS answering the music's GAIN.
        focus.media.request(true)
        car(FocusState.LOSS)
        val before = sent.size
        advanceTo(2_000)
        assertEquals(listOf(MUSIC), sentSince(before))
        car(FocusState.GAIN)
        assertTrue(focus.media.granted)
    }

    @Test fun refusalsStopAfterThree() {
        focus.media.request(true)
        repeat(3) {
            car(FocusState.LOSS)
            advanceTo(now + 2_000)
        }
        car(FocusState.LOSS)
        val before = sent.size
        advanceTo(now + 60_000)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun withoutTheQuirkALossEndsTheAsking() {
        focus.media.request(true)
        car(FocusState.LOSS, askAgain = false)
        val before = sent.size
        advanceTo(60_000)
        assertEquals("other cars: as before", emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun askingAgainWhileStillWantedKeepsTheRefusalCount() {
        focus.media.request(true)
        repeat(3) {
            car(FocusState.LOSS)
            advanceTo(now + 2_000)
        }
        focus.media.request(true) // the capture side asks again
        car(FocusState.LOSS)
        val before = sent.size
        advanceTo(now + 60_000)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun aLossNobodyAskedForIsNoRefusal() {
        focus.media.request(true)
        car(FocusState.GAIN)
        car(FocusState.LOSS) // the car's radio, without "unsolicited"
        val before = sent.size
        advanceTo(60_000)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun aLossWhenTheMusicStoppedIsNoRefusal() {
        focus.media.request(true)
        focus.media.request(false)
        car(FocusState.LOSS)
        val before = sent.size
        advanceTo(60_000)
        assertEquals(emptyList<FocusRequest>(), sentSince(before))
    }

    @Test fun theLossAnsweringTheReleaseAfterACallIsNoRefusal() {
        focus.media.request(true)
        car(FocusState.GAIN)
        focus.askAgainAfterCall()
        val before = sent.size
        car(FocusState.LOSS) // answers the RELEASE; the GAIN's answer is late
        advanceTo(5_000)
        assertEquals("not asked again as for a refusal", emptyList<FocusRequest>(), sentSince(before))
        car(FocusState.GAIN)
        assertTrue(focus.media.granted)
    }

    private companion object {
        /** How a request is sent: at once, or behind the sound still on its way. */
        const val SOON = false
        const val AFTER_SOUND = true
    }
}
