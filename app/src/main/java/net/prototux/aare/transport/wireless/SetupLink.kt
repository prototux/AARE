package net.prototux.aare.transport.wireless

import net.prototux.aare.aap.wireless.WirelessBootstrap

/**
 * The link a wireless session was set up over, once the session runs: the car's own connect button
 * asks over it (#537). It closes with the session, unless it was [keep]ed before.
 */
class SetupLink internal constructor(
    private val bootstrap: WirelessBootstrap,
    /** The other kind runs over the car's Wi-Fi, which goes with the session: it can't be kept. */
    private val overBluetooth: Boolean,
    private val closeSocket: () -> Unit,
) {
    /** The car asks the phone to start, with its reason (a WppStartReason, null for none). On the link's thread. */
    @Volatile var onStartRequest: (Int?) -> Unit = {}
    /** The link is gone. On the link's thread. */
    @Volatile var onGone: () -> Unit = {}

    var kept = false
        @Synchronized get
        private set
    var gone = false
        @Synchronized get
        private set

    /** Has the link outlive the session, until [close]. False when it can't, or is gone already. */
    @Synchronized
    fun keep(): Boolean {
        if (gone || !overBluetooth) return false
        bootstrap.sessionOver()
        kept = true
        return true
    }

    /** Tells the car that its request is taken; the link is [gone] right after. */
    fun acceptStart() = bootstrap.acceptStart()

    fun close() {
        bootstrap.close()
        closeSocket()
    }

    /** The exchange on the link is over, however it ended. A session closes its own link's socket; a kept one has none to do it. */
    internal fun ended() {
        val outlived = synchronized(this) { gone = true; kept }
        if (outlived) close()
        onGone()
    }
}
