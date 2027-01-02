package net.prototux.aare.carplay.session

import net.prototux.aare.carplay.accessory.AccessoryHabits
import net.prototux.aare.carplay.accessory.FakeCar
import net.prototux.aare.carplay.accessory.Marker
import net.prototux.aare.carplay.accessory.Messages
import net.prototux.aare.carplay.accessory.PhoneAbout
import net.prototux.aare.carplay.accessory.PhoneNews
import net.prototux.aare.carplay.accessory.PhoneTime
import net.prototux.aare.link.Track
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessoryInsideTest {
    private var known = AccessoryHabits()
    private var ready = 0
    private val news = PhoneNews()

    private inner class Drive(start: AccessoryStart, signs: Set<Int> = setOf(32)) {
        var now = 0L
        val toCar = ArrayDeque<ByteArray>()
        val toPhone = ArrayDeque<ByteArray>()
        val car = FakeCar({ toPhone += it }, signs = signs)
        val link = AccessoryInside(memory(), start, { ready++ }, {}, { toCar += it }).also { it.open(now) }

        fun talk() {
            while (true) toCar.removeFirstOrNull()?.let(car::fromPhone) ?: toPhone.removeFirstOrNull()?.let { link.receive(it, now) } ?: return
        }
        fun pass(ms: Long) { val until = now + ms; while (now < until) { now = minOf(until, maxOf(now + 1, link.tick(now))); link.tick(now); talk() } }
    }

    private fun memory() = AccessoryMemory(PhoneAbout("Phone", "en", "id", "02:00:00:00:00:01"), { PhoneTime(0, 0, 0) }, { known }, { _, habits -> known = habits }, news)

    private val introduction = listOf(Messages.START_IDENTIFICATION, Messages.IDENTITY_ACCEPTED, Messages.ASK_CERTIFICATE, Messages.CHALLENGE, Messages.AUTHENTICATED)

    @Test
    fun theCarGoesOn() {
        val drive = Drive(AccessoryStart.CAR)
        drive.link.screenIsSetUp(0); drive.pass(60_000)
        assertEquals("the phone says nothing by itself", 0, drive.car.heard.size)
        drive.car.call(); drive.talk(); drive.pass(20_000)
        assertEquals(introduction, drive.car.ids.take(5)); assertEquals(1, ready)
        assertTrue(Messages.DEVICE_NAME in drive.car.ids)
        // What was settled over Bluetooth isn't asked again.
        assertFalse(Messages.ASK_WIFI in drive.car.ids); assertFalse(Messages.AVAILABILITY in drive.car.ids)
    }

    @Test
    fun thePhoneBegins() {
        for ((start, after) in listOf(AccessoryStart.PHONE to 0L, AccessoryStart.PHONE_LATER to 2000L)) {
            val drive = Drive(start)
            drive.pass(5000); assertTrue("not before the screen", drive.toCar.isEmpty())
            drive.link.screenIsSetUp(drive.now)
            if (after > 0) { drive.now += after - 1; drive.link.tick(drive.now); assertTrue(drive.toCar.isEmpty()); drive.now++; drive.link.tick(drive.now) }
            assertArrayEquals(Marker.BYTES, drive.toCar.single())
            // It's the car that goes on, once.
            drive.car.call(); drive.talk()
            assertEquals(introduction, drive.car.ids.take(5))
        }
    }

    @Test
    fun theCarWasFirst() {
        val drive = Drive(AccessoryStart.PHONE_LATER)
        drive.link.screenIsSetUp(0)
        drive.car.call(); drive.talk(); drive.pass(10_000)
        assertEquals("said once", 1, drive.car.ids.count { it == Messages.START_IDENTIFICATION }); assertEquals(1, ready)
    }

    @Test
    fun aCarThatTakesOnlyAnswers() {
        val drive = Drive(AccessoryStart.CAR_ONLY)
        drive.link.screenIsSetUp(0); drive.pass(10_000); assertTrue(drive.toCar.isEmpty())
        repeat(5) { drive.car.mark(); drive.link.receive(drive.toPhone.removeFirst(), drive.now); assertArrayEquals(Marker.BYTES, drive.toCar.single()); drive.toCar.clear(); drive.now += 1000 }
        drive.car.call(); drive.talk(); drive.pass(60_000)
        assertEquals(0, drive.car.heard.size); assertEquals(0, ready)
    }

    @Test
    fun anotherChallengeThanOverBluetooth() {
        known = AccessoryHabits(challengeLength = 32)
        val first = Drive(AccessoryStart.CAR, signs = setOf(20))
        first.car.call(); first.talk(); first.pass(3500)
        assertEquals(AccessoryHabits(challengeLength = 32, challengeLengthInside = 20), known); assertEquals(1, ready)
        // At once the next time.
        val next = Drive(AccessoryStart.CAR, signs = setOf(20))
        next.car.call(); next.talk()
        assertEquals(2, ready)
    }

    @Test
    fun theLinkBreaks() {
        val drive = Drive(AccessoryStart.CAR)
        drive.car.call(); drive.talk()
        drive.car.reset(); drive.talk()
        drive.car.call(); drive.talk()
        assertEquals(2, ready)
    }

    @Test
    fun theSongInTheSession() {
        val drive = Drive(AccessoryStart.CAR)
        drive.car.call(); drive.talk()
        drive.car.say(Messages.ASK_SONG) { group(0) { flag(1) } }; drive.talk()
        news.media.track(Track("One", null, null, null, null)); news.media.playback(true, 0, "Player")
        drive.link.tellNews(drive.now); drive.talk()
        assertEquals("One", drive.car.heard.single { it.id == Messages.SONG }.group(0)!!.string(1))
        // Not to one that wants only answers.
        val quiet = Drive(AccessoryStart.CAR_ONLY)
        quiet.car.call(); quiet.talk(); quiet.car.say(Messages.ASK_SONG) { group(0) { flag(1) } }; quiet.talk(); quiet.link.tellNews(0); quiet.talk()
        assertEquals(0, quiet.car.heard.size)
    }

    @Test
    fun knownCars() {
        fun habits(maker: String, receiver: String, name: String = "") = SessionHabits().of(CarInfo.of(Dict(mapOf("manufacturer" to maker, "sourceVersion" to receiver, "name" to name))))
        assertEquals(AccessoryStart.PHONE, habits("AUDI AG", "450.14").accessory)
        assertEquals(AccessoryStart.PHONE_LATER, habits("Volkswagen", "450.14").accessory)
        assertEquals(SessionHabits(accessory = AccessoryStart.CAR_ONLY, controlsAreOn = true), habits("", "475.8"))
        assertTrue(habits("BMW Group", "280.33.8").beginsOnce); assertFalse(habits("BMW Group", "365.10").beginsOnce)
        assertEquals(SessionHabits(), habits("Maker", "320.17", "Gemini")); assertEquals(SessionHabits(), SessionHabits().of(CarInfo.of(Dict(SessionCar.INFO))))
        assertTrue(showsOnlyH265("475.8.2", "", "CFMOTO-AB12CD")); assertTrue(showsOnlyH265("475.8.2", "GUANGZHOU CHUANGRUI"))
        assertFalse("another screen with that receiver shows H.264", showsOnlyH265("475.8.2", "CarLetter", "CarPlay")); assertFalse(showsOnlyH265("320.17", "CFMOTO"))
        assertEquals("what the app knows stays", false, SessionHabits(microphone = false).of(CarInfo.of(Dict(mapOf("manufacturer" to "Audi")))).microphone)
    }
}
