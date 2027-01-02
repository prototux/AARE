package net.prototux.aare.carplay.accessory

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessoryLinkTest {
    private val written = ArrayList<ByteArray>()
    private val heard = ArrayList<Int>()
    private var ups = 0
    private var down: String? = null
    private var now = 1_000L
    private val link = AccessoryLink(written::add, object : AccessoryLink.Listener {
        override fun onUp() { ups++ }
        override fun onMessage(message: ControlMessage) { heard += message.id }
        override fun onDown(why: String) { down = why }
    }, Random(3))

    /** What the phone wrote since the last look. */
    private fun wrote(): List<LinkInput> = written.flatMap { LinkReader().read(it) }.also { written.clear() }
    private fun packets() = wrote().filterIsInstance<LinkPacket>()
    private fun car(vararg input: LinkInput) = input.forEach { i ->
        val b = if (i is LinkPacket) i.encode() else Marker.BYTES
        link.receive(b, 0, b.size, now)
    }
    private fun pass(ms: Long) { val end = now + ms; while (now < end) { now += 50; link.tick(now) } }

    private val carTerms = LinkTerms(window = 5, maxPacket = 2048, resendAfterMs = 1000, sessions = listOf(LinkTerms.Session(1, LinkTerms.CONTROL, 1)))
    private fun carSyn(seq: Int, control: Int = LinkPacket.SYN, ack: Int = 0, terms: LinkTerms = carTerms) = LinkPacket(control, seq, ack, 0, terms.encode())
    private fun fromCar(seq: Int, ack: Int, id: Int, session: Int = 1) = LinkPacket(LinkPacket.ACK, seq, ack, session, ControlMessage(id).encode())

    /** A link the car opened; returns the number of the phone's last packet. */
    private fun carOpens(terms: LinkTerms = carTerms): Int {
        link.open(now, patienceMs = 2500)
        car(Marker, carSyn(40, terms = terms))
        val answer = packets().single()
        car(LinkPacket(LinkPacket.ACK, 40, answer.seq))
        assertEquals(1, ups)
        return answer.seq
    }

    @Test
    fun theCarSpeaksFirst() {
        link.open(now, patienceMs = 2500)
        assertEquals(emptyList<LinkInput>(), wrote())
        car(Marker)
        assertEquals(listOf(Marker), wrote())
        car(carSyn(40))
        val answer = packets().single()
        assertEquals(LinkPacket.SYN or LinkPacket.ACK, answer.control)
        assertEquals(40, answer.ack)
        assertEquals("its own terms, as it called", carTerms, LinkTerms.decode(answer.payload))
        assertEquals(0, ups)
        car(LinkPacket(LinkPacket.ACK, 40, answer.seq))
        assertEquals(1, ups)
        assertEquals("nothing else to say", emptyList<LinkInput>(), wrote())
    }

    @Test
    fun aSilentCarIsCalled() {
        link.open(now, patienceMs = 2500)
        pass(2400); assertEquals(0, wrote().size)
        pass(150)
        val first = wrote()
        assertTrue(first[0] is Marker); val syn = first[1] as LinkPacket
        assertTrue(syn.isSyn && !syn.isAck)
        pass(1000)
        // The same call again, not a new one.
        val again = wrote(); assertEquals(1, again.count { it is Marker }); assertTrue(again.filterIsInstance<LinkPacket>().let { it.size == 2 && it.all { p -> p.seq == syn.seq } })
        car(carSyn(9, LinkPacket.SYN or LinkPacket.ACK, syn.seq))
        val confirmation = packets().single()
        assertEquals(LinkPacket.ACK, confirmation.control); assertEquals(9, confirmation.ack); assertEquals(syn.seq, confirmation.seq)
        assertEquals(1, ups)
        pass(5000); assertEquals("no more calls", 0, wrote().size)
    }

    @Test
    fun bothCallAtOnce() {
        link.open(now, patienceMs = 0)
        val syn = packets().single()
        car(carSyn(40))
        val answer = packets().single()
        assertNotEquals("a number of its own", syn.seq, answer.seq)
        assertEquals(0x7F, LinkTerms.decode(answer.payload)!!.window)
    }

    @Test
    fun aCarThatOnlySendsMarkersIsCalled() {
        link.open(now, patienceMs = 2500)
        repeat(4) { car(Marker); pass(1000) }
        assertEquals(1, packets().map { it.seq }.distinct().size)
    }

    @Test
    fun theSameCallAgainGetsTheSameAnswer() {
        link.open(now, patienceMs = 2500)
        car(carSyn(40)); val first = packets().single()
        car(carSyn(40)); assertEquals(first.encode().hex(), packets().single().encode().hex())
        car(carSyn(41)); assertNotEquals(first.seq, packets().single().seq)
    }

    @Test
    fun messagesGoBothWays() {
        val last = carOpens()
        link.send(ControlMessage(0x1D00), now)
        val p = packets().single()
        assertEquals((last + 1) and 0xFF, p.seq); assertEquals(40, p.ack)
        assertEquals("the car's number for control messages", 1, p.session)
        car(fromCar(41, p.seq, 0x1D01))
        assertEquals(listOf(0x1D01), heard)
        packets().single().let { assertEquals(41, it.ack); assertEquals(p.seq, it.seq); assertEquals(0, it.payload.size) }
        // Twice: read once, confirmed again. Out of turn, or on another session: not read.
        car(fromCar(41, p.seq, 0x1D01)); assertEquals(41, packets().single().ack)
        car(fromCar(43, p.seq, 0x1D01)); assertEquals(41, packets().single().ack)
        car(fromCar(42, p.seq, 0x1D01, session = 2)); assertEquals(42, packets().single().ack)
        assertEquals(listOf(0x1D01), heard)
    }

    @Test
    fun aLongMessageIsCut() {
        carOpens(carTerms.copy(maxPacket = 128))
        link.send(ControlMessage.of(0xAA02) { bytes(0, ByteArray(300) { 7 }) }, now)
        val parts = packets()
        assertEquals(3, parts.size); assertTrue(parts.all { it.encode().size <= 128 })
        assertEquals(300, MessageReader().let { r -> parts.flatMap { r.read(it.payload) } }.single().bytes(0)!!.size)
    }

    @Test
    fun whatIsNotConfirmedComesAgainAndThenTheLinkIsGone() {
        carOpens()
        link.send(ControlMessage(0x1D00), now); val seq = packets().single().seq
        pass(4500)
        assertEquals(List(4) { seq }, packets().map { it.seq })
        assertEquals(null, down)
        pass(1000)
        assertEquals("the car stopped confirming", down); assertFalse(link.isUp)
    }

    @Test
    fun someMessagesMayStayUnconfirmed() {
        carOpens()
        link.send(ControlMessage(0x4300), now, mayStayUnconfirmed = true)
        pass(10_000)
        assertEquals(null, down); assertTrue(link.isUp)
    }

    @Test
    fun oneConfirmationIsForAllBefore() {
        carOpens()
        repeat(3) { link.send(ControlMessage(0x4E09), now) }
        car(LinkPacket(LinkPacket.ACK, 40, packets().last().seq))
        pass(10_000)
        assertEquals(0, packets().size); assertEquals(null, down)
    }

    @Test
    fun aCarThatConfirmsNothing() {
        carOpens(carTerms.copy(resendAfterMs = 0, confirmWithinMs = 0, maxResends = 0, confirmAfter = 0))
        link.send(ControlMessage(0x1D00), now); val seq = packets().single().seq
        car(fromCar(41, seq, 0x1D01))
        assertEquals("no bare confirmations", 0, packets().size); assertEquals(listOf(0x1D01), heard)
        pass(10_000); assertEquals(null, down)
    }

    @Test
    fun twoMarkersStartOver() {
        carOpens()
        car(Marker); assertEquals(0, wrote().size); assertTrue(link.isUp)
        pass(1000); car(Marker)
        assertFalse(link.isUp)
        val syn = packets().single(); assertTrue(syn.isSyn && !syn.isAck)
        car(carSyn(90, LinkPacket.SYN or LinkPacket.ACK, syn.seq))
        assertEquals(2, ups)
    }

    @Test
    fun twoMarkersFarApartMeanNothing() {
        carOpens()
        car(Marker); pass(5000); car(Marker)
        assertTrue(link.isUp)
    }

    @Test
    fun aReset() {
        carOpens()
        car(LinkPacket(LinkPacket.RESET, 41, 0))
        assertEquals("the car reset the link", down)
        link.send(ControlMessage(0x1D00), now); assertEquals(0, wrote().size)
    }

    /** Long enough for the numbers to start again from 0 several times. */
    @Test
    fun aLongDrive() {
        var last = carOpens(); var car = 40
        repeat(1000) {
            link.send(ControlMessage(0x5001), now); val p = packets().single()
            assertEquals((last + 1) and 0xFF, p.seq); last = p.seq
            car = (car + 1) and 0xFF; car(fromCar(car, last, 0x5000)); packets(); pass(50)
        }
        assertEquals(1000, heard.size); assertEquals(null, down)
    }
}
