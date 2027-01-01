package net.prototux.aare.headunit

import java.util.Locale

/**
 * How the car takes the sound of one channel, and how much of it a driver would hear: the phone's
 * own log can't tell the second, as it counts what it sends.
 *
 * With [slowRestartMs], a stream that starts sooner than that after the last one ended is taken at
 * a sixth of its speed until it ends, each message acked only once it is taken. That is what a Ford
 * F-150 Lightning (SYNC 4) does: streams 0.2 to 2.4 s after another got 3.9 acks a second where
 * 23.4 were due, for as long as they lasted; 5.7 s after another, all was well.
 */
class SoundIntake(private val name: String, private val slowRestartMs: Long = 0) {
    private var streams = 0
    private var open = false
    private var slow = false
    private var stoppedAt: Long? = null
    /** When the messages taken so far have been played, on a slow stream. */
    private var busyUntil = 0L
    /** The end of each message waiting to be heard, and its length. */
    private val waiting = ArrayDeque<Pair<Long, Double>>()
    private var heardMs = 0.0
    private var reportedAt = 0L

    /** A stream starts, at [now] (ms): a line for the log. */
    @Synchronized
    fun start(now: Long): String {
        val gap = stoppedAt?.let { now - it }
        streams++
        open = true
        slow = gap != null && gap < slowRestartMs
        busyUntil = now
        if (streams == 1) reportedAt = now
        return "sound $name: stream $streams starts" + (gap?.let { String.format(Locale.US, ", %.1f s after the last one", it / 1000.0) } ?: "") +
            if (slow) ": TOO SOON, taken at a sixth of its speed" else ""
    }

    /** A message with [ms] of sound, [loud] or silence, comes at [now]: how long its ack waits. */
    @Synchronized
    fun take(now: Long, ms: Double, loud: Boolean): Long {
        if (!slow) { if (loud) heardMs += ms; return 0 }
        busyUntil = maxOf(busyUntil, now) + (ms * SLOWER).toLong()
        if (loud) waiting += busyUntil to ms
        return busyUntil - now
    }

    /** The stream ends: what still waited is never heard. */
    @Synchronized
    fun stop(now: Long) {
        if (!open) return
        hear(now)
        waiting.clear()
        open = false
        stoppedAt = now
    }

    /** The number of the stream that runs: a late ack for an earlier one is dropped. */
    @get:Synchronized
    val stream: Int get() = streams

    /** How much sound was heard since the last report; null before the first stream. */
    @Synchronized
    fun report(now: Long): String? {
        if (streams == 0 || now <= reportedAt) return null
        hear(now)
        val line = String.format(Locale.US, "sound %s: heard %.1f of %.1f s", name, heardMs / 1000, (now - reportedAt) / 1000.0)
        heardMs = 0.0
        reportedAt = now
        return line
    }

    private fun hear(now: Long) {
        while (waiting.isNotEmpty() && waiting.first().first <= now) heardMs += waiting.removeFirst().second
    }

    companion object {
        const val SLOWER = 6
        const val REPORT_MS = 2_000L

        /** Whether 16-bit [pcm] is more than silence. */
        fun isLoud(pcm: ByteArray, offset: Int, length: Int): Boolean {
            for (i in offset until offset + length - 1 step 8) {
                val sample = ((pcm[i].toInt() and 0xff) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
                if (kotlin.math.abs(sample) > 8) return true
            }
            return false
        }
    }
}
