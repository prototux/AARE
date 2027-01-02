package net.prototux.aare.service

import java.util.Date
import net.prototux.aare.R
import net.prototux.aare.aap.ProtocolTrace
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.PhoneRefused

/**
 * What follows when a session ended over a certificate: the head unit's, which the user is asked to
 * trust, or the phone's, for which another one is offered next time. A protocol without
 * certificates ends its sessions with neither, and nothing happens here.
 */
internal class CertificateRefusals(
    shared: ServiceShared,
    private val current: CurrentSession,
    private val certs: CertificateStore,
    private val downloads: CertificateDownloads,
    private val replug: ReplugNotice,
) : ServicePart(shared) {
    /** Hang-ups in a row during the TLS handshake while a valid Google-issued certificate was offered. */
    private var hangUps = 0

    /** Why the session ended, for the user. */
    fun reason(end: LinkEnd): String = when {
        // A changed certificate gets the same Trust prompt as a new head unit, saying it changed.
        end.untrusted?.changed == true -> context.getString(R.string.notif_cert_changed_message)
        end.untrusted != null -> context.getString(R.string.notif_cert_untrusted_message)
        // The car judges the certificate's dates by its own clock, which is often wrong.
        end.phoneRefused?.notYetValid == true -> context.getString(R.string.notif_cert_not_yet_valid_message)
        end.phoneRefused?.expired == true -> context.getString(R.string.notif_cert_expired_message)
        else -> end.reason
    }

    /** Asks the user what there is to ask, and picks the phone's next certificate. Whether the head unit turned the phone's down, rather than just hanging up. */
    fun onSessionEnded(end: LinkEnd): Boolean {
        end.untrusted?.let { notifications.askTrust(it) }
        val refusal = end.phoneRefused
        val datesRefused = refusal?.notYetValid == true || refusal?.expired == true
        if (datesRefused) notifications.certificate(context.getString(R.string.notif_cert_dates_title), reason(end), retry = false)
        if (refusal == null) hangUps = 0
        val hangUpOnly = refusal != null && keepAfterHangUp(refusal)
        if (hangUpOnly) {
            log("head unit ${refusal}; offering \"${state.value.certificate}\" again, as every head unit " +
                "accepts a valid Google-issued certificate: this looks like a dropped link, not a refusal")
        } else if (refusal != null) {
            // Offer the next certificate next time: strict head units only accept Google-issued ones.
            hangUps = 0
            settings.link.certificateIndex = settings.link.certificateIndex + 1
            val next = certs.pick(settings.link.certificateIndex).name
            log("head unit ${refusal}; next connection offers \"$next\"")
            // Not when the car refused the dates: its clock is the likelier problem, and that notice says so.
            if (!datesRefused) downloads.offer()
            replugAdvice(current.info?.kind, refusal, sameNext = next == current.info?.certificateName)?.let { replug.show(context.getString(it)) }
        }
        end.untrusted?.let {
            log("head unit ${ProtocolTrace.peer(it.peerKey)} showed certificate SHA-256 ${it.fingerprint}")
            log("the head unit's certificate is signed by ${it.issuer}")
        }
        return refusal != null && !hangUpOnly
    }

    /**
     * Whether to offer the same certificate again after [refusal]: a head unit that only hung up
     * during the TLS handshake while it was offered a valid Google-issued certificate (which every
     * head unit accepts) more likely lost the link, e.g. the cable was replugged at that moment,
     * than refused it. Once only: a second hang-up in a row moves on, so a head unit that does
     * refuse that certificate silently still gets the next one.
     */
    private fun keepAfterHangUp(refusal: PhoneRefused): Boolean {
        if (refusal.explicit) return false
        val offered = certs.entries().firstOrNull { it.name == current.info?.certificateName } ?: return false
        if (!offered.isGoogleIssued || !offered.notAfter.after(Date())) return false
        return hangUps++ == 0
    }
}
