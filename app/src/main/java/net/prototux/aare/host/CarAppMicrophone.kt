package net.prototux.aare.host

import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.car.app.media.CarAudioCallback
import androidx.car.app.media.OpenMicrophoneRequest
import androidx.car.app.media.OpenMicrophoneResponse
import androidx.car.app.serialization.Bundleable
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/** The car's microphone, as the app listens to it. The app opens it on a binder thread; it can end on any. */
internal class CarAppMicrophone(shared: CarAppShared) : CarAppPart(shared) {
    /** The microphone the app has open, closed by [sessionEnded] so a released app doesn't keep the car's. */
    @Volatile private var mic: MicPipe? = null
    /** Set by [sessionEnded], so a microphone being opened on a binder thread at that moment is closed too. */
    @Volatile private var ended = false

    /** Whether the app has the car's microphone open right now. */
    val listening: Boolean get() = mic != null

    /** A session starts: it may open the microphone (main thread). */
    fun sessionStarted() { ended = false }

    /** The session is over, and so is its recording (main thread). */
    fun sessionEnded() {
        // In this order: [open] sets the microphone first, then looks at this.
        ended = true
        mic?.stop()
    }

    /**
     * IAppHost.openMicrophone is synchronous: we return a pipe whose read end the app reads
     * 16 kHz mono PCM from, and keep the write end fed with the car's microphone. Binder thread.
     */
    fun open(requestBundle: Bundleable): Bundleable? {
        // The car's microphone is the cabin audio: only an app that holds RECORD_AUDIO itself may open it (null = refused, as when no mic is available).
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            log("microphone refused: RECORD_AUDIO not granted")
            return null
        }
        val request = runCatching { requestBundle.get() as OpenMicrophoneRequest }.getOrNull()
        val pipe = ParcelFileDescriptor.createReliablePipe()
        val p = MicPipe(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]))
        val tellApp = { runCatching { request?.carAudioCallbackDelegate?.onStopRecording() }; Unit }
        p.onHostStop = tellApp
        val handle = env.openMicrophone(app, sink = p::write, onStopped = {
            tellApp()
            p.stop()
        })
        if (handle == null) {
            runCatching { pipe[0].close() }; p.stop()
            return null
        }
        mic = p
        p.attach(handle)
        // sessionEnded() ran meanwhile (binder thread): it couldn't see this one.
        if (ended) p.stop()
        val response = OpenMicrophoneResponse.Builder(object : CarAudioCallback {
            override fun onStopRecording() { main.post { p.stop() } }
        }).setCarMicrophoneDescriptor(pipe[0]).build()
        return Bundleable.create(response)
    }

    /** Ends the app's open microphone, if any, and tells the app so (the voice button pressed again). */
    fun stopAndTell() {
        val p = mic ?: return
        p.onHostStop?.invoke()
        p.stop()
    }

    /**
     * One opened microphone: the PCM goes through a bounded queue to a thread of its own that writes the app's
     * pipe. The sink runs on the AAP reader thread, which must never block, and a pipe the app stops reading
     * fills up in about 2 s: when the app falls that far behind, chunks are dropped (whole, so samples stay aligned).
     */
    private inner class MicPipe(private val out: OutputStream) {
        private val queue = ArrayBlockingQueue<ByteArray>(MIC_QUEUE_CHUNKS)
        private val stopped = AtomicBoolean()
        @Volatile private var handle: MicHandle? = null
        /** Tells the app that AARE, not the app, ended the recording (see [stopAndTell]). */
        @Volatile var onHostStop: (() -> Unit)? = null
        private val writer = Thread({
            try {
                while (true) out.write(queue.take())
            } catch (_: InterruptedException) {
            } catch (_: IOException) {
                main.post { stop() } // the app closed its end
            }
        }, "aare-mic-pipe").apply { isDaemon = true; start() }

        /** Any thread, never blocks. The caller may reuse [data]: it is copied. */
        fun write(data: ByteArray, off: Int, len: Int) {
            if (!stopped.get()) queue.offer(data.copyOfRange(off, off + len))
        }

        fun attach(h: MicHandle) {
            handle = h
            if (!stopped.get()) return
            // Stopped before the runtime answered: [stop] had no handle yet, and this wasn't the open one.
            h.close()
            if (mic === this) mic = null
        }

        /** Idempotent, any thread: the app, the router (another listener took over) or [sessionEnded]. */
        fun stop() {
            if (!stopped.compareAndSet(false, true)) return
            if (mic === this) mic = null
            handle?.close()
            writer.interrupt()
            runCatching { out.close() }
        }
    }

    private companion object {
        /** Microphone chunks queued for an app that reads slowly: about a second of 20 ms chunks. */
        const val MIC_QUEUE_CHUNKS = 50
    }
}
