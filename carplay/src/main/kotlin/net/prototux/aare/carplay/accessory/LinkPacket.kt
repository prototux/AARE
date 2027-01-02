package net.prototux.aare.carplay.accessory

import java.io.ByteArrayOutputStream

/** What comes over the accessory link: a [Marker], or a [LinkPacket]. */
internal sealed interface LinkInput

/** "Are you there?", and "let's start over" when it comes twice on a working link. */
internal data object Marker : LinkInput {
    val BYTES = byteArrayOf(0xFF.toByte(), 0x55, 0x02, 0x00, 0xEE.toByte(), 0x10)
}

/**
 * One packet: 9 bytes of header, then the payload with a checksum of its own, both left out when
 * there is none. Numbers are big endian. [seq] is this packet's number, [ack] that of the last one
 * taken in order from the other side.
 */
internal class LinkPacket(val control: Int, val seq: Int, val ack: Int, val session: Int = 0, val payload: ByteArray = NONE) : LinkInput {
    val isSyn get() = control and SYN != 0
    val isAck get() = control and ACK != 0
    val isReset get() = control and RESET != 0

    fun encode(): ByteArray {
        val length = HEADER + if (payload.isEmpty()) 0 else payload.size + 1
        val b = ByteArray(length)
        b[0] = 0xFF.toByte(); b[1] = 0x5A
        b[2] = (length ushr 8).toByte(); b[3] = length.toByte()
        b[4] = control.toByte(); b[5] = seq.toByte(); b[6] = ack.toByte(); b[7] = session.toByte()
        b[8] = checksum(b, 0, HEADER - 1)
        if (payload.isNotEmpty()) {
            payload.copyInto(b, HEADER)
            b[length - 1] = checksum(payload, 0, payload.size)
        }
        return b
    }

    override fun toString() = "packet %02x seq %d ack %d session %d, %d bytes".format(control, seq, ack, session, payload.size)

    companion object {
        const val SYN = 0x80
        const val ACK = 0x40
        const val RESET = 0x10
        const val HEADER = 9
        /** What a packet adds to its payload. */
        const val OVERHEAD = HEADER + 1
        val NONE = ByteArray(0)

        /** Makes the bytes' sum, itself included, 0 modulo 256. */
        fun checksum(b: ByteArray, from: Int, count: Int): Byte {
            var sum = 0
            for (i in from until from + count) sum += b[i]
            return (-sum).toByte()
        }
    }
}

/** Finds the markers and packets in the bytes of a connection, which come in pieces of any size. */
internal class LinkReader {
    private var held = ByteArray(0)

    /** Bytes thrown away so far because they were part of nothing, or of a packet with a wrong checksum. */
    var skipped = 0L
        private set

    fun read(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): List<LinkInput> {
        val b = held + bytes.copyOfRange(offset, offset + length)
        val found = ArrayList<LinkInput>()
        var at = 0
        while (at < b.size) {
            val left = b.size - at
            if (b.holds(Marker.BYTES, at)) { found += Marker; at += Marker.BYTES.size; continue }
            if (left < Marker.BYTES.size && b.endsInPartOf(Marker.BYTES, at)) break
            if (b[at] != 0xFF.toByte() || left > 1 && b[at + 1] != 0x5A.toByte()) { at++; skipped++; continue }
            if (left < LinkPacket.HEADER) break
            val total = u16(b, at + 2)
            // A header that isn't one: look for the next start inside it rather than trust its length.
            if (total < LinkPacket.HEADER || LinkPacket.checksum(b, at, LinkPacket.HEADER) != 0.toByte()) { at++; skipped++; continue }
            if (left < total) break
            val size = (total - LinkPacket.OVERHEAD).coerceAtLeast(0)
            // A damaged payload is left unconfirmed: it comes again.
            if (size == 0 || LinkPacket.checksum(b, at + LinkPacket.HEADER, size + 1) == 0.toByte()) {
                val payload = b.copyOfRange(at + LinkPacket.HEADER, at + LinkPacket.HEADER + size)
                found += LinkPacket(u8(b, at + 4), u8(b, at + 5), u8(b, at + 6), u8(b, at + 7), payload)
            } else skipped += total
            at += total
        }
        held = b.copyOfRange(at, b.size)
        return found
    }

    private fun ByteArray.holds(other: ByteArray, at: Int): Boolean = size - at >= other.size && other.indices.all { this[at + it] == other[it] }

    /** All there is from [at] on is how [other] begins. */
    private fun ByteArray.endsInPartOf(other: ByteArray, at: Int): Boolean = (0 until size - at).all { this[at + it] == other[it] }
}

/** How one side wants the link to run. Travels in its SYN. */
internal data class LinkTerms(
    /** Unconfirmed packets its sender may have on the way. */
    val window: Int = 0x7F,
    /** Longest packet it takes, header and checksums included. */
    val maxPacket: Int = 0xFFFF,
    val resendAfterMs: Int = 4000,
    val confirmWithinMs: Int = 500,
    val maxResends: Int = 4,
    val confirmAfter: Int = 3,
    val sessions: List<Session> = OURS,
) {
    data class Session(val id: Int, val kind: Int, val version: Int)

    /** Confirmations travel on data packets only: nothing is ever sent again. */
    val confirmsNothing get() = resendAfterMs == 0 && confirmWithinMs == 0 && maxResends == 0 && confirmAfter == 0

    fun session(kind: Int): Int? = sessions.firstOrNull { it.kind == kind }?.id

    fun encode(): ByteArray = ByteArrayOutputStream().also { o ->
        o.write(VERSION); o.write(window); o.u16(maxPacket); o.u16(resendAfterMs); o.u16(confirmWithinMs); o.write(maxResends); o.write(confirmAfter)
        for (s in sessions) { o.write(s.id); o.write(s.kind); o.write(s.version) }
    }.toByteArray()

    companion object {
        private const val VERSION = 1
        private const val FIXED = 10
        const val CONTROL = 0
        const val FILES = 1
        const val EXTERNAL = 2
        private val OURS = listOf(Session(10, CONTROL, 2), Session(11, EXTERNAL, 1), Session(12, FILES, 2))

        /** Null for something too short to be one. */
        fun decode(b: ByteArray): LinkTerms? {
            if (b.size < FIXED) return null
            return LinkTerms(window = u8(b, 1), maxPacket = u16(b, 2), resendAfterMs = u16(b, 4), confirmWithinMs = u16(b, 6), maxResends = u8(b, 8), confirmAfter = u8(b, 9),
                sessions = (FIXED..b.size - 3 step 3).map { Session(u8(b, it), u8(b, it + 1), u8(b, it + 2)) })
        }
    }
}

internal fun u8(b: ByteArray, at: Int): Int = b[at].toInt() and 0xFF
internal fun u16(b: ByteArray, at: Int): Int = (u8(b, at) shl 8) or u8(b, at + 1)
internal fun ByteArrayOutputStream.u16(v: Int) { write(v ushr 8); write(v) }
