package net.prototux.aare.carplay.meeting

/**
 * When to connect, once the phone is on the car's network. Cars invite the phone, and many take a
 * connection well only right after they did; some never invite. Some refuse the first one on purpose
 * and invite again later. Called by one thread at a time, with the time in ms.
 */
internal class Meeting(private val listener: Listener) {
    interface Listener {
        /** Connect now. The answer is [connected] or [failed]. */
        fun onConnect(to: Receiver)
        /** The car invites again while connected: it wants a new session in place of this one. */
        fun onNewSession()
        /** The car neither invites nor takes a connection. */
        fun onGaveUp(why: String)
        fun onNote(line: String)
    }

    private enum class State { WAITING, CONNECTING, CONNECTED, OVER }
    private var state = State.WAITING
    private var receiver: Receiver? = null
    private var deviceId: Long? = null
    /** An invitation not followed yet. */
    private var invitedAt: Long? = null
    private var everInvited = false
    private var tries = 0
    /** Connect without an invitation then. */
    private var uninvitedAt: Long? = null
    private var givesUpAt = Long.MAX_VALUE

    /** The phone is on the car's network. */
    fun begin(now: Long) {
        givesUpAt = now + PATIENCE_MS
        if (uninvitedAt != null) uninvitedAt = now + UNINVITED_AFTER_MS
    }

    /** What the car said of itself over Bluetooth, which can be before the phone is on its network or much later. */
    fun told(where: Receiver?, deviceId: Long?, now: Long) {
        if (state == State.OVER) return
        if (deviceId != null) this.deviceId = deviceId
        // Its announcement is newer, if there was one.
        if (receiver != null || where == null) return
        receiver = where
        if (state != State.WAITING) return
        if (invitedAt != null) return follow(now)
        if (tries == 0) uninvitedAt = now + UNINVITED_AFTER_MS
        givesUpAt = now + PATIENCE_MS
    }

    /** A receiver announced itself. */
    fun seen(record: CarRecord, now: Long) {
        if (state == State.OVER) return
        val its = if (deviceId != null && record.deviceId != null) deviceId == record.deviceId else record.isCar != false
        if (!its) return listener.onNote("another receiver on the car's network, left alone")
        // What it says now is newer than what it said over Bluetooth.
        receiver = record.receiver
        deviceId = deviceId ?: record.deviceId
        if (state != State.WAITING) return
        if (invitedAt != null) return follow(now)
        if (tries > 0) return
        val at = if (record.invites) now + UNINVITED_AFTER_RECORD_MS else now
        uninvitedAt = minOf(uninvitedAt ?: at, at)
        tick(now)
    }

    /** [from] is the car's number for itself, null when it left that out. */
    fun invited(from: Long?, now: Long) {
        if (state == State.OVER) return
        if (from != null && deviceId != null && from != deviceId) return listener.onNote("an invitation from something else than the car, left alone")
        everInvited = true
        when (state) {
            State.CONNECTED -> listener.onNewSession()
            State.CONNECTING -> invitedAt = now
            else -> { invitedAt = now; if (receiver == null) listener.onNote("invited, but the car didn't say where to yet") else follow(now) }
        }
    }

    /** The session runs. An invitation that came meanwhile was for this one. */
    fun connected() { if (state == State.CONNECTING) { state = State.CONNECTED; invitedAt = null } }

    /** The connection didn't come to a running session, or a running one ended and there's to be another. */
    fun failed(now: Long) {
        if (state != State.CONNECTING && state != State.CONNECTED) return
        state = State.WAITING
        givesUpAt = now + PATIENCE_MS
        // Invited while the last one was failing.
        if (invitedAt?.let { now - it < FRESH_MS } == true) follow(now) else invitedAt = null
    }

    /** Returns when to call again. */
    fun tick(now: Long): Long {
        if (state != State.WAITING) return Long.MAX_VALUE
        if (uninvitedAt?.let { now >= it } == true) {
            listener.onNote("no invitation, connecting without")
            connect()
            return Long.MAX_VALUE
        }
        if (now >= givesUpAt) {
            state = State.OVER
            listener.onGaveUp(when {
                tries > 0 -> "the car took no connection ($tries tried, ${if (everInvited) "invited" else "never invited"})"
                everInvited -> "the car invited the phone, but didn't say where to"
                else -> "the car didn't show up on its network"
            })
            return Long.MAX_VALUE
        }
        return minOf(uninvitedAt ?: Long.MAX_VALUE, givesUpAt)
    }

    fun close() { state = State.OVER }

    private fun follow(now: Long) {
        listener.onNote("following the car's invitation" + invitedAt?.let { now - it }?.takeIf { it > 0 }?.let { " of $it ms ago" }.orEmpty())
        invitedAt = null
        connect()
    }

    private fun connect() {
        state = State.CONNECTING
        // Only once: after that, a car that doesn't invite doesn't want it.
        uninvitedAt = null
        tries++
        listener.onConnect(receiver!!)
    }

    private companion object {
        const val UNINVITED_AFTER_MS = 4_000L
        const val UNINVITED_AFTER_RECORD_MS = 3_000L
        const val FRESH_MS = 20_000L
        /** Cars that refuse the first connection invite again after about 20 s. */
        const val PATIENCE_MS = 30_000L
    }
}
