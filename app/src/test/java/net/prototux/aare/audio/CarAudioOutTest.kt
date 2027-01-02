package net.prototux.aare.audio

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import net.prototux.aare.DiagLog
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.SoundFormat
import net.prototux.aare.link.SoundStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phone-to-car audio pump, against a fake car channel and a scripted capture. 16 kHz mono:
 * one message is 1024 samples, 64 ms, so the lead before sending (200 ms) is 4 messages, the live
 * backlog for music (240 ms) 4, the sound kept while waiting for focus (1 s) 16.
 */
class CarAudioOutTest {
    private val chunk = CarAudioOut.chunkBytes(16_000, 1)
    private val chunkMs = 64L

    /** One scripted read: sound marked with its index, silence, the capture's end, or nothing more yet. */
    private sealed interface Step
    private data class Sound(val index: Int) : Step
    private data object Quiet : Step
    private data object End : Step

    private class FakeFocus(granted: Boolean) : CarAudioOut.Focus {
        @Volatile override var granted = granted
        val requests: MutableList<Boolean> = java.util.Collections.synchronizedList(mutableListOf())
        override fun request(playing: Boolean) { requests += playing }
    }

    /** The car's channel: records what reaches it, always with room. */
    private class FakeSink(override val stream: SoundStream) : CarSpeaker {
        /** The test's clock, and when each stream started and ended by it. */
        @Volatile var clock: AtomicLong? = null
        val startedAt: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        val stoppedAt: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        override val idleMs: Long? get() = stoppedAt.lastOrNull()?.takeIf { !started }?.let { clock!!.get() - it }
        /** Streams (counted from 0) that this car takes at a sixth of their speed, with its window full. */
        @Volatile var slowStreams: Set<Int> = emptySet()
        private val slow get() = startedAt.size - 1 in slowStreams
        private var sentNow = 0
        override val format = SoundFormat(16_000, 1)
        /** How long the car takes to open a stream. */
        @Volatile var opensAfterMs = 0L
        private var askedAt = 0L
        private var asked = false
        override val started get() = asked && (opensAfterMs == 0L || clock!!.get() - askedAt >= opensAfterMs)
        /** A stalled link: the car's ack window stays full, and what's sent meanwhile is lost. */
        @Volatile var stalled = false
        override val hasRoom: Boolean get() {
            if (!started || stalled) return false
            return !slow || sentNow < WINDOW + takenSlowly
        }
        /** "start", "stop", or the index of the sound sent ("-" for silence), in order. */
        val events: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        val timestamps: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        /** Each chunk's first sample, as sent. */
        val levels: MutableList<Int> = java.util.Collections.synchronizedList(mutableListOf())
        private val takenSlowly get() = ((clock!!.get() - startedAt.last()) / (6 * 64)).toInt()
        override fun startPlayback() {
            if (asked) return
            askedAt = clock?.get() ?: 0; asked = true; sentNow = 0; events += "start"; clock?.let { startedAt += it.get() }
        }
        override fun stopPlayback() { asked = false; events += "stop"; clock?.let { stoppedAt += it.get() } }
        override fun sendPcm(buf: ByteArray, offset: Int, length: Int, timestampUs: Long): Boolean {
            if (stalled) return false
            events +=  if (buf[offset] == 0.toByte()) "-" else (buf[offset + 2].toInt() and 0xff).toString()
            levels += (buf[offset + 1].toInt() shl 8) or (buf[offset].toInt() and 0xff)
            timestamps += timestampUs
            sentNow++
            return true
        }
        val sent: List<Int> get() = synchronized(events) { events.mapNotNull { it.toIntOrNull() } }
        override val ackless = false
        override val dropsOverflow = false
        override val underflows = 0
        override val droppedChunks = 0L
        override val streamSent = 0
        /** A car that never acks, however much it takes. */
        @Volatile var neverAcks = false
        override val streamAcks get() = if (neverAcks) 0 else sentNow
        override val streamTaken get() = if (slow) minOf(sentNow, takenSlowly) else sentNow
        override val maxUnacked = 1
        override val maxAckGapMs = 0L
        private companion object { const val WINDOW = 5 }
    }

