package net.prototux.aare.carplay.session

import java.security.SecureRandom
import net.prototux.aare.carplay.crypto.Signatures
import net.prototux.aare.carplay.accessory.AccessoryHabits
import net.prototux.aare.carplay.accessory.FakeCar
import net.prototux.aare.carplay.accessory.Marker
import net.prototux.aare.carplay.accessory.Messages
import net.prototux.aare.carplay.accessory.PhoneAbout
import net.prototux.aare.carplay.accessory.PhoneTime
import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.input.InputEvent
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.pairing.PairingCar
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.sound.MicPackets
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.carplay.video.VideoMessages
import net.prototux.aare.link.LinkStage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPlaySessionTest {
    private val identity = PhoneIdentity("5B4A7E6C-0000-4000-8000-000000000001", Signatures.newSecret(SecureRandom()))

    /** A phone and a car with two cables between them, and a clock that only moves when told. */
    private inner class Drive(
        val car: SessionCar = SessionCar(), known: PairedCar? = null, expectedKey: ByteArray? = null, habits: SessionHabits = SessionHabits(),
        accessory: AccessoryMemory? = null, isOld: Boolean = false,
    ) : SessionOpener, SessionListener {
        val heard = ArrayList<String>()
        var paired: PairedCar? = null
        var end: SessionEnd? = null
        var now = 0L
        val session = CarPlaySession(PhoneDescription("Phone", "02:00:00:00:00:01", "02:00:00:00:00:02"), identity, known, expectedKey, listOf("viewAreas"), 4000, habits, accessory,
            this, this, car::hearsControl, car::hearsEvents, isOld = isOld)

        init { session.open(now); talk() }

        /** Until both have nothing more to say. */
        fun talk() {
            while (true) {
                val control = car.control.removeFirstOrNull()
                // In two pieces, as a network may.
                if (control != null) { val half = control.size / 2; session.control(control, 0, half, now); session.control(control, half, control.size - half, now); continue }
                val event = car.events.removeFirstOrNull() ?: break
                session.events(event, 0, event.size, now)
            }
        }

        fun pass(ms: Long) { val until = now + ms; while (now < until) { now = minOf(until, maxOf(now + 1, session.tick(now))); session.tick(now); talk() } }

        fun says(type: String, params: Map<String, Any> = emptyMap(), beside: Map<String, Any> = emptyMap()) { car.asks(type, params, beside); talk() }
        fun modes(transfer: Int, resource: Int = 1) = says("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to resource, "transferType" to transfer, "borrowID" to "x"))))
        fun heardSince(what: () -> Unit): List<String> { val before = heard.size; what(); return heard.drop(before) }

        override fun onPaired(car: PairedCar) { paired = car; heard += "paired" }
        override fun openEvents(eventPort: Int, keepAlivePort: Int?) { heard += "session $eventPort $keepAlivePort"; session.eventsOpen(now) }
        override fun onCar(car: CarInfo, controls: List<InputDevice>, cluster: CarDisplay?) { heard += "car ${car.screen!!.width} ${controls.size}${cluster?.let { " and ${it.width}" }.orEmpty()}" }
        override fun openScreen(display: CarDisplay, port: Int, messages: VideoMessages) { heard += if (display.cluster) "cluster $port" else "screen $port"; session.screenOpen(now) }
        override fun onRunning() { heard += "running" }
        override fun onScreenOwner(phone: Boolean) { heard += if (phone) "screen: phone" else "screen: car" }
        override fun onSoundOwner(phone: Boolean, forNow: Boolean) { heard += if (phone) "sound: phone" else "sound: car" }
        override fun onKeyFrameNeeded(cluster: Boolean) { heard += if (cluster) "key frame, cluster" else "key frame" }
        override fun onClusterShown(on: Boolean) { heard += "cluster shown $on" }
        override fun openSound(stream: SoundStream) { heard += "sound ${stream.use} ${stream.format.sound.sampleRate}${if (stream.format.compressed) " AAC" else ""} ${stream.ports.data}" }
        override fun closeSound(use: SoundUse) { heard += "silence $use" }
        override fun onNoSound(use: SoundUse, why: String) { heard += "no sound $use" }
        override fun onSoundPaused(use: SoundUse) { heard += "paused $use" }
        override fun microphonePort() = 6000
        override fun openMicrophone(packets: MicPackets) { heard += "listening" }
        override fun closeMicrophone() { heard += "not listening" }
        override fun onNoMicrophone(why: String) { heard += "no microphone" }
        override fun onInput(event: InputEvent) { heard += "input ${event.javaClass.simpleName}" }
        override fun onVoiceButton() { heard += "voice" }
        override fun onShowPhone(address: String?) { heard += "show $address" }
        override fun onNight(on: Boolean) { heard += "night $on" }
        override fun onLimited(on: Boolean) { heard += "limited $on" }
        override fun onEnded(end: SessionEnd) { assertNull(this.end); this.end = end; heard += "ended" }
        override fun onNote(line: String) {}
    }

    private val opening = listOf("SETUP /setup", "GET /info", "modesChanged", "SETUP /", "RECORD /")

    // ------------------------------------------------------------------ to the first picture

    @Test
    fun aNewCar() {
        val drive = Drive()
        assertEquals(List(3) { "POST /pair-setup" } + List(2) { "POST /pair-verify" } + opening + "events: hidSetInputMode", drive.car.asked)
        assertEquals(listOf("paired", "session 5001 5002", "car 1280 1", "screen 7110", "running"), drive.heard)
        assertEquals(LinkStage.RUNNING, drive.session.stage)
        assertArrayEquals(drive.car.pairing.publicKey, drive.paired!!.publicKey)
        assertEquals("main", drive.car.bodies["SETUP /"]!!.dicts("streams").single().string("uuid"))
    }

    @Test
    fun theSameCarAgain() {
        val pairing = Drive().run { car.pairing }
        val again = Drive(SessionCar(pairing), PairedCar(pairing.id, pairing.publicKey), expectedKey = pairing.publicKey)
        assertEquals(List(2) { "POST /pair-verify" } + opening + "events: hidSetInputMode", again.car.asked)
        assertNull(again.paired)
    }

    @Test
    fun aCarThatForgotThePhone() {
        val pairing = Drive().run { car.pairing }
        pairing.phones.clear()
        val again = Drive(SessionCar(pairing), PairedCar(pairing.id, pairing.publicKey))
        assertEquals(LinkStage.RUNNING, again.session.stage); assertEquals("paired", again.heard.first())
    }

    @Test
    fun anotherCarThanOnBluetooth() {
        val drive = Drive(expectedKey = ByteArray(32))
        assertEquals("another car answered than the one on Bluetooth", drive.end!!.why)
        assertNull("nothing of it is kept", drive.paired)
        // Known, but by another key than Bluetooth says: paired anew, not recognized.
        val pairing = Drive().run { car.pairing }
        assertEquals("POST /pair-setup", Drive(SessionCar(pairing), PairedCar("old", ByteArray(32)), pairing.publicKey).car.asked.first())
    }

    @Test
    fun anOldCar() {
        val drive = Drive(isOld = true)
        assertEquals("no pairing", opening + "events: hidSetInputMode", drive.car.asked)
        assertEquals(1, drive.car.bodies["SETUP /setup"]!!.int("et")); assertNull(drive.paired)
        assertEquals(listOf("sound MUSIC 48000 7100"), drive.heardSince { drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk() })
        // One that wants to be paired after all.
        val other = Drive(SessionCar().apply { refusesOnce["SETUP /setup"] = 403 }, isOld = true)
        assertEquals(LinkStage.RUNNING, other.session.stage); assertEquals("SETUP /setup", other.car.asked[0]); assertEquals("POST /pair-setup", other.car.asked[1]); assertTrue(other.paired != null)
        assertNull(other.car.bodies["SETUP /setup"]!!.int("et"))
    }

    @Test
    fun aCarTheKeyOfIsKnown() {
        // Or anyone could take its place by saying that it's old.
        val pairing = Drive().run { car.pairing }
        assertEquals("POST /pair-verify", Drive(SessionCar(pairing), known = PairedCar(pairing.id, pairing.publicKey), isOld = true).car.asked.first())
        assertEquals("POST /pair-setup", Drive(SessionCar(pairing), expectedKey = pairing.publicKey, isOld = true).car.asked.first())
    }

    @Test
    fun aCarThatKnowsItsScreenLater() {
        val drive = Drive(SessionCar().apply { shy = 3 })
        assertEquals(LinkStage.INTRODUCING, drive.session.stage)
        drive.pass(1500)
        assertEquals(LinkStage.RUNNING, drive.session.stage); assertEquals(4, drive.car.asked.count { it == "GET /info" })

        val never = Drive(SessionCar().apply { shy = 99 })
        never.pass(5000)
        assertEquals("the car named no screen", never.end!!.why)
    }

    @Test
    fun whatTheCarRefuses() {
        assertEquals(5, Drive(SessionCar().apply { refuses["POST /pair-setup"] = 403 }).end!!.waitSeconds)
        for (what in opening - "modesChanged" - "GET /info") assertTrue(what, Drive(SessionCar().apply { refuses[what] = 400 }).end!!.why.contains("400"))
    }

    @Test
    fun aSilentCar() {
        for (what in listOf("POST /pair-setup", "SETUP /setup", "modesChanged", "POST /feedback")) {
            val drive = Drive(SessionCar().apply { ignores += what })
            drive.pass(35_000)
            assertEquals("the car didn't answer ${if (what == "modesChanged") "POST /command" else what}", drive.end!!.why)
        }
        // Among its own requests it doesn't have to.
        val drive = Drive(SessionCar().apply { ignores += "events" })
        drive.pass(35_000)
        assertNull(drive.end)
    }

    @Test
    fun aCarThatWantsToBeginOnce() {
        val drive = Drive(habits = SessionHabits(beginsOnce = true, controlsAreOn = true))
        assertEquals(listOf("SETUP /", "SETUP /", "RECORD /"), drive.car.asked.takeLast(3))
        assertEquals(listOf("screen 7110", "running", "sound MUSIC 48000 7100"), drive.heard.takeLast(3))
        // Without sound it begins all the same.
        assertEquals(listOf("no sound MUSIC", "running"), Drive(SessionCar().apply { info = info - "audioFormats" }, habits = SessionHabits(beginsOnce = true)).heard.takeLast(2))
    }

    // ------------------------------------------------------------------ the cluster

    private fun withCluster() = SessionCar().apply { enables = listOf("altScreen", "viewAreas") }

    @Test
    fun theCluster() {
        val drive = Drive(withCluster())
        assertEquals(listOf("car 1280 1 and 400", "screen 7110", "running"), drive.heard.takeLast(3))
        val asked = drive.car.asked.size
        // The main screen first, and the cluster when that has been running for a while.
        drive.pass(1_900); assertEquals(0, drive.car.asked.drop(asked).count { it == "SETUP /" })
        assertEquals(listOf("cluster 7110"), drive.heardSince { drive.pass(200) })
        assertEquals(listOf("SETUP /", "RECORD /"), drive.car.asked.drop(asked).filter { it != "POST /feedback" })
        drive.car.bodies["SETUP /"]!!.dicts("streams").single().let { assertEquals("small", it.string("uuid")); assertEquals(111, it.int("type")) }
        assertTrue(drive.car.streams[110] != drive.car.streams[111])
        assertEquals(listOf("cluster shown true", "cluster shown false", "key frame, cluster"), drive.heardSince {
            drive.says("showUI", mapOf("uuid" to "small", "url" to "maps:/car/instrumentcluster")); drive.says("stopUI", mapOf("uuid" to "small")); drive.says("showUI", mapOf("uuid" to "other"))
            drive.says("forceKeyFrame", mapOf("uuid" to "small"))
        })
    }

    @Test
    fun aCarThatCantTakeIt() {
        val refuses = Drive(withCluster())
        refuses.car.refuses["SETUP /"] = 400
        assertEquals(emptyList<String>(), refuses.heardSince { refuses.pass(20_000) }); assertEquals(LinkStage.RUNNING, refuses.session.stage)
        // One that leaves, or says nothing more, just after it was asked. Later it's for another reason.
        val leaves = Drive(withCluster()); leaves.pass(4_000); leaves.session.lost("gone"); assertTrue(leaves.end!!.overCluster)
        val silent = Drive(withCluster()); silent.car.ignores += "SETUP /"; silent.pass(30_000); assertTrue(silent.end!!.overCluster)
        val later = Drive(withCluster()); later.pass(20_000); later.session.lost("gone"); assertFalse(later.end!!.overCluster)
        val closed = Drive(withCluster()); closed.pass(4_000); closed.session.close(closed.now); closed.talk(); assertFalse(closed.end!!.overCluster)
        // It isn't asked again, and neither are those that begin only once.
        for (habits in listOf(SessionHabits(cluster = false), SessionHabits(beginsOnce = true))) {
            val drive = Drive(withCluster(), habits = habits)
            drive.pass(10_000)
            assertTrue("car 1280 1" in drive.heard); assertNull(drive.car.streams[111])
        }
    }

    // ------------------------------------------------------------------ during the drive

    @Test
    fun theCarHearsFromThePhoneEverySecond() {
        val drive = Drive()
        drive.pass(10_000)
        assertEquals(10, drive.car.asked.count { it == "POST /feedback" })
    }

    @Test
    fun theReversingCamera() {
        val drive = Drive()
        assertEquals(listOf("screen: car"), drive.heardSince { drive.modes(3) })
        // The answer says how it is now, and not only that it was heard.
        val told = PropertyList.decode(drive.car.answers.last().body)!!
        assertEquals(0, told.int("status")); assertEquals(2, told.dict("params")!!.dicts("resources").first().int("entity"))
        assertEquals(listOf("screen: phone", "key frame"), drive.heardSince { drive.modes(4) })
        assertEquals(listOf("key frame"), drive.heardSince { drive.pass(1500) })
    }

    @Test
    fun theCameraAgainBeforeTheSecondKeyFrame() {
        val drive = Drive()
        drive.modes(3); drive.modes(4)
        assertEquals(listOf("screen: car"), drive.heardSince { drive.modes(3); drive.pass(1500) })
    }

    @Test
    fun aTouchGivesTheScreenBack() {
        val drive = Drive()
        fun touch(down: Int) = drive.says("hidSendReport", beside = mapOf("uuid" to 1, "hidReport" to byteArrayOf(down.toByte(), 10, 0, 10, 0)))
        drive.modes(1)
        // One that was on its way.
        assertEquals(listOf("input Touch", "input Touch"), drive.heardSince { touch(1); touch(0) })
        drive.pass(2000)
        assertEquals(listOf("screen: phone", "key frame", "input Touch"), drive.heardSince { touch(1) })
        assertEquals("modesChanged", drive.car.asked.last())
        assertEquals(1, drive.car.bodies["modesChanged"]!!.dict("params")!!.dicts("resources").first().int("entity"))
    }

    @Test
    fun theRadioAndBack() {
        val drive = Drive()
        assertEquals(listOf("sound: car"), drive.heardSince { drive.modes(1, resource = 2) })
        assertEquals(listOf("sound: phone"), drive.heardSince { drive.session.takeSound(drive.now); drive.talk() })
        drive.modes(1)
        assertEquals(listOf("screen: phone", "key frame", "show maps:"), drive.heardSince { drive.says("requestUI", mapOf("url" to "maps:")) })
        drive.session.showCar(drive.now); drive.talk()
        assertEquals("requestUI", drive.car.asked.last())
    }

    @Test
    fun whatElseTheCarAsks() {
        val drive = Drive()
        val before = drive.car.answers.size
        assertEquals(listOf("key frame", "key frame, cluster", "night true", "limited true", "voice"), drive.heardSince {
            drive.says("forceKeyFrame"); drive.says("forceKeyFrame", mapOf("uuid" to "small"))
            drive.says("setNightMode", mapOf("nightMode" to true)); drive.says("setLimitedUI", mapOf("limitedUI" to true))
            for (action in 1..3) drive.says("requestSiri", mapOf("siriAction" to action))
            drive.says("iAPSendMessage", mapOf("data" to ByteArray(3))); drive.says("somethingNew")
        })
        assertEquals("all were answered", 9, drive.car.answers.size - before)
    }

    @Test
    fun soundStreams() {
        val drive = Drive()
        assertEquals(listOf("sound MUSIC 48000 7100"), drive.heardSince { drive.session.openSound(SoundUse.MUSIC, drive.now); drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk() })
        assertEquals(listOf("SETUP /", "RECORD /"), drive.car.asked.takeLast(2))
        assertEquals(listOf("no sound PROMPT"), drive.heardSince { drive.session.openSound(SoundUse.PROMPT, drive.now); drive.talk() })
        assertEquals(listOf("silence MUSIC"), drive.heardSince { drive.session.closeSound(SoundUse.MUSIC, drive.now); drive.session.closeSound(SoundUse.MUSIC, drive.now); drive.talk() })
        assertEquals("TEARDOWN /", drive.car.asked.last())
        drive.car.refuses["SETUP /"] = 400
        assertEquals(listOf("no sound MUSIC"), drive.heardSince { drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk() })
        assertNull(drive.end)
    }

    @Test
    fun theMicrophone() {
        val drive = Drive()
        drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk()
        // Music first makes way, as both are the car's main stream.
        assertEquals(listOf("silence MUSIC", "paused MUSIC", "listening", "sound ASSISTANT 24000 7100"), drive.heardSince { drive.session.openMicrophone(drive.now); drive.session.openMicrophone(drive.now); drive.talk() })
        assertEquals(listOf("modesChanged", "TEARDOWN /", "SETUP /", "RECORD /"), drive.car.asked.takeLast(4))
        val asked = drive.car.bodies["SETUP /"]!!.dicts("streams").single()
        assertEquals("speechRecognition", asked.string("audioType")); assertEquals(true, asked.bool("input")); assertEquals(6000, asked.int("dataPort"))
        assertEquals("music waits", emptyList<String>(), drive.heardSince { drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk() })
        assertEquals(listOf("silence ASSISTANT", "not listening", "sound MUSIC 48000 7100"), drive.heardSince { drive.session.closeMicrophone(drive.now); drive.talk() })
        assertEquals("speechRecognition", drive.car.bodies["TEARDOWN /"]!!.dicts("streams").single().string("audioType"))
    }

    @Test
    fun theMicrophoneClosedBeforeTheCarAnswers() {
        for (habits in listOf(SessionHabits(), SessionHabits(beginsOnce = true))) {
            val drive = Drive(habits = habits)
            val heard = drive.heardSince { drive.session.openMicrophone(drive.now); drive.session.closeMicrophone(drive.now); drive.talk() }
            assertFalse("$heard", "listening" in heard); assertFalse("$heard", heard.any { it.startsWith("sound ASSISTANT") })
            assertEquals(LinkStage.RUNNING, drive.session.stage)
        }
    }

    @Test
    fun aCarThatKeepsItsMicrophone() {
        val drive = Drive()
        drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk()
        drive.car.refuses["SETUP /"] = 400
        val heard = drive.heardSince { drive.session.openMicrophone(drive.now); drive.talk() }
        assertTrue("$heard", "no microphone" in heard); assertFalse("listening" in heard); assertNull(drive.end)
        drive.car.refuses.clear()
        assertEquals(listOf("sound MUSIC 48000 7100"), drive.heardSince { drive.session.openSound(SoundUse.MUSIC, drive.now); drive.talk() })
        // And one without any.
        assertEquals(listOf("no microphone"), Drive(SessionCar().apply { info = info - "audioFormats" }).run { heardSince { session.openMicrophone(now); talk() } })
    }

    @Test
    fun theAccessoryLinkGoesOn() {
        val memory = AccessoryMemory(PhoneAbout("Phone", "en", "id", "02:00:00:00:00:01"), { PhoneTime(0, 0, 0) }, { AccessoryHabits() }, { _, _ -> })
        val car = SessionCar().apply { info = info + ("manufacturer" to "Audi") }
        val radio = FakeCar({ car.asks("iAPSendMessage", mapOf("data" to it)) })
        car.onAccessory = { bytes -> if (bytes.contentEquals(Marker.BYTES)) radio.call() else radio.fromPhone(bytes) }
        val drive = Drive(car, accessory = memory)
        assertEquals(listOf(Messages.START_IDENTIFICATION, Messages.IDENTITY_ACCEPTED), radio.ids.take(2)); assertTrue(Messages.AUTHENTICATED in radio.ids)
        assertTrue("once the screen is set up", car.asked.indexOf("iAPSendMessage") > car.asked.indexOf("SETUP /"))
        val told = car.asked.count { it == "modesChanged" }
        drive.pass(31_000)
        assertEquals("says four times more what it has", told + 4, car.asked.count { it == "modesChanged" })
        assertNull(drive.end)
    }

    // ------------------------------------------------------------------ the end

    @Test
    fun theGoodbyeIsTheLastItSays() {
        val drive = Drive(SessionCar().apply { ignores += "TEARDOWN /" })
        // Just before the next sign of life is due.
        drive.pass(990)
        drive.session.close(drive.now); drive.talk()
        assertEquals("TEARDOWN /", drive.car.asked.last())
        drive.pass(700)
        assertNull("the car has time to answer", drive.end)
        assertEquals("TEARDOWN /", drive.car.asked.last())
        drive.pass(200)
        assertEquals("closed", drive.end!!.why); assertEquals("TEARDOWN /", drive.car.asked.last())
    }

    @Test
    fun thePhoneEndsIt() {
        val drive = Drive()
        drive.session.close(drive.now); drive.talk()
        assertEquals(listOf("modesChanged", "TEARDOWN /"), drive.car.asked.takeLast(2)); assertFalse(drive.end!!.carSaidGoodbye)
        assertEquals(listOf(2, 2), drive.car.bodies["modesChanged"]!!.dict("params")!!.dicts("resources").map { it.int("entity") })

        val silent = Drive(SessionCar())
        silent.car.ignores += "modesChanged"
        silent.session.close(silent.now); silent.pass(1000)
        assertEquals("closed", silent.end!!.why)
    }

    @Test
    fun theCarEndsIt() {
        val drive = Drive()
        drive.car.request("TEARDOWN /"); drive.talk()
        assertTrue(drive.end!!.carSaidGoodbye); assertEquals(200, drive.car.answers.last().status)
        assertEquals(Long.MAX_VALUE, drive.session.tick(drive.now))
    }

    @Test
    fun aBrokenConnection() {
        val drive = Drive()
        drive.session.control(ByteArray(40), 0, 40, drive.now)
        assertEquals(LinkStage.ENDED, drive.session.stage)
        drive.session.lost("twice"); drive.session.openSound(SoundUse.MUSIC, drive.now); drive.session.close(drive.now)
    }
}
