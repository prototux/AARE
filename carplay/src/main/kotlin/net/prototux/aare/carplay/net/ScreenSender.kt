package net.prototux.aare.carplay.net

import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import net.prototux.aare.carplay.video.H264
import net.prototux.aare.carplay.video.H265
import net.prototux.aare.carplay.video.VideoMessages
import net.prototux.aare.link.Sides

/**
 * Sends the picture of one screen, with a thread of its own, and a sign of life in between: the car
 * ends the session when that stays away.
 *
 * When the car or its Wi-Fi can't keep up, what waits is dropped and the picture starts afresh with a
 * whole one. [width] and [height] are the screen's, of which the car covers [covered] itself.
 */
internal class ScreenSender(
    private val socket: Socket,
    private val messages: VideoMessages,
    private val width: Int,
    private val height: Int,
    /** The car wants to be told how the picture is doing. */
    private val stats: Boolean,
    private val onKeyFrameNeeded: () -> Unit,
    private val onLost: (String) -> Unit,
    private val covered: Sides? = null,
) {
    private class Frame(val units: ByteArray, val madeAt: Long, val whole: Boolean) { val cameAt = System.nanoTime() }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val waiting = ArrayDeque<Frame>()
    private var configuration: ByteArray? = null
    /** With H.265 it goes only where it's needed: that car's own phones don't repeat it either. */
    private var configurationDue = true
    /** Nothing but a whole picture makes sense to the car now. */
    private var needsWhole = true
    private var closed = false

    /** The picture is H.265 and not H.264. To be set before anything is sent. */
    @Volatile var h265 = false
    private val codec get() = if (h265) H265(width, height) else H264

    /** Frames that were dropped to catch up. */
    @Volatile var dropped = 0L
        private set
    @Volatile var sent = 0L
        private set
    /** From a frame handed over to it being on its way. */
    @Volatile var latencyMs = 0L
        private set
    /** Whether the car shows it. While it doesn't it gets a picture a second, a whole one each time. */
    @Volatile var shown = true
        set(on) {
            if (field == on) return
            field = on
            if (on) { lock.withLock { needsWhole = true }; onKeyFrameNeeded() }
        }
    val backlog: Int get() = lock.withLock { waiting.size }

    fun start() = thread(name = "car-screen", isDaemon = true) { run() }.let {}

    /** The encoder's own configuration, as it makes it ahead of the first picture. */
    fun configure(data: ByteArray, offset: Int, length: Int) {
        val record = codec.configuration(data, offset, length) ?: return
        lock.withLock { configuration = record }
    }

    /** The next whole picture is one the car asked for: it may have to start its decoder anew. */
    fun startAnew() = lock.withLock { configurationDue = true }

    /** A picture from the encoder, made at [madeAt] of [System.nanoTime]. [whole]: it needs none before it. Not kept: the buffer is free again. */
    fun send(data: ByteArray, offset: Int, length: Int, madeAt: Long, whole: Boolean) {
        if (!shown && !whole) return
        val units = codec.frame(data, offset, length)
        if (units.isEmpty()) return
        val late = lock.withLock {
            if (closed) return
            if (needsWhole && !whole) { dropped++; return }
            // A whole one makes those before it useless.
            val full = waiting.size >= MOST_WAITING
            if (full) { dropped += waiting.size; waiting.clear() }
            needsWhole = full && !whole
            if (needsWhole) dropped++ else { waiting += Frame(units, madeAt, whole); changed.signal() }
            needsWhole
        }
        if (late) onKeyFrameNeeded()
    }

    /** Ends the thread and the connection. The car takes that for the end of the session. */
    fun close() {
        lock.withLock { closed = true; waiting.clear(); changed.signal() }
        try { socket.close() } catch (_: IOException) {}
    }

    private fun run() {
        try {
            val out = socket.getOutputStream()
            var signAt = System.nanoTime() + SIGN_EVERY
            var framesThen = 0L
            while (true) {
                val frame = lock.withLock {
                    while (!closed && waiting.isEmpty() && System.nanoTime() < signAt) changed.await(signAt - System.nanoTime(), TimeUnit.NANOSECONDS)
                    if (closed) return
                    waiting.removeFirstOrNull()
                }
                if (frame != null) {
                    if (h265) writeH265(out, frame) else {
                        // Some cars forget it while they show something else, and it's small.
                        if (frame.whole) lock.withLock { configuration }?.let { out.write(messages.configuration(it, width, height)) }
                        out.write(messages.frame(frame.units, frame.madeAt))
                    }
                    sent++
                    latencyMs = (System.nanoTime() - frame.cameAt) / 1_000_000
                }
                if (System.nanoTime() >= signAt) {
                    out.write(messages.keepAlive(if (stats) about(sent - framesThen) else null))
                    framesThen = sent
                    signAt = System.nanoTime() + SIGN_EVERY
                    if (!shown) onKeyFrameNeeded()
                }
                out.flush()
            }
        } catch (e: IOException) {
            if (!lock.withLock { closed }) onLost("the picture's connection broke: ${e.message}")
        }
    }

    private fun writeH265(out: OutputStream, frame: Frame) {
        val entry = lock.withLock { configuration?.takeIf { frame.whole && configurationDue }?.also { configurationDue = false } }
        if (entry != null) out.write(messages.configurationH265(entry, width, height, covered, frame.madeAt))
        out.write(messages.frameH265(frame.units, frame.madeAt, opens = entry != null))
    }

    private fun about(frames: Long): Map<String, Any> = mapOf(
        "encoderCurrentFPS" to frames, "sentFramesAvg" to frames, "queuedFramesAvg" to backlog, "txUsageAvg" to 0, "lossAvg" to 0,
    )

    private companion object {
        /** About a tenth of a second: more would be seen as a delay. */
        const val MOST_WAITING = 4
        const val SIGN_EVERY = 1_000_000_000L
    }
}
