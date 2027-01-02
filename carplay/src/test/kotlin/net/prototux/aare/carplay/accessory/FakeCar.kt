package net.prototux.aare.carplay.accessory

/** A car's side of the accessory link, as far as the tests need one. Speaks first, like most cars. */
internal class FakeCar(
    private val toPhone: (ByteArray) -> Unit,
    private val certificate: ByteArray = CURVE_CERTIFICATE,
    /** The challenge lengths its chip signs. */
    private val signs: Set<Int> = setOf(32),
    private val wifiAfterAsks: Int = 1,
    private val identity: ControlMessage.Builder.() -> Unit = { string(0, "Radio"); string(1, "R1"); string(2, "Maker") },
) {
    val heard = ArrayList<ControlMessage>()
    val ids get() = heard.map { it.id }
    private val packets = LinkReader()
    private val messages = MessageReader()
    private var seq = 100
    private var taken = 0
    private var up = false
    private var asks = 0

    private fun syn(answer: Int = 0) = LinkPacket(LinkPacket.SYN or answer, seq, taken, 0, LinkTerms(window = 4, sessions = listOf(LinkTerms.Session(1, LinkTerms.CONTROL, 1))).encode()).encode()

    fun call() { up = false; messages.clear(); toPhone(Marker.BYTES); toPhone(syn()) }

    /** How a car says that it lost track: the phone has to call. */
    fun mark() { up = false; messages.clear(); toPhone(Marker.BYTES) }

    fun reset() { up = false; messages.clear(); toPhone(LinkPacket(LinkPacket.RESET, seq, taken).encode()) }

    fun fromPhone(b: ByteArray) {
        for (p in packets.read(b)) {
            if (p !is LinkPacket) continue
            if (p.isSyn) { taken = p.seq; up = true; toPhone(if (p.isAck) LinkPacket(LinkPacket.ACK, seq, taken).encode() else syn(LinkPacket.ACK)); continue }
            if (!up || p.payload.isEmpty()) continue
            taken = p.seq
            toPhone(LinkPacket(LinkPacket.ACK, seq, taken).encode())
            messages.read(p.payload).forEach(::answer)
        }
    }

    fun say(id: Int, fill: ControlMessage.Builder.() -> Unit = {}) {
        seq = (seq + 1) and 0xFF
        toPhone(LinkPacket(LinkPacket.ACK, seq, taken, 1, ControlMessage.of(id, fill).encode()).encode())
    }

    private fun answer(m: ControlMessage) {
        heard += m
        when (m.id) {
            Messages.START_IDENTIFICATION -> say(Messages.IDENTITY, identity)
            Messages.ASK_CERTIFICATE -> say(Messages.CERTIFICATE) { bytes(0, certificate) }
            Messages.CHALLENGE -> m.bytes(0)!!.size.let { if (it in signs) say(Messages.CHALLENGE_ANSWER) { bytes(0, ByteArray(64)) } }
            Messages.ASK_WIFI -> if (++asks >= wifiAfterAsks) say(Messages.WIFI) { string(1, "CAR_5GHz"); string(2, "secret123"); u8(3, 2); u8(4, 36) }
        }
    }

    companion object {
        val CURVE_CERTIFICATE = ByteArray(300) + hex("06 07 2A 86 48 CE 3D 02 01") + ByteArray(300)
        val RSA_CERTIFICATE = ByteArray(300) + hex("06 09 2A 86 48 86 F7 0D 01 01 01") + ByteArray(600)
    }
}
