package net.prototux.aare.audio

import kotlin.math.abs

/**
 * What came from the car's microphone while it was open, for one line in the connection log when it
 * closes. It tells a car that sends nothing, or silence, from sound that gets lost on the phone. Only
 * counts and a level, never the sound. Filled on the car's reader thread.
 */
internal class MicMeter {
    private var open = false
    private var messages = 0
    private var silent = 0
    private var loudest = 0

    /** The microphone was asked for. Asked again while it is open, the count goes on. */
    @Synchronized
    fun start() {
        if (open) return
        open = true
        messages = 0
        silent = 0
        loudest = 0
    }

    /** 16-bit sound from the car. */
    @Synchronized
    fun take(data: ByteArray, offset: Int, length: Int) {
        if (!open) return
        val level = peak(data, offset, length)
        messages++
        if (level <= SILENCE) silent++
        loudest = maxOf(loudest, level)
    }

    /** The line for the log, null if it wasn't open. */
    @Synchronized
    fun stop(): String? {
        if (!open) return null
        open = false
        return "car microphone: closed, $messages messages from the car, $silent of them silent, loudest level $loudest of $FULL"
    }

    /** The car said no. Nothing to tell, unless it sent sound before that. */
    @Synchronized
    fun refused(): String? = stop()?.takeIf { messages > 0 }

    private fun peak(b: ByteArray, offset: Int, length: Int): Int {
        var max = 0
        var i = offset
        while (i + 1 < offset + length) {
            max = maxOf(max, abs((b[i].toInt() and 0xff) or (b[i + 1].toInt() shl 8)))
            i += 2
        }
        return minOf(max, FULL)
    }

    private companion object {
        const val FULL = 32_767
        /** Nothing but noise of the last bits, as for the music ([CarAudioOut.isSilent]). */
        const val SILENCE = 8
    }
}
