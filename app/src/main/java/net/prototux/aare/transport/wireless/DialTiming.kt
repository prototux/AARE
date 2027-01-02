package net.prototux.aare.transport.wireless

/**
 * When to dial a car that has just connected over Bluetooth: at once, but for one that didn't take its
 * last first dial. That one's next [DRIVES] first dials wait for its hands-free or music, up to [WAIT_MS].
 * When all of them work, the one after goes out at once again, and whether it fails decides anew.
 */
internal object DialTiming {
    const val WAIT_MS = 5_000L
    const val DRIVES = 3

    /**
     * How many more first dials wait, after one of them. [before]: how many there were. [early]: neither
     * hands-free nor music was up when AARE came to dial; if one was, the dial says nothing about waiting
     * for them. [worked]: null when that isn't known.
     */
    fun drivesToWait(before: Int, early: Boolean, worked: Boolean?): Int = when {
        worked == null || !early -> before
        worked -> maxOf(0, before - 1)
        else -> DRIVES
    }
}
