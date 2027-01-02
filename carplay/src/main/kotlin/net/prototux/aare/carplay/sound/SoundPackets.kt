package net.prototux.aare.carplay.sound

import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.carplay.session.PhoneClock

/**
 * A sound stream to the car: PCM cut into packets, or one AAC frame in each, encrypted on its own because any
 * can get lost, and once a second a packet that says when a sample was made ([sync]). One thread.
 *
 * Nothing waits here. Packets must leave at the speed they're played: what is sent in a burst stays in
 * the car as a delay until the stream ends.
 */
internal class SoundPackets(private val format: CarFormat, private val box: SealedBox?) {
    private val frame = 2 * format.sound.channels
    private val waiting = ByteArray(format.samples * frame)
    private var filled = 0
    private var packets = 0L
    private var syncs = 0
    /** Samples in packets so far: the time on the stream's own clock. */
    private var sent = 0L
    /** When the sample at [sent] was made, on the phone's clock. */
    private var madeAt = 0L

    /** The packets that [length] bytes more make. Their first sample was made at [nanos]; 16 bits each, low byte first. */
    fun add(pcm: ByteArray, offset: Int, length: Int, nanos: Long): List<ByteArray> {
        val out = ArrayList<ByteArray>(length / waiting.size + 1)
        var at = offset
        val end = offset + length - length % frame
        madeAt = nanos - duration(filled / frame)
        while (at < end) {
            val take = minOf(waiting.size - filled, end - at)
            pcm.copyInto(waiting, filled, at, at + take)
            filled += take; at += take
            // The high byte goes first on the way.
            if (filled == waiting.size) { out += packet(ByteArray(waiting.size) { waiting[it xor 1] }); filled = 0 }
        }
        return out
    }

    /** The packet of an encoded [frame], whose first sample was made at [nanos]. */
    fun add(frame: ByteArray, nanos: Long): ByteArray { madeAt = nanos; return packet(frame) }

    private fun packet(body: ByteArray): ByteArray {
        val head = ByteBuffer.allocate(HEAD).put(VERSION).put(format.stream.toByte()).putShort(packets.toShort()).putInt(sent.toInt()).putInt(0).array()
        val number = packets++
        sent += format.samples
        madeAt += duration(format.samples)
        if (box == null) return head + body
        val nonce = SealedBox.nonce(number)
        return head + box.seal(nonce, body, head.copyOfRange(4, HEAD)) + nonce.copyOfRange(4, nonce.size)
    }

    /** For the stream's second port: once before the sound, which starts [now], and then every second, or some cars stay silent. */
    fun sync(now: Long): ByteArray {
        if (packets == 0L) madeAt = now
        return ByteBuffer.allocate(20)
            .put(if (syncs == 0) FIRST_SYNC else VERSION).put(SYNC).putShort(syncs++.toShort())
            .putInt(sent.toInt()).putLong(PhoneClock.time(madeAt)).putInt(sent.toInt())
            .array()
    }

    private fun duration(samples: Int): Long = samples * 1_000_000_000L / format.sound.sampleRate

    companion object {
        internal const val HEAD = 12
        private const val VERSION = 0x80.toByte()
        private const val FIRST_SYNC = 0x90.toByte()
        private const val SYNC = 0xD4.toByte()

        /** The key of the phone's sound in [stream]. [secret] is what the pairing gave. */
        fun key(secret: ByteArray, stream: Long): SealedBox = SealedBox.of(derive(secret, "DataStream-Salt$stream", "DataStream-Output-Encryption-Key"))
    }
}

/** What the car's microphone sends, in the same packets. One thread. */
internal class MicPackets(private val box: SealedBox?) {
    private var last = -1L

    /** The PCM in [packet], low byte first. Null for one that isn't the car's, or comes after a later one. */
    fun read(packet: ByteArray, length: Int = packet.size): ByteArray? {
        val tail = if (box == null) 0 else SealedBox.TAG + COUNTER
        if (length < SoundPackets.HEAD + tail) return null
        val body = if (box == null) packet.copyOfRange(SoundPackets.HEAD, length) else {
            val number = ByteBuffer.wrap(packet, length - COUNTER, COUNTER).order(ByteOrder.LITTLE_ENDIAN).long
            if (number <= last) return null
            val open = box.open(SealedBox.nonce(number), packet.copyOfRange(SoundPackets.HEAD, length - COUNTER), packet.copyOfRange(4, SoundPackets.HEAD)) ?: return null
            last = number
            open
        }
        return ByteArray(body.size and 1.inv()) { body[it xor 1] }
    }

    companion object {
        private const val COUNTER = 8

        fun key(secret: ByteArray, stream: Long): SealedBox = SealedBox.of(derive(secret, "DataStream-Salt$stream", "DataStream-Input-Encryption-Key"))
    }
}