    /** Plays [steps], one whole message per read, the clock moving one message on each. [before] runs ahead of step i. */
    private inner class ScriptedSource(
        private val steps: List<Step>,
        private val clock: AtomicLong,
        private val starts: Boolean = true,
        /** Runs inside start(), ahead of its answer: a slow start. */
        private val whileStarting: () -> Unit = {},
        private val before: (Int) -> Unit = {},
    ) : PcmSource {
        private var at = 0
        val played = CountDownLatch(1)
        val released = AtomicInteger()
        override fun start(): Boolean { whileStarting(); return starts }
        override fun read(buf: ByteArray, offset: Int, length: Int): Int {
            if (at == steps.size) { played.countDown(); Thread.sleep(1); return 0 }
            before(at)
            val step = steps[at++]
            if (step == End) { played.countDown(); return -1 }
            clock.addAndGet(chunkMs)
            val n = minOf(length, chunk)
            when (step) {
                // Every sample loud; the third byte tells the chunks apart (isSilent reads every 4th sample).
                is Sound -> { buf.fill(0x40, offset, offset + n); buf[offset + 2] = step.index.toByte() }
                else -> buf.fill(0, offset, offset + n)
            }
            return n
        }
        override fun release() { released.incrementAndGet() }
    }

    private class Run(val sink: FakeSink, val focus: FakeFocus, val failures: AtomicInteger, val out: CarAudioOut,
        val endings: List<CarAudioOut.Ended>)

    private fun run(
        steps: List<Step>,
        stream: SoundStream = SoundStream.MEDIA,
        granted: Boolean = true,
        starts: Boolean = true,
        silenceMs: Long = CarAudioOut.SILENCE_MS,
        sink: FakeSink = FakeSink(stream),
        holdThroughStalls: Boolean = false,
        holdBeforeFirstAck: Boolean = false,
        fadeIn: Boolean = false,
        restMs: Long = 0,
        lowered: () -> Boolean = { false },
        playerState: () -> String? = { null },
        before: (FakeFocus, Int) -> Unit = { _, _ -> },
    ): Pair<Run, ScriptedSource> {
        val clock = AtomicLong(100_000)
        sink.clock = clock
        val focus = FakeFocus(granted)
        val failures = AtomicInteger()
        val endings = java.util.Collections.synchronizedList(mutableListOf<CarAudioOut.Ended>())
        val failed = CountDownLatch(1)
        val source = ScriptedSource(steps, clock, starts) { before(focus, it) }
        val out = CarAudioOut(source, sink, focus, onFailed = { endings += it; failures.incrementAndGet(); failed.countDown() },
            clock = { clock.get() }, nanoClock = { clock.get() * 1_000_000 }, silenceMs = silenceMs, holdThroughStalls = holdThroughStalls, fadeIn = fadeIn,
            holdBeforeFirstAck = holdBeforeFirstAck, restMs = restMs, lowered = lowered, playerState = playerState)
        out.start()
        assertTrue("the capture was read to its end", source.played.await(5, TimeUnit.SECONDS) || failed.await(5, TimeUnit.SECONDS))
        if (steps.lastOrNull() == End || !starts) failed.await(5, TimeUnit.SECONDS)
        out.stop()
        return Run(sink, focus, failures, out, endings) to source
    }

    private fun sounds(range: IntRange) = range.map { Sound(it) }

    @Test fun musicFadesInAtTheStreamsStart() {
        val (r, _) = run(sounds(0..9), fadeIn = true)
        val levels = r.sink.levels.toList()
        assertEquals(10, levels.size)
        // From silence, up over FADE_MS (2400 frames at 16 kHz: about two and a half chunks), then as it is.
        assertTrue("starts quiet: ${levels[0]}", levels[0] < 0x100)
        assertTrue("rising: $levels", levels[1] in (levels[0] + 1) until 0x4040)
        assertEquals(List(6) { 0x4040 }, levels.drop(4))
    }

