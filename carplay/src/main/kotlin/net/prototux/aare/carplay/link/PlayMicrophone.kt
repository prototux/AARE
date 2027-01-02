package net.prototux.aare.carplay.link

import net.prototux.aare.link.CarMic
import net.prototux.aare.link.CarMicListener
import net.prototux.aare.link.SoundFormat

/**
 * The car's microphone, as the app sees it. The car never says that it listens: its sound is the yes.
 * After a no the app uses the phone's own, for the rest of the drive.
 */
internal class PlayMicrophone(override val format: SoundFormat, private val ask: () -> Unit, private val leave: () -> Unit) : CarMic {
    @Volatile override var opened = false
        private set
    @Volatile override var open = false
        private set
    @Volatile private var wanted = false
    /** When it was asked for the first time, until the car's sound came. */
    @Volatile private var askedAt: Long? = null
    @Volatile private var works = false

    /** The session runs. */
    fun ready() { opened = true }

    override fun openMic() {
        wanted = true
        if (!works && askedAt == null) askedAt = System.nanoTime()
        ask()
    }

    override fun closeMic() { wanted = false; open = false; leave() }

    /** What was still on its way after [closeMic] goes nowhere. */
    fun heard(pcm: ByteArray, listener: CarMicListener) {
        if (!wanted) return
        works = true
        if (!open) { open = true; listener.onMicOpened(true) }
        listener.onMicData(pcm, 0, pcm.size, System.nanoTime() / 1000)
    }

    fun refused(listener: CarMicListener) {
        opened = false; open = false
        if (wanted) { wanted = false; listener.onMicOpened(false) }
    }

    /** The session broke just after the car was asked, and it never was heard: that question is the likely reason. */
    val brokeTheSession get() = !works && askedAt?.let { System.nanoTime() - it < SOON } == true

    private companion object { const val SOON = 5_000_000_000L }
}
