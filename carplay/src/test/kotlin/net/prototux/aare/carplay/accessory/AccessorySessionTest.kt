package net.prototux.aare.carplay.accessory

import java.util.TreeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessorySessionTest {
    private var now = 0L
    private val wifis = ArrayList<CarWifi>()
    private val starts = ArrayList<CarStart>()
    private val notes = ArrayList<String>()
    private val learnt = ArrayList<AccessoryHabits>()
    private var ended: String? = null
    private var known = AccessoryHabits()
    private lateinit var car: FakeCar
    /** On their way, by when they arrive: both sides answer at once, and neither may be called from inside its own call. */
    private val onTheWay = TreeMap<Long, ArrayDeque<() -> Unit>>()
    private fun later(what: () -> Unit) { onTheWay.getOrPut(now + 1) { ArrayDeque() } += what }

    private val phone = PhoneAbout("My phone", "en-GB", "0b8f3c9e-1111-2222-3333-444455556666", "AA:BB:CC:00:11:22")
    private val session = AccessorySession(phone, { PhoneTime(1_800_000_000, 120, 60) }, { known }, object : AccessorySession.Listener {
        override fun onIdentity(car: AccessoryIdentity) = Unit
        override fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits) { learnt += habits }
        override fun onWifi(wifi: CarWifi) { wifis += wifi }
        override fun onStart(start: CarStart) { starts += start }
        override fun onEnded(why: String) { ended = why }
        override fun onNote(line: String) { notes += line }
    }, write = { b -> later { car.fromPhone(b) } })

    private fun connect(make: ((ByteArray) -> Unit) -> FakeCar = { FakeCar(it) }) {
        car = make { b -> later { session.receive(b, 0, b.size, now) } }
        session.open(now, patienceMs = 2500)
        car.call()
    }

    private fun pass(ms: Long) {
        val end = now + ms
        while (now < end) {
            now++
            while (onTheWay.isNotEmpty() && onTheWay.firstKey() <= now) onTheWay.pollFirstEntry().value.forEach { it() }
            session.tick(now)
        }
    }

    @Test
    fun fromTheFirstWordToTheCarsWifi() {
        connect(); pass(1000)
        assertEquals(listOf(0x1D00, 0x1D02, 0xAA00, 0xAA02, 0xAA05, 0x4E0D, 0x4E0A, 0x4E09, 0x4E0B, 0x4E0C, 0x4E0E, 0x5702, 0x4300), car.ids)
        val wifi = wifis.single()
        assertEquals("CAR_5GHz", wifi.ssid); assertEquals("secret123", wifi.passphrase); assertEquals(WifiSecurity.WPA2, wifi.security); assertEquals(36, wifi.channel)
        assertFalse("nothing private in the log", notes.any { "secret" in it || "CAR_5" in it || "AA:BB" in it })
        pass(20_000)
        assertEquals("said once", 13, car.heard.size); assertNull(ended)
    }

    @Test
    fun whatThePhoneSaysOfItself() {
        connect(); pass(1000)
        fun told(id: Int) = car.heard.single { it.id == id }
        assertEquals("My phone", told(0x4E09).string(0)); assertEquals("en-GB", told(0x4E0A).string(0))
        assertEquals("00 00 00 00 6B 49 D2 00", told(0x4E0B).bytes(0)!!.hex()); assertEquals(120, told(0x4E0B).u16(1))
        assertEquals("AA:BB:CC:00:11:22", told(0x4E0E).string(0))
        assertEquals(false, told(0x4300).group(0)!!.bool(0))
        assertEquals(true, told(0x4300).group(1)!!.bool(0)); assertEquals("AA:BB:CC:00:11:22", told(0x4300).group(1)!!.string(1))
    }

    @Test
    fun theKeyTellsTheChallenge() {
        connect { FakeCar(it, FakeCar.RSA_CERTIFICATE, signs = setOf(20)) }; pass(1000)
        assertEquals(20, car.heard.single { it.id == 0xAA02 }.bytes(0)!!.size)
        assertEquals(1, wifis.size); assertEquals("nothing to remember", 0, learnt.size)
    }

    @Test
    fun aCertificateThatTellsNothing() {
        connect { FakeCar(it, ByteArray(700), signs = setOf(16)) }; pass(12_000)
        assertEquals(listOf(32, 20, 16), car.heard.filter { it.id == 0xAA02 }.map { it.bytes(0)!!.size })
        assertEquals(listOf(AccessoryHabits(challengeLength = 16)), learnt); assertEquals(1, wifis.size)
    }

    @Test
    fun theLengthThatWorkedComesFirstTheNextTime() {
        known = AccessoryHabits(challengeLength = 20)
        connect { FakeCar(it, ByteArray(700), signs = setOf(20)) }; pass(1000)
        assertEquals(listOf(20), car.heard.filter { it.id == 0xAA02 }.map { it.bytes(0)!!.size })
    }

    @Test
    fun aCarThatMustBeAskedTwice() {
        connect { FakeCar(it, wifiAfterAsks = 2) }; pass(4000)
        assertEquals(2, car.ids.count { it == 0x5702 }); assertEquals(2, car.ids.count { it == 0x4E09 })
        assertEquals("never said twice", 1, car.ids.count { it == 0x4300 }); assertEquals(1, wifis.size)
    }

    @Test
    fun aCarThatNeverAnswersIsNotAskedForEver() {
        connect { FakeCar(it, wifiAfterAsks = 99) }; pass(60_000)
        assertEquals(5, car.ids.count { it == 0x5702 }); assertNull(ended)
    }

    @Test
    fun onlyWhatAStrictCarListed() {
        val takes = listOf(0x1D00, 0x1D02, 0xAA00, 0xAA02, 0xAA05, 0x4E09, 0x4E0E, 0x5001, 0x4155, 0x4158, 0x4300, 0x5702)
        connect { FakeCar(it) { string(0, "Radio"); bytes(7, takes.flatMap { id -> listOf((id ushr 8).toByte(), id.toByte()) }.toByteArray()) } }; pass(1000)
        assertEquals(listOf(0x4E09, 0x4E0E), car.ids.filter { it ushr 8 == 0x4E }); assertEquals(1, wifis.size)
    }

    @Test
    fun aCarThatListsNoWifiIsNotAskedForIt() {
        val many = ByteArray(24) { if (it % 2 == 0) 0x50 else it.toByte() }
        connect { FakeCar(it) { bytes(6, many); bytes(7, many) } }; pass(5000)
        assertEquals(0, car.ids.count { it == 0x5702 }); assertEquals(1, car.ids.count { it == 0x4300 })
    }

    @Test
    fun theStartBringsTheWifiOfACarThatDidNotGiveIt() {
        connect { FakeCar(it, wifiAfterAsks = 99) }; pass(1000)
        car.say(0x4301) {
            group(1) { string(0, "CAR"); string(1, "pass"); u8(2, 0); bytes(3, "192.168.1.1".toByteArray() + ByteArray(6)); string(3, "fe80::1"); u8(4, 3) }
            bytes(2, hex("00 00 1B 58")); string(3, "11:22:33:44:55:66"); string(4, "0A".repeat(32)); string(5, "450.14")
        }
        pass(20_000)
        val start = starts.single()
        assertEquals(listOf("fe80::1", "192.168.1.1"), start.addresses); assertEquals(7000, start.port); assertEquals("450.14", start.version); assertEquals("0A ".repeat(32).trim(), start.publicKey!!.hex())
        assertEquals(WifiSecurity.WPA3_OR_WPA2, wifis.single().security); assertNull(wifis.single().channel)
        assertEquals("no more asking", 1, car.ids.count { it == 0x5702 })
    }

    @Test
    fun aPassphraseIsRightWhenTheCarSaysOpen() {
        fun wifi(security: Int, passphrase: String) = CarWifi.of(ControlMessage.of(0x5703) { string(1, "N"); string(2, passphrase); u8(3, security) })!!.security
        assertEquals(WifiSecurity.WPA2, wifi(0, "pass")); assertEquals(WifiSecurity.OPEN, wifi(0, "")); assertEquals(WifiSecurity.WPA3, wifi(4, "pass"))
        assertNull(CarWifi.of(ControlMessage(0x5703)))
    }

    @Test
    fun startingOverSaysEverythingAgain() {
        connect(); pass(1000)
        val first = car.ids.toList()
        car.heard.clear(); car.call(); pass(1000)
        assertEquals("the car called again", first, car.ids)
        pass(5000)
        car.heard.clear(); car.mark(); pass(500); car.mark(); pass(1000)
        assertEquals("the car lost track", first, car.ids)
    }

    @Test
    fun aPhoneWithoutItsRealAddress() {
        for (a in listOf("02:00:00:00:00:00", "", "aa:bb:cc:dd:ee:ff")) assertThrows(IllegalArgumentException::class.java) { PhoneAbout("p", "en", "id", a) }
        assertTrue(phone.bluetoothAddress.isNotEmpty())
    }
}