    @Test fun musicIsLoweredUnderAPromptAndComesBack() {
        val prompt = AtomicBoolean()
        val (r, _) = run(sounds(0..39), lowered = prompt::get) { _, i -> prompt.set(i in 10..24) }
        val levels = r.sink.levels.toList()
        assertEquals("the stream goes on", 40, levels.size)
        assertEquals(List(10) { 0x4040 }, levels.take(10))
        // A fade, two messages long, not a step.
        assertTrue("$levels", levels[11] in 0x1000 until 0x4040)
        val low = (0x4040 * CarAudioOut.UNDER_PROMPT).toInt()
        assertEquals(List(10) { low }, levels.subList(14, 24))
        assertEquals(List(10) { 0x4040 }, levels.takeLast(10))
        assertEquals(listOf(true, false), r.focus.requests)
    }

    @Test fun aPromptIsNeverLowered() {
        val (r, _) = run(sounds(0..9), stream = SoundStream.GUIDANCE, lowered = { true })
        assertEquals(List(10) { 0x4040 }, r.sink.levels.toList())
    }

    @Test fun promptsDontFadeIn() {
        val (r, _) = run(sounds(0..5), stream = SoundStream.GUIDANCE, fadeIn = true)
        assertEquals(List(6) { 0x4040 }, r.sink.levels.toList())
    }

    @Test fun buildsALeadThenSendsEverythingInOrder() {
        val (r, _) = run(sounds(0..9))
        assertEquals((0..9).toList(), r.sink.sent)
        // Nothing reaches the car before the lead (4 messages) is there.
        assertEquals(listOf("start", "0", "1", "2", "3"), r.sink.events.take(5))
        val ts = r.sink.timestamps
        assertTrue("one message apart", ts.zipWithNext().all { (a, b) -> b - a == chunk / 2 * 1_000_000L / 16_000 })
        // Stopped while playing: the car's stream closes and the focus goes back.
        assertEquals("stop", r.sink.events.last())
        assertEquals(listOf(true, false), r.focus.requests)
        assertEquals(0, r.failures.get())
    }

    @Test fun musicWaitingForFocusKeepsOnlyARecentStart() {
        // The car grants focus at message 10: music keeps the live backlog (4), not 10 messages behind.
        val (r, _) = run(sounds(0..19), granted = false) { f, i -> if (i == 10) f.granted = true }
        assertEquals((6..19).toList(), r.sink.sent)
    }

    @Test fun aStreamThatOpensLaterStartsThen() {
        // Asked for at message 0, open at message 10: as with the focus, music doesn't stay 10 messages behind.
        fun late() = FakeSink(SoundStream.MEDIA).apply { opensAfterMs = 10 * chunkMs }
        val (r, _) = run(sounds(0..19), sink = late())
        assertEquals((6..19).toList(), r.sink.sent)
        assertEquals("asked for once", 1, r.sink.events.count { it == "start" })
        val (faded, _) = run(sounds(0..19), sink = late(), fadeIn = true)
        assertTrue("starts quiet", faded.sink.levels[0] < 0x100)
    }

    @Test fun aPromptWaitingForFocusKeepsItsWholeStart() {
        val (r, _) = run(sounds(0..19), stream = SoundStream.GUIDANCE, granted = false) { f, i -> if (i == 10) f.granted = true }
        assertEquals((0..19).toList(), r.sink.sent)
    }

