package net.prototux.aare.carplay.link

import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.net.CarNetwork
import net.prototux.aare.carplay.net.CarServer
import net.prototux.aare.carplay.net.SessionSettings
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.session.CarDisplay
import net.prototux.aare.carplay.session.PhoneDescription
import net.prototux.aare.carplay.session.SessionHabits
import net.prototux.aare.link.CarBluetoothListener
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarInputListener
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarKeyReport
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarMicListener
import net.prototux.aare.link.CarOffer
import net.prototux.aare.link.CarParts
import net.prototux.aare.link.CarPhoneButton
import net.prototux.aare.link.CarReadingsListener
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.CarSpeakerListener
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.link.Sides
import net.prototux.aare.link.SoundStream
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** As the app sees it: only the common interface, over real connections to the made-up car. */
class CarPlayLinkTest {
    /** The heads of what came for the screen. */
    private val heads = CopyOnWriteArrayList<ByteArray>()
    private val server = CarServer(onScreen = { head, _ -> heads += head })
    private val heard = LinkedBlockingQueue<String>()
    /** The app's own, which its listeners need. */
    private val appLock = ReentrantLock()
    private var car: CarIntroduction? = null
    private lateinit var offer: CarOffer
    private var videoOffers = emptyList<VideoOffer>()
    private var canH265 = true
    private lateinit var end: LinkEnd

    private fun hears(what: String) = appLock.withLock { heard += what }

