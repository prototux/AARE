package net.prototux.aare.video

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import net.prototux.aare.DiagLog
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Saves the car screen's video, as sent to the car, to an MP4 in AARE's own folder
 * (Android/data/net.prototux.aare/files/Movies, no permission needed), then moves it to
 * [CaptureFolder] when one is picked.
 *
 * All storage lookups, [MediaMuxer] work, and disk I/O run on a dedicated background thread fed by
 * a bounded non-blocking queue: [enqueue] never blocks the video encoder callback, so a slow flash
 * write can drop frames from the recording without delaying or dropping frames to the car.
 */
internal class CarScreenRecorder(context: Context) {
    enum class EnqueueResult { QUEUED, DROPPED, FAILED }

    private val app = context.applicationContext

    private sealed interface Event {
        class Frame(val bytes: ByteArray, val ptsUs: Long, val keyFrame: Boolean, val format: MediaFormat) : Event
        data object Stop : Event
    }

    // Extra slot reserved for Stop so stop() can never be blocked or dropped even when the frame queue is full.
    private val queue = ArrayBlockingQueue<Event>(MAX_QUEUED_FRAMES + 1)
    private val queuedFrames = AtomicInteger(0)
    private val stopped = AtomicBoolean(false)
    private val failed = AtomicBoolean(false)

    // Owned exclusively by the writer thread.
    private var file: File? = null
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var firstUs = -1L
    private var lastWrittenUs = 0L

    private val worker = thread(name = "aare-recording", start = true) { runWriter() }

    /**
     * Queues one encoded access unit for writing; non-blocking.
     * - [EnqueueResult.QUEUED]: accepted for background writing.
     * - [EnqueueResult.FAILED]: permanent failure (unsupported codec, disk full, muxer error).
     * - [EnqueueResult.DROPPED]: transient drop (queue full, format not ready yet, or already stopped).
     */
    fun enqueue(bytes: ByteArray, ptsUs: Long, keyFrame: Boolean, format: MediaFormat?): EnqueueResult {
        if (failed.get()) return EnqueueResult.FAILED
        if (format == null || stopped.get()) return EnqueueResult.DROPPED
        if (queuedFrames.incrementAndGet() > MAX_QUEUED_FRAMES) {
            queuedFrames.decrementAndGet()
            return EnqueueResult.DROPPED
        }
        val accepted = queue.offer(Event.Frame(bytes, ptsUs, keyFrame, format))
        if (!accepted) {
            queuedFrames.decrementAndGet()
            return EnqueueResult.DROPPED
        }
        return EnqueueResult.QUEUED
    }

    /** Finishes and delivers the MP4 asynchronously on the writer thread. Idempotent, non-blocking. */
    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        // Guaranteed room: at most MAX_QUEUED_FRAMES frames occupy the MAX_QUEUED_FRAMES + 1 queue.
        queue.offer(Event.Stop)
    }

    private fun runWriter() {
        try {
            while (true) {
                val ev: Event = queue.take()
                when (ev) {
                    is Event.Frame -> {
                        queuedFrames.decrementAndGet()
                        if (!failed.get()) writeFrame(ev)
                    }
                    Event.Stop -> break
                }
            }
            finish()
        } catch (_: InterruptedException) {
            fail("interrupted")
        } finally {
            queue.clear()
            queuedFrames.set(0)
        }
    }

    private fun begin(format: MediaFormat) {
        if (muxer != null || failed.get()) return
        var m: MediaMuxer? = null
        runCatching {
            val out = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir, captureFileName("mp4"))
            file = out
            out.parentFile?.mkdirs()
            val created = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            m = created // before addTrack/start, so a failure there still releases it
            track = created.addTrack(format)
            created.start()
            muxer = created
            DiagLog.add("car screen recording: ${out.name}")
        }.onFailure {
            // An MP4 can't take every codec the car may ask for (VP9 on older phones, for one).
            m?.let { runCatching { it.release() } }
            fail("couldn't start with ${format.getString(MediaFormat.KEY_MIME)} (${it.message})")
        }
    }

    private fun writeFrame(frame: Event.Frame) {
        if (muxer == null) {
            if (!frame.keyFrame) return
            begin(frame.format)
        }
        val m = muxer ?: return
        if (firstUs < 0) {
            if (!frame.keyFrame) return
            firstUs = frame.ptsUs
            lastWrittenUs = 0L
        }
        val relUs = nextSamplePtsUs(firstUs, lastWrittenUs, frame.ptsUs)
        lastWrittenUs = relUs
        val info = MediaCodec.BufferInfo().apply {
            set(0, frame.bytes.size, relUs, if (frame.keyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        }
        runCatching { m.writeSampleData(track, ByteBuffer.wrap(frame.bytes), info) }
            .onFailure { fail("stopped (${it.message})") }
    }

    private fun finish() {
        val m = muxer ?: return
        muxer = null
        // Stopping writes the MP4's index: without it the file doesn't play, so it isn't kept.
        val finished = runCatching { m.stop() }
        runCatching { m.release() }
        if (finished.isFailure) {
            fail("couldn't be finished (${finished.exceptionOrNull()?.message})")
            return
        }
        if (failed.get()) return
        val out = file ?: return
        val sizeKb = out.length() / 1024
        DiagLog.add("car screen recording saved: ${CaptureFolder.deliver(app, out, "video/mp4")} ($sizeKb KB)")
    }

    private fun fail(why: String) {
        if (failed.getAndSet(true)) return
        DiagLog.add("car screen recording $why")
        muxer?.let { m -> muxer = null; runCatching { m.release() } }
        file?.delete() // empty or unfinished: it wouldn't play
    }

    companion object {
        /** ~1.5-3 s of headroom at 30-60 fps before dropping recording frames on a stalled disk. */
        private const val MAX_QUEUED_FRAMES = 90
    }
}

/** Monotonically non-decreasing relative MP4 sample timestamp (guards against clock-offset jitter). */
internal fun nextSamplePtsUs(firstUs: Long, lastWrittenUs: Long, ptsUs: Long): Long =
    (ptsUs - firstUs).coerceAtLeast(lastWrittenUs)