    @Test fun musicThroughAStalledLinkComesLateButWhole() {
        // No acks from message 6 to 15 (640 ms), then the car catches up: without the bigger hold
        // the live backlog (4) would lose 6 of them.
        val sink = FakeSink(SoundStream.MEDIA)
        val (r, _) = run(sounds(0..29), sink = sink, holdThroughStalls = true) { _, i -> sink.stalled = i in 6..15 }
        assertEquals((0..29).toList(), r.sink.sent)
    }

    @Test fun aSecondStallAfterCatchingUpIsHeldToo() {
        val sink = FakeSink(SoundStream.MEDIA)
        val (r, _) = run(sounds(0..59), sink = sink, holdThroughStalls = true) { _, i -> sink.stalled = i in 6..15 || i in 36..45 }
        assertEquals((0..59).toList(), r.sink.sent)
    }

    @Test fun aCarThatHasAckedNothingIsOnlyHeldForOverWiFi() {
        fun sent(wireless: Boolean): List<Int> {
            val sink = FakeSink(SoundStream.MEDIA).apply { neverAcks = true }
            return run(sounds(0..29), sink = sink, holdThroughStalls = true, holdBeforeFirstAck = wireless) { _, i -> sink.stalled = i in 6..15 }.first.sink.sent
        }
        assertEquals((0..29).toList(), sent(wireless = true))
        // Over USB it may never ack: the live backlog only, so that it's given up on as soon as before.
        assertTrue("some of the stall was let go", sent(wireless = false).size < 30)
    }

    @Test fun withoutTheHoldAStallKeepsOnlyTheLiveBacklog() {
        // AARE's own player: the oldest go so the music stays near real time.
        val sink = FakeSink(SoundStream.MEDIA)
        val (r, _) = run(sounds(0..29), sink = sink) { _, i -> sink.stalled = i in 6..15 }
        assertTrue("some of the stall was let go", r.sink.sent.size < 30)
        assertEquals((16..29).toList(), r.sink.sent.filter { it >= 16 })
    }

    @Test fun threeSecondsOfSilenceCloseTheStream() {
        // 50 quiet messages are 3.2 s.
        val (r, _) = run(sounds(0..4) + List(50) { Quiet })
        assertEquals(listOf(true, false), r.focus.requests)
        assertEquals(1, r.sink.events.count { it == "stop" })
        assertFalse(r.sink.started)
    }

    @Test fun theVoiceEnginesGuidanceClosesAfterEightHundredMsOfSilence() {
        // 15 quiet messages at 64 ms each are 960 ms (> 800 ms, well under 3 s).
        val (r, _) = run(sounds(0..4) + List(15) { Quiet }, stream = SoundStream.GUIDANCE,
            silenceMs = CarAudioOut.VOICE_ENGINE_SILENCE_MS)
        assertEquals(listOf(true, false), r.focus.requests)
        assertEquals(1, r.sink.events.count { it == "stop" })
        assertFalse(r.sink.started)
    }

    @Test fun capturedGuidanceKeepsTheThreeSecondSilence() {
        // Root, Shizuku or screen capture of navigation voice: unchanged, 960 ms of silence doesn't close it.
        val (r, _) = run(sounds(0..4) + List(15) { Quiet }, stream = SoundStream.GUIDANCE)
        // The stream stays open through all of it: only the test's own stop closes it, at the end.
        assertEquals("start", r.sink.events.first())
        assertEquals(15, r.sink.events.count { it == "-" })
        assertEquals(listOf("stop"), r.sink.events.filter { it == "start" || it == "stop" }.drop(1))
    }

    @Test fun losingFocusMidStreamClosesItAndOpensANewOneWithAFreshLead() {
        // Focus lost at message 6, back at 9.
        val (r, _) = run(sounds(0..14)) { f, i -> if (i == 6) f.granted = false; if (i == 9) f.granted = true }
        assertEquals(2, r.sink.events.count { it == "start" })
        assertFalse("the message that found focus gone isn't sent", 6 in r.sink.sent)
        assertEquals(listOf(7, 8, 9, 10), r.sink.sent.dropWhile { it != 7 }.take(4))
    }

