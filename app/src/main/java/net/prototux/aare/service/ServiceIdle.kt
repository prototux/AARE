package net.prototux.aare.service

/**
 * Whether the service still has something to stay for. One place for the question, so a new reason
 * to stay is added here and every idle check sees it.
 */
internal object ServiceIdle {
    /** What the service is doing at the moment of an idle check. */
    data class Snapshot(
        val hasSession: Boolean = false,
        /** The USB permission dialog is showing. */
        val usbPermissionPending: Boolean = false,
        /** Waiting for the head unit of a dropped USB link to come back. */
        val usbWaiting: Boolean = false,
        /** The head unit server is listening. */
        val serverListening: Boolean = false,
        val wirelessConnecting: Boolean = false,
        /** A wireless reconnect series is running. */
        val reconnecting: Boolean = false,
        /** The screen-capture consent is held: it can't be given again silently. */
        val consentHeld: Boolean = false,
        /** A certificate download is on its way: its result is stored and announced by the service. */
        val certDownloading: Boolean = false,
    )

    fun keepAlive(s: Snapshot): Boolean =
        s.hasSession || s.usbPermissionPending || s.usbWaiting || s.serverListening || s.wirelessConnecting ||
            s.reconnecting || s.consentHeld || s.certDownloading
}
