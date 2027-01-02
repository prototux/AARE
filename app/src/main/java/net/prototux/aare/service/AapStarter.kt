package net.prototux.aare.service

import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.car.AapConnector
import net.prototux.aare.cert.CertificateStore

/** Starts sessions in the protocol that runs over any [Transport]: USB, the car's Wi-Fi or the head unit server. It is the one that shows the car a certificate. */
internal class AapStarter(shared: ServiceShared, private val current: CurrentSession, private val certs: CertificateStore) : ServicePart(shared) {
    /**
     * Closes [transport] when there can't be a session now. The other parameters are [CurrentSession.start]'s, but for
     * [wirelessHandshake]: how the wireless setup went, to start with it next time once this session got somewhere,
     * and [afterSupportCheck]: the car only checked the phone on its last USB link, and may take any time to start on this one.
     */
    fun start(
        transport: Transport, kind: LinkKind, peerKey: String, mirror: Boolean = true,
        wirelessHandshake: WirelessHandshake? = null, lanOneShot: Boolean = false, afterSupportCheck: Boolean = false,
    ) {
        val cert = certs.pick(settings.link.certificateIndex)
        val connector = AapConnector(context, settings, transport, cert.identity, wireless = kind.notUsb, peerKey = peerKey,
            trustOnFirstUse = kind.trustOnFirstUse, echoHeadUnitVersion = wirelessHandshake == WirelessHandshake.ADAPTER, afterSupportCheck = afterSupportCheck)
        // The wireless handshake got this far: start with it next time (Wireless compatibility: Auto).
        val remember: (() -> Unit)? = wirelessHandshake?.let { { settings.link.rememberWirelessHandshake(peerKey, it) } }
        if (!current.start(connector, cert.name, kind, peerKey, mirror, lanOneShot, remember)) transport.close()
    }
}
