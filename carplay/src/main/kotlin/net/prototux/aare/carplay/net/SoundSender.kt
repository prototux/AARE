package net.prototux.aare.carplay.net

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread
import net.prototux.aare.carplay.session.SoundStream
import net.prototux.aare.carplay.sound.SoundEncoder
import net.prototux.aare.link.SoundFormat

/**
 * Plays one sound stream in the car. A thread of its own sends a packet whenever one is due, silence
 * when there's nothing to play. It never catches up after it was held up: what comes in a burst
 * stays in the car as a delay until the stream ends. [encoder] makes one for a compressed stream.
 */
internal class SoundSender(
    private val socket: DatagramSocket,
    private val address: InetAddress,
    val stream: SoundStream,
    private val encoder: (SoundFormat) -> SoundEncoder,
    private val onNoEncoder: (IOException) -> Unit,
) {
    private val format = stream.format.sound
    private val frame = 2 * format.channels
    private val packet = ByteArray(stream.format.samples * frame)
    private val each = stream.format.samples * 1_000_000_000L / format.sampleRate
    /** What waits to be played, as a ring. */
    private val ring = ByteArray(format.sampleRate * MOST_WAITING_MS / 1000 * frame)
    private var first = 0
    private var filled = 0
    @Volatile private var closed = false

    /** Packets the phone couldn't make or send. Those lost in the air nobody tells it about. */
    @Volatile var lost = 0L
        private set

    fun start() = thread(name = "car-sound", isDaemon = true, priority = Thread.MAX_PRIORITY) { run() }.let {}

    /** Whether [length] bytes more can wait. */
    fun hasRoom(length: Int): Boolean = synchronized(ring) { ring.size - filled >= length }

    /** PCM to play after what already waits. False, and none of it is taken, when that is too much already. */
    fun play(pcm: ByteArray, offset: Int, length: Int): Boolean = synchronized(ring) {
        if (closed || ring.size - filled < length) return false
        val at = (first + filled) % ring.size
        val straight = minOf(length, ring.size - at)
        pcm.copyInto(ring, at, offset, offset + straight)
        pcm.copyInto(ring, 0, offset + straight, offset + length)
        filled += length
        true
    }

    fun close() { closed = true; socket.close() }

    private fun run() {
        if (!stream.format.compressed) return play { now -> stream.packets.add(packet, 0, packet.size, now) }
        // Made here, as it takes a while and the connection has other things to do.
        val made = try { encoder(format) } catch (e: IOException) { close(); return onNoEncoder(e) }
        made.use {
            /** Packets the encoder still has: each comes out with the time it went in. */
            var inside = 0
            play { now ->
                try {
                    val frames = it.encode(packet)
                    inside++
                    frames.map { f -> inside--; stream.packets.add(f, now - inside * each) }
                } catch (_: IOException) { lost++; emptyList() }
            }
        }
    }

    /** Until it's closed. [pack]: what to send now, out of [packet]. */
    private fun play(pack: (now: Long) -> List<ByteArray>) {
        var due = System.nanoTime()
        var syncAt = due
        while (!closed) {
            val now = System.nanoTime()
            if (now < due) { LockSupport.parkNanos(due - now); continue }
            if (now >= syncAt) { stream.ports.sync?.let { send(stream.packets.sync(now), it) }; syncAt = now + SYNC_EVERY }
            take()
            pack(now).forEach { send(it, stream.ports.data) }
            due = if (now - due > HELD_UP) now + each else due + each
        }
    }

    /** Fills [packet] with what comes next, and with silence after that. */
    private fun take() = synchronized(ring) {
        val n = minOf(filled, packet.size)
        val straight = minOf(n, ring.size - first)
        ring.copyInto(packet, 0, first, first + straight)
        ring.copyInto(packet, straight, 0, n - straight)
        packet.fill(0, n)
        first = (first + n) % ring.size
        filled -= n
    }

    /** A packet that can't be sent is as good as lost: the sound goes on with the next, and the session's own connections tell when the car is gone. */
    private fun send(bytes: ByteArray, port: Int) {
        try { socket.send(DatagramPacket(bytes, bytes.size, address, port)) } catch (_: IOException) { lost++ }
    }

    private companion object {
        const val MOST_WAITING_MS = 200
        const val SYNC_EVERY = 1_000_000_000L
        const val HELD_UP = 30_000_000L
    }
}