    @Test fun aCaptureThatEndsByItselfReportsAFailure() {
        val (r, source) = run(sounds(0..5) + End)
        assertEquals(1, r.failures.get())
        assertEquals(listOf(CarAudioOut.Ended.DIED), r.endings)
        assertEquals(1, source.released.get())
        assertEquals(listOf(true, false), r.focus.requests)
    }

    @Test fun stoppingIsNotAFailure() {
        val (r, source) = run(sounds(0..5))
        assertEquals(0, r.failures.get())
        assertEquals(1, source.released.get())
    }

    @Test fun aCaptureThatCannotStartReportsAFailure() {
        val (r, source) = run(sounds(0..5), starts = false)
        assertEquals(1, r.failures.get())
        assertEquals(listOf(CarAudioOut.Ended.REFUSED_AT_START), r.endings)
        assertEquals(1, source.released.get())
        assertTrue(r.sink.events.isEmpty())
    }

    /** A capture stopped while its thread is held in start() ([inStart]) or in a read, and what it reported once let go. */
    private fun stoppedWhileBlocked(steps: List<Step>, starts: Boolean, inStart: Boolean): Pair<List<CarAudioOut.Ended>, ScriptedSource> {
        val reached = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val captureThread = java.util.concurrent.atomic.AtomicReference<Thread>()
        val block = { captureThread.set(Thread.currentThread()); reached.countDown(); stopped.await(5, TimeUnit.SECONDS); Unit }
        val endings = java.util.Collections.synchronizedList(mutableListOf<CarAudioOut.Ended>())
        val source = ScriptedSource(steps, AtomicLong(100_000), starts,
            whileStarting = { if (inStart) block() }, before = { if (!inStart) block() })
        val out = CarAudioOut(source, FakeSink(SoundStream.MEDIA), FakeFocus(true), onFailed = { endings += it })
        out.start()
        assertTrue("the capture thread got there", reached.await(5, TimeUnit.SECONDS))
        // stop() gives up waiting for the thread after 500 ms: it is let go only afterwards.
        out.stop()
        stopped.countDown()
        // Until the thread is done: a report would come after the source's release.
        captureThread.get().join(5_000)
        assertFalse("the capture thread ended", captureThread.get().isAlive)
        return endings to source
    }

    @Test fun stoppingDuringAStartThatThenFailsReportsNothing() {
        val (endings, source) = stoppedWhileBlocked(sounds(0..5), starts = false, inStart = true)
        assertEquals(1, source.released.get())
        assertTrue(endings.isEmpty())
    }

    @Test fun stoppingJustAsTheCaptureEndsReportsNothing() {
        val (endings, source) = stoppedWhileBlocked(listOf(End), starts = true, inStart = false)
        assertEquals(1, source.released.get())
        assertTrue(endings.isEmpty())
    }

    private fun quiet(ms: Long) = List((ms / chunkMs).toInt()) { Quiet }
    private fun music(ms: Long) = List((ms / chunkMs).toInt()) { Sound(1 + it % 100) }

    @Test fun musicWaitsForACarThatNeedsARestBetweenStreams() {
        // The pause is over 1.5 s after the stream closed: a Ford takes a stream started then at a sixth of its speed.
        val (r, _) = run(music(2_000) + quiet(4_500) + music(12_000), restMs = 6_000)
        assertEquals(2, r.sink.startedAt.size)
        val rest = r.sink.startedAt[1] - r.sink.stoppedAt[0]
        assertTrue("rested $rest ms", rest in 6_000..6_500)
        // The car isn't asked for its focus before that: the radio, if there was one, plays on meanwhile.
        assertEquals(listOf(true, false, true, false), r.focus.requests)
    }

    @Test fun musicOfAnotherCarStartsAtOnce() {
        val (r, _) = run(music(2_000) + quiet(4_500) + music(3_000))
        assertTrue(r.sink.startedAt[1] - r.sink.stoppedAt[0] < 2_000)
    }

