package net.prototux.aare.aap

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.aap.channels.VideoChannel
import net.prototux.aare.aap.sim.HeadUnitSimulator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The stream starts once the car hands over its screen, and anyway if it never answers the focus
 * request (the fallback, from filipeniquini's VW Play fix, #162). With vehicles.json
 * `startVideoOnFocus: false` (VideoChannel's startOnFocus), it starts on the Config.
 */
class StartVideoOnFocusTest {
    private var hu: HeadUnitSimulator? = null
    private val configChosen = CountDownLatch(1)
    private val focusGained = CountDownLatch(1)
    private val streaming = AtomicBoolean(true)
    private val notes = CopyOnWriteArrayList<String>()
    @Volatile private var video: VideoChannel? = null

    private val sim get() = hu!!
    private val channel get() = video!!
    private val videoStarts get() = sim.starts[sim.video]?.size ?: 0

    private fun connect(startOnFocus: Boolean, answerVideoFocus: Boolean, focusBeforeConfig: Boolean = false) {
        val server = ServerSocket(0)
        val huSocket = Socket("127.0.0.1", server.localPort)
        val phoneSocket = server.accept()
        server.close()
        hu = HeadUnitSimulator(SocketTransport(huSocket), maxUnacked = 2, answerVideoFocus = answerVideoFocus, focusBeforeConfig = focusBeforeConfig)
        val id = SelfSignedCertificate.generate("phone")
        AapSession(
            SocketTransport(phoneSocket),
            PhoneIdentity(id.certificate, id.keyPair.private),
            PhoneDescription(deviceName = "Test phone", label = "AARE", instanceId = "test-1"),
            callbacks = object : AapSession.Callbacks {
                override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse): List<ServiceChannel> =
                    response.channelsList.mapNotNull { s ->
                        if (s.hasMediaSinkService() && s.mediaSinkService.videoConfigsCount > 0)
                            VideoChannel(s, Listener(), startOnFocus = startOnFocus).also { video = it } else null
                    }
                override fun onRunning(session: AapSession) {}
                override fun onClosed(session: AapSession, reason: String, error: Throwable?) {}
            },
        ).start()
        sim.start()
        assertTrue("the car should send its video config", configChosen.await(10, TimeUnit.SECONDS))
        Thread.sleep(300) // the channel finishes handling the config after choosing
    }

    @After
    fun tearDown() {
        streaming.set(false)
        hu?.stop()
    }

    /** Waits up to 3 s for [condition]. */
    private fun eventually(condition: () -> Boolean): Boolean {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (!condition() && System.nanoTime() < until) Thread.sleep(10)
        return condition()
    }

    /** Stands in for the encoder, which runs from the Config on whether or not frames can be sent. */
    private inner class Listener : VideoChannel.Listener {
        override fun chooseConfiguration(configs: List<VideoConfiguration>, preferred: List<Int>): Int {
            configChosen.countDown()
            return 0
        }
        override fun onVideoStart(index: Int, config: VideoConfiguration) {
            video!!.sendCodecConfig(byteArrayOf(0, 0, 0, 1, 0x67), 0, 5)
            Thread {
                var n = 0
                while (streaming.get()) {
                    video!!.sendFrame(ByteArray(10 + 1_000), 10, 1_000, n * 33_333L, n % 10 == 0) {}
                    n++
                    Thread.sleep(5)
                }
            }.start()
        }
        override fun onVideoFocus(projected: Boolean) { if (projected) focusGained.countDown() }
        override fun onKeyFrameNeeded() {}
        override fun onNote(line: String) { notes += line }
    }

    @Test
    fun turnedOffTheStreamStartsOnTheConfigWithoutFallback() {
        connect(startOnFocus = false, answerVideoFocus = false)
        assertTrue("START right after the config", eventually { videoStarts == 1 })
        assertFalse("the fallback is only for the cars that need it", channel.assumeProjectedIfUnanswered())
        Thread.sleep(200)
        assertEquals(1, videoStarts)
    }

    @Test
    fun theStreamWaitsForFocusAndStartsOnceOnIt() {
        connect(startOnFocus = true, answerVideoFocus = true)
        assertTrue(focusGained.await(5, TimeUnit.SECONDS))
        assertTrue("frames should reach the head unit", sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        assertFalse("the car answered: no fallback", channel.assumeProjectedIfUnanswered())
        Thread.sleep(200)
        assertEquals(1, videoStarts)
        assertEquals(0, sim.videoStops.get())
    }

    @Test
    fun aSilentCarGetsVideoOnceFocusIsAssumed() {
        connect(startOnFocus = true, answerVideoFocus = false)
        assertNull("the stream waits for focus", sim.videoStart)
        assertEquals("nothing is sent before the fallback", 0, sim.videoFrames.get())

        assertTrue(channel.assumeProjectedIfUnanswered())

        assertTrue(focusGained.await(3, TimeUnit.SECONDS))
        assertTrue("frames should reach the head unit", sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        assertFalse("applied once only", channel.assumeProjectedIfUnanswered())
        assertEquals(1, videoStarts)
    }

    /** #274: the focus came before the Config, and the stream was started on both. */
    @Test
    fun aFocusBeforeTheConfigGivesOneStart() {
        for (onFocus in listOf(true, false)) {
            connect(startOnFocus = onFocus, answerVideoFocus = false, focusBeforeConfig = true)
            assertTrue("START with the config", eventually { videoStarts == 1 })
            assertTrue("the car gave its screen: nobody asks again", channel.focusHeard)
            assertFalse("nor assumes it", channel.assumeProjectedIfUnanswered())
            Thread.sleep(200)
            assertEquals(1, videoStarts)
            hu?.stop()
        }
    }

    @Test
    fun aCarRefusingFocusIsNotOverruled() {
        connect(startOnFocus = true, answerVideoFocus = false)
        sim.requestFocusNative()
        assertTrue(eventually { channel.focusHeard })

        assertFalse(channel.assumeProjectedIfUnanswered())

        Thread.sleep(300)
        assertFalse(channel.focused)
        assertNull("no stream without focus", sim.videoStart)
    }

    /** The car's focus comes after the fallback started the stream: it gets a START after its focus. */
    @Test
    fun theCarsLateFocusStartsAFreshStream() {
        connect(startOnFocus = true, answerVideoFocus = false)
        assertTrue(channel.assumeProjectedIfUnanswered())
        assertTrue(sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        val configsBefore = sim.codecConfigs.get()

        sim.requestFocusProjected()

        assertTrue("the fallback's stream stops", eventually { sim.videoStops.get() == 1 })
        assertTrue("a new session", eventually { videoStarts == 2 })
        assertTrue("the decoder setup is sent again", eventually { sim.codecConfigs.get() > configsBefore })
        val frames = sim.videoFrames.get()
        assertTrue("frames flow in the new session", eventually { sim.videoFrames.get() > frames + 10 })

        // Later focus changes are the car's own: no more restarts than the reverse camera's.
        sim.requestFocusProjected()
        Thread.sleep(300)
        assertEquals(2, videoStarts)
        assertEquals(1, sim.videoStops.get())
    }

    /** The fallback and the car's focus at the same moment: one running stream, every START but the last stopped. */
    @Test
    fun theFallbackRacingTheCarsFocusLeavesOneStream() {
        connect(startOnFocus = true, answerVideoFocus = false)
        val go = CountDownLatch(1)
        val fallback = Thread { go.await(); channel.assumeProjectedIfUnanswered() }.also { it.start() }
        go.countDown()
        sim.requestFocusProjected()
        fallback.join(3_000)

        assertTrue(eventually { channel.started && channel.focused })
        Thread.sleep(300)
        assertTrue("at least one START", videoStarts >= 1)
        assertEquals("every START but the running one was stopped", videoStarts - 1, sim.videoStops.get())
    }

    /** The car's own screen (reverse camera) and back: a new session, as when it starts on the Config. */
    @Test
    fun focusLossStopsTheStreamAndFocusGainStartsANewSession() {
        connect(startOnFocus = true, answerVideoFocus = true)
        assertTrue(sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        val configsBefore = sim.codecConfigs.get()

        sim.requestFocusNative()
        assertTrue("the stream stops with the car's own screen", eventually { sim.videoStops.get() == 1 })
        val stopped = sim.videoFrames.get()

        sim.requestFocusProjected()
        assertTrue("a new session", eventually { videoStarts == 2 })
        assertTrue("the decoder setup is sent again", eventually { sim.codecConfigs.get() > configsBefore })
        assertTrue("frames flow in the new session", eventually { sim.videoFrames.get() > stopped + 10 })
    }

    /** What a report of a black screen needs: each START, and how far it got when the car takes its screen back at once. */
    @Test
    fun theLogTellsOfEachStartAndOfAScreenTakenBack() {
        connect(startOnFocus = true, answerVideoFocus = true)
        assertTrue(sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        assertTrue("one line for the first stream: $notes", eventually { notes.size == 1 })
        assertTrue(notes[0], notes[0].startsWith("video: stream 0 starts with #0, ") && "after it gave its screen" in notes[0])

        sim.requestFocusNative()
        assertTrue("$notes", eventually { notes.size == 2 })
        assertTrue(notes[1], Regex("video: the car took its screen back after \\d+ ms, with [1-9]\\d* pictures sent and \\d+ acknowledged").matches(notes[1]))

        sim.requestFocusProjected()
        assertTrue("$notes", eventually { notes.size == 3 })
        assertTrue("the codec config was made by then: ${notes[2]}", notes[2].startsWith("video: stream 1 starts") && notes[2].endsWith("codec config 5 bytes"))
    }

    @Test
    fun aScreenThePhoneGivesBackIsNoNews() {
        connect(startOnFocus = true, answerVideoFocus = true)
        assertTrue(sim.firstVideoFrame.await(5, TimeUnit.SECONDS))
        channel.requestNativeFocus()
        assertTrue("the car shows its own screen", eventually { sim.videoStops.get() == 1 })
        Thread.sleep(200)
        assertEquals("only the start: $notes", 1, notes.size)
    }
}
