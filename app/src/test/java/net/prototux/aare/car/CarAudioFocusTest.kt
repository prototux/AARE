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
    private var keepMs = 27_000L
    private var alwaysAsk = false
    private val focus = CarAudioFocus({ request, afterSound -> sent += request to afterSound }, scheduler, { keepMs }, { alwaysAsk }) { now }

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

    /** Music plays with the car's focus, then its stream closes at [now]. */
    private fun musicGoesSilent() {
        focus.media.request(true)
        car(FocusState.GAIN)
        focus.media.request(false)
    }

    @Test fun aShortSilenceKeepsTheFocus() {
        musicGoesSilent()
        advanceTo(20_000)
        focus.media.request(true)
        advanceTo(120_000)
        assertEquals("asked once, nothing given back", listOf(MUSIC), sentSince(0))
        assertTrue(focus.media.granted)
    }

    @Test fun aLongSilenceGivesTheFocusBack() {
        musicGoesSilent()
        advanceTo(26_999)
        assertEquals(listOf(MUSIC), sentSince(0))
        advanceTo(27_000)
        assertEquals(RELEASE to AFTER_SOUND, sent.last())
        car(FocusState.LOSS)
        advanceTo(120_000)
        assertEquals("once", listOf(MUSIC, RELEASE), sentSince(0))
        focus.media.request(true)
        assertEquals("the next song asks again", listOf(MUSIC, RELEASE, MUSIC), sentSince(0))
    }

    @Test fun withNoTimeToKeepItTheFocusGoesBackWithTheStream() {
        keepMs = 0
        musicGoesSilent()
        assertEquals(listOf(MUSIC to SOON, RELEASE to AFTER_SOUND), sent)
        focus.media.request(true)
        assertEquals(MUSIC, sent.last().first)
    }

    @Test fun theCarTakingTheSoundEndsTheKeeping() {
        for (word in listOf(FocusState.LOSS, FocusState.LOSS_TRANSIENT, FocusState.GAIN_TRANSIENT_GUIDANCE_ONLY)) {
            val before = sent.size
            musicGoesSilent()
            car(word, unsolicited = true)
            assertEquals(word.name, listOf(MUSIC, RELEASE), sentSince(before))
            // As before, had it been given back with the stream: the car handing the sound back leaves nothing held.
            car(FocusState.GAIN, unsolicited = true)
            advanceTo(now + 60_000)
            assertEquals(word.name, listOf(MUSIC, RELEASE), sentSince(before))
        }
    }

    @Test fun whatTheCarTookFromPlayingMusicGoesBackWithTheStream() {
        focus.media.request(true)
        car(FocusState.GAIN)
        car(FocusState.LOSS_TRANSIENT, unsolicited = true)
        focus.media.request(false)
        assertEquals(listOf(MUSIC, RELEASE), sentSince(0))
    }

    @Test fun nothingIsKeptOnceNothingPlaysToTheCar() {
        focus.stopKeeping()
        assertTrue(sent.isEmpty())
        musicGoesSilent()
        focus.stopKeeping()
        assertEquals(listOf(MUSIC, RELEASE), sentSince(0))
        assertTrue(tasks.isEmpty())
    }

    @Test fun theSessionsEndKeepsNothing() {
        musicGoesSilent()
        focus.close()
        assertEquals(listOf(MUSIC, RELEASE), sentSince(0))
        // Music that plays to the end: its stream closes after that.
        musicGoesSilent()
        assertEquals(RELEASE, sent.last().first)
        assertTrue(tasks.isEmpty())
    }

    @Test fun theTimeCountsFromTheLastSound() {
        assertEquals(27_000L, CarAudioFocus.keepMs(30, silenceMs = 3_000))
        assertEquals("with the stream", 0L, CarAudioFocus.keepMs(0, silenceMs = 3_000))
        assertEquals("a stream that stays open that long itself", 0L, CarAudioFocus.keepMs(30, silenceMs = 30_000))
        assertEquals("no rule", CarAudioFocus.keepMs(CarAudioFocus.KEEP_MUSIC_SECONDS, 3_000), CarAudioFocus.keepMs(null, 3_000))
    }

    @Test fun aPromptDucksThenHandsTheFocusBackToTheMusic() {
        focus.media.request(true)
        focus.guidance.request(true)
        focus.guidance.request(false)
        assertEquals(listOf(MUSIC to SOON, PROMPT to SOON,
            MUSIC to AFTER_SOUND), sent)
    }

    private fun musicPlays() {
        focus.media.request(true)
        car(FocusState.GAIN)
    }

    @Test fun aPromptOverMusicAsksForNothing() {
        musicPlays()
        focus.guidance.request(true)
        assertTrue("it starts at once", focus.guidance.granted)
        assertTrue("the music goes on", focus.media.granted)
        assertTrue(focus.promptOverMusic)
        focus.guidance.request(false)
        assertFalse(focus.promptOverMusic)
        advanceTo(60_000)
        assertEquals(listOf(MUSIC), sentSince(0))
    }

    @Test fun withTheKeyAPromptOverMusicAsksAsBefore() {
        alwaysAsk = true
        musicPlays()
        focus.guidance.request(true)
        assertFalse(focus.promptOverMusic)
        car(FocusState.GAIN_TRANSIENT_GUIDANCE_ONLY)
        assertFalse("the car stops the music", focus.media.granted)
        assertTrue(focus.guidance.granted)
        focus.guidance.request(false)
        assertEquals(listOf(MUSIC to SOON, PROMPT to SOON, MUSIC to AFTER_SOUND), sent)
    }

    @Test fun onlyAFullGainCoversAPrompt() {
        for (word in listOf(FocusState.GAIN_MEDIA_ONLY, FocusState.LOSS_TRANSIENT_CAN_DUCK, FocusState.LOSS)) {
            focus.media.request(true)
            car(word, askAgain = false)
            val before = sent.size
            focus.guidance.request(true)
            assertEquals(word.name, listOf(PROMPT), sentSince(before))
            focus.guidance.request(false)
            focus.media.request(false)
        }
    }

    @Test fun aGainTheMusicDidNotAskForCoversNoPrompt() {
        car(FocusState.GAIN, unsolicited = true)
        focus.guidance.request(true)
        focus.guidance.request(false)
        assertEquals(listOf(PROMPT, RELEASE), sentSince(0))
    }

    @Test fun aPromptInASilenceHoldsTheFocusToItsEnd() {
        musicGoesSilent()
        advanceTo(20_000)
        focus.guidance.request(true)
        advanceTo(40_000)
        assertEquals("the time is over, the prompt isn't", listOf(MUSIC), sentSince(0))
        focus.guidance.request(false)
        assertEquals(listOf(MUSIC, RELEASE), sentSince(0))
        // Given back: the next prompt asks for itself.
        car(FocusState.LOSS)
        focus.guidance.request(true)
        assertEquals(PROMPT, sent.last().first)
    }

    @Test fun musicEndingUnderAPromptThatAskedForNothing() {
        keepMs = 0
        musicPlays()
        focus.guidance.request(true)
        focus.media.request(false)
        advanceTo(5_000)
        assertEquals("the prompt still plays on it", listOf(MUSIC), sentSince(0))
        focus.guidance.request(false)
        assertEquals(listOf(MUSIC, RELEASE), sentSince(0))
    }

    @Test fun aPromptAsksForItselfWhenTheCarTakesTheMusicsFocus() {
        musicPlays()
        focus.guidance.request(true)
        // Not the prompt's answer, it asked for nothing: no grant.
        car(FocusState.LOSS)
        assertFalse(focus.guidance.granted)
        assertEquals(listOf(MUSIC, PROMPT), sentSince(0))
        car(FocusState.LOSS)
        assertTrue("now it is", focus.guidance.granted)
        focus.guidance.request(false)
        assertEquals("as any prompt that asked", listOf(MUSIC, PROMPT, MUSIC), sentSince(0))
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
