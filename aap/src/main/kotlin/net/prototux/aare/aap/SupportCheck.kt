package net.prototux.aare.aap

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse

/**
 * A head unit may first want to know only whether the phone can project at all, before it offers that to the driver
 * (#274). It starts a connection like any other, and a field of its service discovery response says that this is all it
 * asks. The answer is a goodbye with a reason made for it, and nothing is opened. The head unit connects again when it
 * wants to project: on a new link, or with a new version request on the same one.
 */
internal object SupportCheck {
    /** Why a session ended that was no more than such a check, or a wait for the connection after one. */
    const val ENDED = "the head unit's support check ended"

    fun asked(response: ServiceDiscoveryResponse): Boolean = response.probeForSupport

    /** Whether [msg], on the link of a check, begins the real connection. That one knows nothing of the check's encryption. */
    fun startsOver(msg: AapMessage): Boolean =
        msg.channel == 0 && !msg.control && !msg.encrypted && msg.id == ControlMsg.VERSION_REQUEST

    /** The log's line about a discovery response: a check looks much like a list of services that came out empty. */
    fun describe(response: ServiceDiscoveryResponse, bytes: Int): String =
        "${response.channelsCount} services in $bytes bytes, " + when {
            !response.hasProbeForSupport() -> "no support check"
            else -> "support check: ${if (response.probeForSupport) "yes" else "no"}"
        }
}
