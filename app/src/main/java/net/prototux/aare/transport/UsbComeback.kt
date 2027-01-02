package net.prototux.aare.transport

/**
 * One wait for the head unit of a USB session that ended at [since] (ms, on the clock [look] is asked with).
 *
 * Android goes on listing an accessory, with its permission, for up to 3 s after the link is gone. Opening it then works,
 * but nothing ever comes on it, and unplugging can't end it any more. So while the accessory on the list may be such a
 * [leftover], it is left alone until it has been away or [LEFTOVER_MS] have passed. A head unit that attaches again
 * doesn't wait for this: Android announces it.
 */
internal class UsbComeback(val since: Long, leftover: Boolean) {
    /** What Android lists may still be the accessory of the lost link. */
    var leftover = leftover
        private set

    /** Android took the accessory away: what it lists from now on is a new link. */
    fun unplugged() { leftover = false }

    /** What to do now, as [UsbReattach.next] says once it isn't a leftover. The lost link had the permission: one without it is new. */
    fun look(present: Boolean, permitted: Boolean, now: Long): UsbReattach.Step {
        if (!present || !permitted) unplugged()
        val waited = now - since
        return if (leftover && waited < LEFTOVER_MS) UsbReattach.Step.WAIT else UsbReattach.next(present, permitted, waited)
    }

    companion object {
        /** Longer than Android lists an accessory whose link is gone (3 s). Still there after this, it is worth a try. */
        const val LEFTOVER_MS = 4_000L
        /** A link that fails within this after its announcement came too early. */
        private const val TOO_EARLY_MS = 2_000L

        /**
         * Whether AARE waits for the head unit of a session that ended, to connect again by itself. Not when its certificate
         * was refused ([untrusted]): it would be refused again until the user trusts it. Nor when the car said [goodbye],
         * which can be the driver's doing, unless it is a car to come back to even so ([afterGoodbye]).
         */
        fun wanted(untrusted: Boolean, goodbye: Boolean, afterGoodbye: Boolean): Boolean = !untrusted && (!goodbye || afterGoodbye)

        /**
         * Whether the accessory listed after a session may be a leftover: after a link that failed, not after one that
         * AARE closed. Nor after one that failed as soon as it was announced, before the head unit said anything: that
         * head unit is still starting its USB, and answers on the next try (#330, #476).
         */
        fun mayBeLeftover(linkLost: Boolean, answered: Boolean, sinceAnnouncedMs: Long?): Boolean =
            linkLost && (answered || sinceAnnouncedMs == null || sinceAnnouncedMs > TOO_EARLY_MS)
    }
}
