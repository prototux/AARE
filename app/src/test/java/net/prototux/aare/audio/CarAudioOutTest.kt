package net.prototux.aare.audio

import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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
    private class FakeSink(override val streamType: AudioStreamType) : CarAudioSink {
        /** The test's clock, and when each stream started and ended by it. */
        @Volatile var clock: AtomicLong? = null
        val startedAt: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        val stoppedAt: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        override val idleMs: Long? get() = stoppedAt.lastOrNull()?.takeIf { !started }?.let { clock!!.get() - it }
        /** Streams (counted from 0) that this car takes at a sixth of their speed, with its window full. */
        @Volatile var slowStreams: Set<Int> = emptySet()
        private val slow get() = startedAt.size - 1 in slowStreams
        private var sentNow = 0
        override val config: AudioConfiguration = AudioConfiguration.newBuilder()
            .setSamplingRate(16_000).setNumberOfBits(16).setNumberOfChannels(1).build()
        @Volatile override var started = false
        /** A stalled link: the car's ack window stays full, and what's sent meanwhile is lost. */
        @Volatile var stalled = false
        override val hasRoom: Boolean get() {
            if (!started || stalled) return false
            return !slow || sentNow < WINDOW + takenSlowly
        }
        /** "start", "stop", or the index of the sound sent ("-" for silence), in order. */
        val events: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        val timestamps: MutableList<Long> = java.util.Collections.synchronizedList(mutableListOf())
        private val takenSlowly get() = ((clock!!.get() - startedAt.last()) / (6 * 64)).toInt()
        override fun startPlayback() { started = true; sentNow = 0; events += "start"; clock?.let { startedAt += it.get() } }
        override fun stopPlayback() { started = false; events += "stop"; clock?.let { stoppedAt += it.get() } }
        override fun sendPcm(buf: ByteArray, offset: Int, length: Int, timestampUs: Long): Boolean {
            if (stalled) return false
            events +=  if (buf[offset] == 0.toByte()) "-" else (buf[offset + 2].toInt() and 0xff).toString()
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
        override val streamAcks get() = if (slow) minOf(sentNow, takenSlowly) else sentNow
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
        stream: AudioStreamType = AudioStreamType.AUDIO_STREAM_MEDIA,
        granted: Boolean = true,
        starts: Boolean = true,
        silenceMs: Long = CarAudioOut.SILENCE_MS,
        sink: FakeSink = FakeSink(stream),
        holdThroughStalls: Boolean = false,
        restMs: Long = 0,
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
            clock = { clock.get() }, nanoClock = { clock.get() * 1_000_000 }, silenceMs = silenceMs, holdThroughStalls = holdThroughStalls,
            restMs = restMs)
        out.start()
        assertTrue("the capture was read to its end", source.played.await(5, TimeUnit.SECONDS) || failed.await(5, TimeUnit.SECONDS))
        if (steps.lastOrNull() == End || !starts) failed.await(5, TimeUnit.SECONDS)
        out.stop()
        return Run(sink, focus, failures, out, endings) to source
    }

    private fun sounds(range: IntRange) = range.map { Sound(it) }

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

    @Test fun aPromptWaitingForFocusKeepsItsWholeStart() {
        val (r, _) = run(sounds(0..19), stream = AudioStreamType.AUDIO_STREAM_GUIDANCE, granted = false) { f, i -> if (i == 10) f.granted = true }
        assertEquals((0..19).toList(), r.sink.sent)
    }

    @Test fun musicThroughAStalledWirelessLinkComesLateButWhole() {
        // The link stalls from message 6 to 15 (640 ms), then catches up: without the bigger hold
        // the live backlog (4) would lose 6 of them.
        val sink = FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA)
        val (r, _) = run(sounds(0..29), sink = sink, holdThroughStalls = true) { _, i -> sink.stalled = i in 6..15 }
        assertEquals((0..29).toList(), r.sink.sent)
    }

    @Test fun aSecondStallAfterCatchingUpIsHeldToo() {
        val sink = FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA)
        val (r, _) = run(sounds(0..59), sink = sink, holdThroughStalls = true) { _, i -> sink.stalled = i in 6..15 || i in 36..45 }
        assertEquals((0..59).toList(), r.sink.sent)
    }

    @Test fun withoutTheHoldAStallKeepsOnlyTheLiveBacklog() {
        // USB, or AARE's own player: as before, the oldest go so the music stays near real time.
        val sink = FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA)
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
        val (r, _) = run(sounds(0..4) + List(15) { Quiet }, stream = AudioStreamType.AUDIO_STREAM_GUIDANCE,
            silenceMs = CarAudioOut.VOICE_ENGINE_SILENCE_MS)
        assertEquals(listOf(true, false), r.focus.requests)
        assertEquals(1, r.sink.events.count { it == "stop" })
        assertFalse(r.sink.started)
    }

    @Test fun capturedGuidanceKeepsTheThreeSecondSilence() {
        // Root, Shizuku or screen capture of navigation voice: unchanged, 960 ms of silence doesn't close it.
        val (r, _) = run(sounds(0..4) + List(15) { Quiet }, stream = AudioStreamType.AUDIO_STREAM_GUIDANCE)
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
        val out = CarAudioOut(source, FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA), FakeFocus(true), onFailed = { endings += it })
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
        val (r, _) = run(music(2_000) + quiet(4_500) + music(3_000), stream = AudioStreamType.AUDIO_STREAM_GUIDANCE, restMs = 6_000)
        assertTrue(r.sink.startedAt[1] - r.sink.stoppedAt[0] < 2_000)
    }

    @Test fun aShortPauseKeepsTheStreamOfACarThatNeedsARest() {
        val (r, _) = run(music(2_000) + quiet(20_000) + music(3_000), silenceMs = CarAudioOut.RESTING_CAR_SILENCE_MS, restMs = 6_000)
        assertEquals(1, r.sink.startedAt.size)
    }

    @Test fun musicTheCarTakesTooSlowlyGetsANewStream() {
        // No rule for this car: its second stream is slow, which shows after two windows of 3 s.
        val sink = FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA).apply { slowStreams = setOf(1) }
        val (r, _) = run(music(2_000) + quiet(4_500) + music(20_000), sink = sink)
        assertEquals(3, r.sink.startedAt.size)
        assertTrue(r.sink.stoppedAt[1] - r.sink.startedAt[1] in 6_000..6_500)
        assertTrue(r.sink.startedAt[2] - r.sink.stoppedAt[1] in 6_000..6_500)
    }

    @Test fun aLinkTooSlowForSoundIsNotStartedOverForGood() {
        val sink = FakeSink(AudioStreamType.AUDIO_STREAM_MEDIA).apply { slowStreams = (0..100).toSet() }
        val (r, _) = run(music(120_000), sink = sink)
        assertEquals(4, r.sink.startedAt.size) // three times anew, then it stays
    }
}
