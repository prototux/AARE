package net.prototux.aare.service

import net.prototux.aare.aap.wireless.WppStartReason
import net.prototux.aare.transport.wireless.SetupLink

/**
 * The car's own connect button (#537): the car asks the phone to start over the [SetupLink] of the
 * session. During one whose picture isn't shown, the session ends and is reconnected. After a Disconnect on
 * the phone the link is kept for it while the car is near, until AARE is stopped or something
 * connects. Which requests are taken is [CarStart]'s. Main thread.
 */
internal class CarConnectButton(private val service: Service, private val clock: () -> Long) {
    /** What it needs of the service around it; [CarButtonPart] in the app. */
    interface Service {
        /** The one that runs, or null. */
        val session: Session?
        /** [CarConnectButton.onSessionEnded] follows. */
        fun endSession()
        fun connect(address: String)
        /** A link to [address] is kept: see that it lives, and say when the car's Bluetooth goes. */
        fun keepAlive(address: String, onBluetoothDown: () -> Unit)
        fun letSleep()
        /** Shows that the car's button still works, or no longer does. */
        fun showWaiting(waiting: Boolean)
        /** Nothing is left to wait for: the service may go. */
        fun waitedEnough()
        fun onMain(action: () -> Unit)
        fun note(line: String)
    }

    /** [peerKey]: the car's Bluetooth address, for a wireless one. */
    class Session(val peerKey: String, val ageMs: Long, val pictureShown: Boolean)

    private var link: SetupLink? = null
    private var address = ""
    private var disconnectedAt = 0L
    private var takenAt: Long? = null
    /** A request was taken during the session, which ends for it. */
    private var restarting = false
    /** One was taken after a Disconnect: the car to connect to once its old link is gone. */
    private var next: String? = null

    /** The link of a session that was disconnected on the phone is still there: the service stays for it. */
    val waiting: Boolean get() = link?.kept == true

    /** A session to [address] started, set up over [setup]. */
    fun watch(address: String, setup: SetupLink?) {
        if (setup == null || setup.gone || service.session?.peerKey != address) return
        link = setup
        this.address = address
        restarting = false
        setup.onStartRequest = { reason -> service.onMain { if (link === setup) asked(setup, reason) } }
        setup.onGone = { service.onMain { if (link === setup) onGone() } }
    }

    private fun asked(setup: SetupLink, reason: Int?) {
        val session = service.session
        val sinceTaken = takenAt?.let { clock() - it }
        val refused = when {
            waiting -> CarStart.refusedAfterDisconnect(reason, clock() - disconnectedAt, sinceTaken)
            session != null -> CarStart.refusedInSession(session.ageMs, session.pictureShown, sinceTaken)
            else -> "the session is over"
        }
        val asks = "wireless: the car asks to start (${WppStartReason.name(reason)})"
        if (refused != null) { service.note("$asks, ignored: $refused"); return }
        service.note("$asks: " + if (waiting) "connecting" else "ending the session to connect again")
        takenAt = clock()
        if (waiting) next = address else restarting = true
        setup.acceptStart()
    }

    private fun onGone() {
        val waited = waiting
        drop()
        when {
            restarting -> if (service.session != null) service.endSession()
            service.session != null -> return
            next != null -> connectNext()
            waited -> {
                service.note("wireless: the car is gone, no longer waiting for its connect button")
                service.showWaiting(false)
                service.waitedEnough()
            }
        }
    }

    /** Asked once at a session's end: whether the car wanted it to start again, so that it's reconnected like a dropped link. */
    fun restarts(): Boolean = restarting.also { restarting = false }

    /** After a session, once everything else about its end is settled. */
    fun onSessionEnded() {
        if (next != null) connectNext() else if (waiting) service.showWaiting(true)
    }

    private fun connectNext() {
        val address = next ?: return
        next = null
        service.connect(address)
    }

    /** The user disconnects on the phone, and the session is about to end for it. */
    fun disconnected() {
        restarting = false
        next = null
        disconnectedAt = clock()
        val kept = link?.takeIf { service.session != null && it.keep() } ?: return
        service.keepAlive(address, onBluetoothDown = kept::close)
        service.note("wireless: keeping the Bluetooth link for the car's own connect button")
    }

    /** Nothing waits for the button any more: AARE is stopped, wireless is off, or something connects. */
    fun letGo() {
        restarting = false
        next = null
        val kept = link?.takeIf { it.kept }
        drop()
        if (kept == null) return
        kept.close()
        if (service.session != null) return
        service.showWaiting(false)
        service.waitedEnough()
    }

    private fun drop() {
        link = null
        service.letSleep()
    }
}
