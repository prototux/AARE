package net.prototux.aare.service

import kotlinx.coroutines.flow.update
import net.prototux.aare.R
import net.prototux.aare.car.CarSession
import net.prototux.aare.cert.CertificateUpdates
import net.prototux.aare.link.LinkEnd

/**
 * What follows a session's end, in order: whether the head unit server goes on listening, what its
 * certificates mean for the next one, what the phone shows, and whether AARE reconnects by itself
 * or has nothing left to stay for.
 */
internal class AfterSession(
    shared: ServiceShared,
    private val server: HeadUnitServer,
    private val certificates: CertificateRefusals,
    private val reconnects: ReconnectSeries,
    private val usb: UsbConnection,
    private val awake: ServiceWakeLocks,
    private val button: CarConnectButton,
) : ServicePart(shared) {
    fun onEnded(session: CarSession, end: LinkEnd) {
        server.onSessionEnded(end)
        val why = certificates.reason(end)
        val phoneRefused = certificates.onSessionEnded(end)
        log("disconnected: $why")
        state.update { it.copy(connected = false, status = context.getString(R.string.notif_status_not_connected), video = "", lastError = why.takeIf { r -> "stopped" !in r && "ended" !in r },
            // A later attempt that fails otherwise (USB retries every few seconds) keeps the Trust button.
            pendingTrust = end.untrusted ?: it.pendingTrust) }
        notifications.showOngoing(context.getString(R.string.notif_status_not_connected))
        // After a drive is when a phone without the app open learns its certificate is about to expire.
        CertificateUpdates.refresh(context)
        reconnects.onSessionEnded(end, phoneRefused, restart = button.restarts())
        // Not before a reconnect series holds its own: the phone could fall asleep in between.
        awake.releaseSession()
        usb.onSessionEnded(session, untrusted = end.untrusted != null, linkLost = end.linkLost, reconnectingWirelessly = reconnects.running)
        button.onSessionEnded()
    }
}
