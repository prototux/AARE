package net.prototux.aare.audio

import net.prototux.aare.DiagLog
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Hand-off point between the patched Waze and the car's Android Auto guidance channel.
 *
 * Waze plays its own recorded instructions on the phone. In stock Android Auto the GMS audio
 * policy routes that navigation usage into the AA guidance channel. AARE is a normal app and
 * cannot register such an output, so the patched Waze calls [INavigationPcm] with the same PCM
 * and AARE writes it into the car channel opened by [CarSession].
 */
internal object NavigationPcmBridge {
    /** Shared with the patched Waze; not a secret, just keeps an unrelated app from feeding us. */
    const val TOKEN = "aare-waze-guidance-2026"

    @Volatile private var source: TtsGuidanceSource? = null
    /** Format declared by Waze. Until it binds, the car's own format is the best guess. */
    @Volatile private var feedRate = 0
    @Volatile private var feedChannels = 0
    @Volatile private var loggedFirstChunk = false
    @Volatile private var loggedDropped = false

    @Synchronized
    fun attach(source: TtsGuidanceSource, sampleRate: Int, channelCount: Int) {
        this.source = source
        if (feedRate <= 0 || feedChannels <= 0) {
            feedRate = sampleRate
            feedChannels = channelCount
        }
        loggedFirstChunk = false
        loggedDropped = false
        DiagLog.add("navigation voice: car guidance channel open ($sampleRate Hz, $channelCount ch); waiting for Waze PCM")
    }

    @Synchronized
    fun format(sampleRate: Int, channelCount: Int) {
        feedRate = sampleRate
        feedChannels = channelCount
        loggedFirstChunk = false
    }

    @Synchronized
    fun feed(pcm: ByteArray) {
        val src = source
        if (src == null) {
            if (!loggedDropped && pcm.isNotEmpty()) {
                loggedDropped = true
                DiagLog.add("navigation voice: Waze PCM arrived but the car guidance channel is not open yet (dropped)")
            }
            return
        }
        if (feedRate <= 0 || feedChannels <= 0 || pcm.isEmpty()) return
        val samples = ShortArray(pcm.size / 2)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        if (!loggedFirstChunk) {
            loggedFirstChunk = true
            DiagLog.add("navigation voice: first Waze guidance chunk (${pcm.size} bytes, $feedRate Hz, $feedChannels ch)")
        }
        src.append(samples, feedRate, feedChannels)
    }

    @Synchronized
    fun clear() {
        // Keep Waze's declared format: the service stays bound across car sessions.
        source = null
        loggedFirstChunk = false
    }

    @Synchronized
    fun clear(source: TtsGuidanceSource?) {
        if (source != null && this.source === source) clear()
    }
}
