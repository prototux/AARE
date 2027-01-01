package net.prototux.aare.host

/**
 * Tells the answers of the session that is running from those of one that ended. A session takes a
 * token when it opens; whatever answers later (a done-callback, a binder's death) checks its token
 * first, since a oneway call's answer can arrive after the session was cleaned up and a new one bound.
 */
internal class ReplyGate {
    class Token internal constructor()

    /** The running session's token; null when none runs. Used on the main thread; volatile as a precaution. */
    @Volatile var current: Token? = null
        private set

    /** Starts a session: tokens given before are stale from here on. */
    fun open(): Token = Token().also { current = it }

    /** Ends the session. Harmless when none is open. */
    fun close() { current = null }

    /** False for a token of an ended session, and for null (taken while no session ran). */
    fun isCurrent(token: Token?): Boolean = token != null && token === current
}