    private val parts = object : CarParts {
        override val screen = object : CarScreenListener {
            override fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>) = 0
            override fun onVideoStart(offer: VideoOffer) = hears("video ${offer.width}x${offer.height}")
            override fun onVideoFocus(projected: Boolean) = hears("shown $projected")
            override fun onKeyFrameNeeded() = hears("key frame")
        }
        override fun pickVideoCodec(offers: List<VideoOffer>): VideoCodecKind { videoOffers = offers; return if (canH265) offers.first().codec!! else VideoCodecKind.H264 }
        override fun cluster() = object : CarScreenListener {
            override fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>) = 0
            override fun onVideoStart(offer: VideoOffer) = hears("cluster ${offer.width}x${offer.height}")
            override fun onVideoFocus(projected: Boolean) = hears("cluster shown $projected")
            override fun onKeyFrameNeeded() = hears("cluster key frame")
        }
        override val speakers = object : CarSpeakerListener { override fun onReady(speaker: CarSpeaker) = hears("speaker ${speaker.stream}") }
        override val microphone = object : CarMicListener {
            override fun onMicOpened(ok: Boolean) = hears("microphone $ok")
            override fun onMicData(data: ByteArray, offset: Int, length: Int, timestampUs: Long) = hears("spoken ${data[offset]} $length")
        }
        override val controls = object : CarInputListener {
            override fun onTouch(touch: CarTouch) = hears("touch ${touch.action}")
            override fun onKeys(keys: List<CarKeyReport>) = hears("keys " + keys.joinToString { "${it.code} ${it.down}" })
            override fun onTurns(steps: List<Int>) {}
            override fun onTouchpad(touch: CarTouch) {}
        }
        override val readings = CarReadingsListener { hears("night ${it.nightMode}, status ${it.drivingStatus}") }
        override fun onPhoneButton(button: CarPhoneButton) {}
        override val bluetooth: CarBluetoothListener get() = error("not asked for")
        override fun phoneBluetoothAddress(): String? = null
        override fun onOffered(offer: CarOffer) { this@CarPlayLinkTest.offer = offer }
    }

    private val listener = object : CarLinkListener {
        override fun onNote(line: String) {}
        override fun onCar(car: CarIntroduction): CarParts { this@CarPlayLinkTest.car = car; return parts }
        override fun onRunning() = hears("running")
        override fun onSoundFocus(focus: CarFocus) = hears("sound ${focus.state}${if (focus.unsolicited) " by itself" else ""}")
        override fun onEnded(end: LinkEnd) { this@CarPlayLinkTest.end = end; hears("ended") }
    }

    private val network = object : CarNetwork {
        override fun connect(address: InetAddress, port: Int, timeoutMs: Int) = Socket().apply { connect(InetSocketAddress(address, port), timeoutMs) }
        override fun datagrams() = DatagramSocket()
    }

    @Volatile private var broke: CarPart? = null
    private val link = CarPlayLink(network, Receiver(listOf(server.address), server.port), SessionSettings(
        PhoneDescription("Phone", "02:00:00:00:00:01", "02:00:00:00:00:02"), PhoneIdentity.new(), null, null, SessionHabits(), { throw IOException("no encoder here") }),
        "02:00:00:00:00:03", listener, remember = { hears("remembered") }, onBreaks = { broke = it })

    @After
    fun close() = server.close()

    private fun expect(vararg what: String) = what.forEach { assertEquals(it, heard.poll(5, TimeUnit.SECONDS)) }
    private fun until(what: String, so: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!so()) { assertTrue(what, System.nanoTime() < end); Thread.sleep(5) } }
    private fun run() { link.start(); expect("remembered", "video 1280x480", "shown true", "speaker MEDIA", "running") }
    private fun modes(transfer: Int, resource: Int) = server.act { asks("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to resource, "transferType" to transfer)))) }
    private val picture = byteArrayOf(0, 0, 0, 1, 0x65, 1, 2, 3)

    private fun motorcycle() {
        server.car.info = server.car.info + mapOf("sourceVersion" to "475.8.2", "manufacturer" to "GUANGZHOU CHUANGRUI",
            "displayPanels" to listOf(mapOf("widthPixels" to 1280, "heightPixels" to 480, "initialVideoStreams" to listOf(mapOf("uuid" to "main", "originYPixels" to 84)))))
        run()
    }

    @Test
    fun aMotorcyclesScreen() {
        motorcycle()
        assertEquals(listOf(VideoCodecKind.H265, VideoCodecKind.H264), videoOffers.map { it.codec })
        assertEquals("its instruments", Sides(0, 84, 0, 0), videoOffers.first().area.insets)
        val screen = offer.screen!!
        fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val sets = bytes("0000000140010c01ffff016000000300900000030000030078928090" + "00000001420101016000000300900000030000030078a00642005016592a4932bc05a02000000300200000030141" + "000000014401c172b46240")
        val whole = bytes("000000012801af11")
        fun marks() = heads.filter { it[4].toInt() != 2 }.map { h -> (4..7).joinToString("") { "%02x".format(h[it]) } }
        screen.sendCodecConfig(sets, 0, sets.size)
        fun send(data: ByteArray) { val sent = marks().size; screen.sendFrame(data, 0, data.size, 0, keyFrame = true) {}; until("a picture") { marks().size > sent && marks().last().startsWith("00") } }
        send(whole); send(whole)
        assertEquals("described once", listOf("01001e01", "00100000", "00000000"), marks())
        server.act { asks("forceKeyFrame") }
        expect("key frame")
        send(whole)
        assertEquals("and again when it asks", listOf("01001e01", "00100000"), marks().drop(3))
    }

    @Test
    fun aMotorcycleAndAPhoneWithoutH265() {
        canH265 = false
        motorcycle()
        val sets = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 3, 0, 0, 0, 1, 0x68, 4)
        offer.screen!!.sendCodecConfig(sets, 0, sets.size)
        offer.screen!!.sendFrame(picture, 0, picture.size, 0, keyFrame = true) {}
        until("a picture") { 0 in server.screen }
        assertEquals("as for any other car", 4, heads.first { it[4].toInt() == 1 }[6].toInt())
    }

    @Test
    fun aDrive() {
        assertFalse(link.answered)
        run()
        assertEquals(LinkStage.RUNNING, link.stage); assertTrue(link.answered); assertTrue(link.introduced)
        assertEquals("02:00:00:00:00:03", car!!.bluetoothAddress)
        assertTrue(offer.touch); assertNotNull(offer.microphone); assertFalse(offer.controls!!.hasKnob)

        val screen = offer.screen!!
        var back = 0
        screen.sendFrame(picture, 0, picture.size, 0, keyFrame = true) { back++ }
        until("a picture") { 0 in server.screen }
        modes(3, 1)
        expect("shown false")
        val before = server.screen.count { it == 0 }
        screen.sendFrame(picture, 0, picture.size, 0, keyFrame = true) { back++ }
        assertEquals("the buffer comes back, sent or not", 2, back)
        modes(4, 1)
        expect("shown true", "key frame")
        assertEquals(before, server.screen.count { it == 0 })

        server.act { asks("hidSendReport", beside = mapOf("uuid" to 1, "hidReport" to byteArrayOf(1, 10, 0, 10, 0))); asks("requestSiri", mapOf("siriAction" to 2)); asks("setLimitedUI", mapOf("limitedUI" to true)) }
        expect("touch DOWN", "keys 84 true", "keys 84 false", "night null, status 31")

        screen.requestNativeFocus()
        until("the car is asked for its own screen") { synchronized(server.car) { server.car.asked.last { it != "POST /feedback" } == "requestUI" } }
        link.stop()
        expect("key frame".takeIf { heard.peek() == it } ?: "ended")
        until("the end") { link.stage == LinkStage.ENDED }
        assertNull(end.error); assertEquals(LinkStage.RUNNING, end.during); assertNotNull(screen.closingReport); assertFalse(screen.focused)
    }

    @Test
    fun theCluster() {
        server.car.enables = listOf("altScreen")
        run()
        val cluster = offer.cluster!!
        expect("cluster 400x400", "cluster shown true")
        // Nobody sees it yet: a whole picture every second, and nothing else.
        expect("cluster key frame")
        val part = byteArrayOf(0, 0, 0, 1, 0x41, 1, 2, 3)
        fun send(bytes: ByteArray, whole: Boolean) = cluster.sendFrame(bytes, 0, bytes.size, 0, keyFrame = whole) {}
        fun pictures() = server.cluster.count { it == 0 }
        send(picture, true); send(part, false); send(picture, true)
        until("two whole ones") { pictures() == 2 }
        server.act { asks("showUI", mapOf("uuid" to "small")) }
        until("a whole one is wanted at once") { heard.poll() == "cluster key frame" }
        send(part, false); send(picture, true); send(part, false)
        until("one whole and what follows it") { pictures() == 4 }
        Thread.sleep(50); assertEquals(4, pictures())
        // It breaks: the drive goes on.
        server.closeCluster()
        Thread.sleep(1_200)
        assertEquals(LinkStage.RUNNING, link.stage); assertNull(broke)
    }

    @Test
    fun music() {
        run()
        val speaker = offer.speakers.single()
        assertEquals(SoundStream.MEDIA, speaker.stream); assertFalse(speaker.started); assertFalse(speaker.hasRoom); assertNull(speaker.idleMs)
        link.soundFocus.request(FocusRequest.MUSIC, afterSound = false)
        expect("sound GAIN")
        // As the app does, again and again until it's open.
        until("the stream opens") { speaker.startPlayback(); speaker.started }
        assertEquals(1, synchronized(server.car) { server.car.asked.count { it == "SETUP /" } } - 1)
        assertTrue(speaker.hasRoom); assertTrue(speaker.sendPcm(ByteArray(4000), 10, 3840, 0))
        until("sound") { server.sound.size > 3 }
        speaker.stopPlayback()
        assertFalse(speaker.started); assertTrue(speaker.idleMs!! < 1000)
        speaker.startPlayback()
        assertTrue("it was only silent", speaker.started)

        modes(3, 2); expect("sound LOSS_TRANSIENT by itself")
        link.soundFocus.request(FocusRequest.PROMPT, afterSound = false); expect("sound GAIN_TRANSIENT_GUIDANCE_ONLY")
        modes(4, 2); expect("sound GAIN by itself")
        modes(1, 2); expect("sound LOSS by itself")
        link.soundFocus.request(FocusRequest.MUSIC, afterSound = false); expect("sound GAIN by itself", "sound GAIN")
    }

    @Test
    fun theMicrophone() {
        run()
        val mic = offer.microphone!!
        assertTrue(mic.opened); assertFalse(mic.open); assertEquals(24_000, mic.format!!.sampleRate)
        mic.openMic()
        // The phone has to say something for the car to listen, even if it's silence.
        until("silence") { server.sound.size > 3 }
        assertEquals("one port for both ways", synchronized(server.car) { server.car.microphonePort }, server.sound.last().from)
        server.speak(ByteArray(640) { 7 }); server.speak(ByteArray(640) { 8 })
        expect("microphone true", "spoken 7 640", "spoken 8 640")
        assertTrue(mic.open)
        mic.closeMic()
        assertFalse(mic.open)
        link.stop(); expect("ended")
        assertNull(broke)
    }

    @Test
    fun aCarThatLeavesOverItsMicrophone() {
        run()
        offer.microphone!!.openMic()
        until("silence") { server.sound.size > 3 }
        server.hangUp(); expect("ended")
        assertEquals(CarPart.MICROPHONE, broke)
    }

    @Test
    fun theAppNeverWaitsForTheConnection() {
        run()
        // The app's thread holds its lock, and the connection's waits for it with its own.
        appLock.lock()
        try {
            modes(3, 2)
            until("the connection waits for the app") { appLock.hasQueuedThreads() }
            val before = System.nanoTime()
            link.soundFocus.request(FocusRequest.MUSIC, afterSound = false)
            offer.speakers.single().run { startPlayback(); hasRoom; sendPcm(ByteArray(100), 0, 100, 0); stopPlayback() }
            offer.screen!!.run { repeat(10) { sendFrame(picture, 0, picture.size, 0, keyFrame = it == 0) {} }; requestProjectedFocus(); requestNativeFocus(); report() }
            link.notices.guiding(true)
            link.stop()
            assertTrue("it went on at once", System.nanoTime() - before < 1_000_000_000)
        } finally { appLock.unlock() }
        until("the end") { link.stage == LinkStage.ENDED }
    }

    @Test
    fun aCarThatRefuses() {
        synchronized(server.car) { server.car.refuses["SETUP /"] = 400 }
        link.start()
        expect("remembered", "ended")
        assertTrue(end.error!!.message!!.contains("refused its screen")); assertEquals(LinkStage.OPENING, end.during); assertTrue(link.introduced)
    }

    @Test
    fun sizesAndTimes() {
        fun display(mm: Int?) = CarDisplay("a", 1920, 720, mm, null, 60, false)
        assertEquals(168, PlayScreen.density(display(290))); assertEquals(0, PlayScreen.density(display(null)))
        assertEquals(5_000_000_000, PlayScreen.madeAt(5_000_000, now = 5_010_000_000))
        assertEquals("another clock", 9_000_000_000, PlayScreen.madeAt(5_000_000, now = 9_000_000_000))
    }
}