    @Test fun aPromptNeverWaitsForTheRest() {
        val (r, _) = run(music(2_000) + quiet(4_500) + music(3_000), stream = SoundStream.GUIDANCE, restMs = 6_000)
        assertTrue(r.sink.startedAt[1] - r.sink.stoppedAt[0] < 2_000)
    }

    @Test fun aShortPauseKeepsTheStreamOfACarThatNeedsARest() {
        val (r, _) = run(music(2_000) + quiet(20_000) + music(3_000), silenceMs = CarAudioOut.RESTING_CAR_SILENCE_MS, restMs = 6_000)
        assertEquals(1, r.sink.startedAt.size)
    }

    @Test fun afterAPromptTheMusicRestsToo() {
        // The car takes the focus away for 2 s: the stream closes, and the next one waits for its rest.
        val back = (4_000 / chunkMs).toInt()
        val (r, _) = run(music(12_000), restMs = 6_000) { focus, i -> focus.granted = i < (2_000 / chunkMs).toInt() || i >= back }
        assertEquals(2, r.sink.startedAt.size)
        val rest = r.sink.startedAt[1] - r.sink.stoppedAt[0]
        assertTrue("rested $rest ms", rest in 6_000..6_500)
    }

    @Test fun afterAShortCallTheMusicAsksTheCarAgain() {
        // The car takes the focus for a call and doesn't hand it back; the music pauses for 15 s of it.
        val call = (2_000 / chunkMs).toInt()
        val (r, _) = run(music(2_000) + quiet(15_000) + music(3_000), silenceMs = CarAudioOut.RESTING_CAR_SILENCE_MS, restMs = 6_000) { focus, i ->
            focus.granted = i < call || focus.requests.size == 3
        }
        assertEquals(listOf(true, false, true), r.focus.requests.take(3))
        assertEquals(2, r.sink.startedAt.size)
    }

    @Test fun aCarThatTakesTheSoundTooSlowlyIsOnlyNoted() {
        // No rule for this car: its stream stays as it is, and the log says so once.
        val sink = FakeSink(SoundStream.MEDIA).apply { slowStreams = setOf(0) }
        DiagLog.clear()
        val (r, _) = run(music(60_000), sink = sink)
        assertEquals(1, r.sink.startedAt.size)
        assertEquals("closed at the end only", 1, r.sink.stoppedAt.size)
        assertEquals(listOf(true, false), r.focus.requests)
        assertEquals(1, DiagLog.lines.value.count { "far too slowly" in it })
    }

    @Test fun aCarThatKeepsUpIsNotNoted() {
        DiagLog.clear()
        run(music(60_000))
        assertEquals(0, DiagLog.lines.value.count { "far too slowly" in it })
    }

    /** Music that goes silent while its player plays didn't reach AARE; a paused one is as it should be. */
    @Test fun theLogTellsWhatThePlayerDidWhenTheMusicWentSilent() {
        fun endings(stream: SoundStream, playerState: () -> String?): List<String> {
            DiagLog.clear()
            run(music(2_000) + quiet(CarAudioOut.SILENCE_MS + 1_000), stream = stream, playerState = playerState)
            return DiagLog.lines.value.filter { "ended by silence" in it }.map { it.substringAfterLast(", ") }
        }
        assertEquals(listOf("its player says it plays"), endings(SoundStream.MEDIA) { "its player says it plays" })
        assertEquals(listOf("no player known"), endings(SoundStream.MEDIA) { null })
        assertEquals("prompts have no player", emptyList<String>(), endings(SoundStream.GUIDANCE) { "its player says it plays" })
    }

    @Test fun aStreamThatEndsWithTheSessionDidNotGoSilent() {
        DiagLog.clear()
        run(music(2_000))
        assertEquals(0, DiagLog.lines.value.count { "ended by silence" in it })
    }
}
