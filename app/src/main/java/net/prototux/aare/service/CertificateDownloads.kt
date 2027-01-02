package net.prototux.aare.service

import net.prototux.aare.R
import net.prototux.aare.cert.CertificateDownload
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.cert.CertificateUpdates

/** Downloads a Google-issued certificate from a notification, for head units that accept no other, and says how it goes there. */
internal class CertificateDownloads(
    shared: ServiceShared,
    private val current: CurrentSession,
    private val wireless: WirelessConnection,
    private val certs: CertificateStore,
    private val replug: ReplugNotice,
) : ServicePart(shared) {
    /** On their way (main thread only); they keep the service alive until their result is in. */
    private var underWay = 0
    /** The download prompt is shown at most once per service lifetime, until a Google cert arrives. */
    private var offered = false

    val running: Boolean get() = underWay > 0

    /** Offers to fetch a Google-issued certificate if we don't have one yet, so the user needn't open Advanced before connecting. */
    fun offer() {
        if (certs.hasGoogleCertificate() || offered) return
        offered = true
        notifications.certificate(context.getString(R.string.notif_cert_download_title), context.getString(R.string.notif_cert_download_message), retry = true)
    }

    /**
     * Fetches the certificate (the Advanced > Download certificate action, from a notification),
     * adds it to the store and offers it on the next connection, so the user can just reconnect.
     * Runs off the main thread; the notification tracks progress and the result.
     */
    fun start() {
        notifications.certificate(context.getString(R.string.app_name), context.getString(R.string.notif_cert_download_progress), retry = false)
        underWay++
        Thread {
            val result = runCatching {
                certs.importDownloaded(CertificateDownload.fetch())
            }
            main.post {
                underWay--
                if (destroyed) return@post
                // The download was what kept an unconnected service alive (a reconnect started below keeps it on).
                scheduleIdleStop()
                result.onSuccess(::use).onFailure { e ->
                    notifications.certificate(context.getString(R.string.notif_cert_download_title),
                        context.getString(R.string.notif_cert_download_failed, e.message ?: e.toString()), retry = true)
                    log("certificate download failed: ${e.message}")
                }
            }
        }.start()
    }

    private fun use(entry: CertificateStore.Entry) {
        // Offer the downloaded certificate first on the next connection.
        settings.link.certificateIndex = certs.indexOf(entry.name)
        offered = false
        CertificateUpdates.refresh(context)
        val address = wireless.lastAddress
        val asked = address != null && wireless.stillAsked(address)
        if (reconnectsAfterCertificateDownload(current.info?.kind, settings.link.wireless) && address != null && !current.running &&
            mayConnectWirelessly(context, address, asked)) {
            // Wireless can reconnect itself over the still-bonded Bluetooth link.
            notifications.certificate(context.getString(R.string.notif_cert_download_ready_title),
                context.getString(R.string.notif_cert_download_reconnecting), retry = false)
            log("downloaded Android Auto's certificate \"${entry.name}\"; reconnecting wirelessly")
            wireless.connect(address, asked = asked)
        } else {
            // USB (and anything else): the user reconnects, which re-triggers the flow.
            val ready = if (current.info?.kind == LinkKind.USB) R.string.notif_cert_download_ready_replug else R.string.notif_cert_download_ready_message
            notifications.certificate(context.getString(R.string.notif_cert_download_ready_title), context.getString(ready), retry = false)
            // It said to download one first.
            if (state.value.replug != null) replug.show(context.getString(R.string.notif_replug))
            log("downloaded Android Auto's certificate \"${entry.name}\"; reconnect to use it")
        }
    }
}
