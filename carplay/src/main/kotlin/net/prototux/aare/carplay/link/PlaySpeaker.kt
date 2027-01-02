package net.prototux.aare.carplay.link

import net.prototux.aare.carplay.net.SoundSender
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.SoundFormat
import net.prototux.aare.link.SoundStream

/**
 * One of the car's sound streams, as the app knows any. The music's stays open once it was needed,
 * silent in between, as setting it up takes a car up to seconds. A prompt's is closed after each:
 * the car keeps its own sound low as long as it's open.
 */
internal class PlaySpeaker(private val use: SoundUse, override val format: SoundFormat, private val open: () -> Unit, private val close: () -> Unit) : CarSpeaker {
    override val stream = if (use == SoundUse.PROMPT) SoundStream.GUIDANCE else SoundStream.MEDIA

    @Volatile private var sender: SoundSender? = null
    @Volatile private var playing = false
    /** Asked for and not answered yet, or refused a moment ago: when to ask again, in ns. */
    @Volatile private var askAgainAt: Long? = null
    @Volatile private var closedAt: Long? = null

    override val started get() = playing && sender != null
    override val hasRoom get() = sender?.hasRoom(ROOM_MS * format.sampleRate / 1000 * 2 * format.channels) == true
    override val idleMs get() = closedAt?.let { (System.nanoTime() - it) / 1_000_000 }

    /** Called again and again until it's [started], while the sound waits. */
    override fun startPlayback() {
        if (!playing) sent = 0
        playing = true
        if (sender != null) return
        val now = System.nanoTime()
        if (askAgainAt?.let { now - it < 0 } == true) return
        askAgainAt = now + ASK_AGAIN
        open()
    }

    override fun stopPlayback() {
        if (!playing) return
        playing = false
        closedAt = System.nanoTime()
        if (use == SoundUse.PROMPT) { sender = null; askAgainAt = null; close() }
    }

    override fun sendPcm(buf: ByteArray, offset: Int, length: Int, timestampUs: Long): Boolean {
        val took = sender?.play(buf, offset, length) ?: false.also { dropped++ }
        if (took) sent++
        return took
    }

    /** The car needs it for something else. Asked for again, it opens once that is over. */
    fun paused() { sender = null; askAgainAt = null }

    /** The car opened it. Too late for a prompt that is over: it's closed at once. */
    fun opened(sender: SoundSender) {
        if (use == SoundUse.PROMPT && !playing) return close()
        this.sender = sender
    }

    // ------------------------------------------------------------------ for the connection log: the car confirms nothing

    private var dropped = 0L
    private var sent = 0
    override val ackless get() = true
    override val dropsOverflow get() = false
    override val underflows get() = 0
    override val droppedChunks get() = dropped + (sender?.lost ?: 0)
    override val streamSent get() = sent
    override val streamAcks get() = 0
    override val streamTaken get() = 0
    override val maxUnacked get() = 0
    override val maxAckGapMs get() = 0L

    private companion object {
        /** As long as the app's longest chunk. */
        const val ROOM_MS = 50
        const val ASK_AGAIN = 5_000_000_000L
    }
}
