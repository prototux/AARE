package net.prototux.aare.aap

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import net.prototux.aare.aap.cert.SelfSignedCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** How long a session waits for a head unit that hasn't said anything yet. */
class VersionRequestTimeoutTest {
    private val closed = CountDownLatch(1)
    @Volatile private var closeReason: String? = null

    /** Runs [check] on a started session and the head unit's end of its link, which stays silent. */
    private fun withSilentHeadUnit(timeoutMs: Long, check: (AapSession, Socket) -> Unit) {
        val server = ServerSocket(0)
        val huSocket = Socket("127.0.0.1", server.localPort)
        val phoneSocket = server.accept()
        server.close()
        val id = SelfSignedCertificate.generate("phone")
        val phone = AapSession(
            SocketTransport(phoneSocket),
            PhoneIdentity(id.certificate, id.keyPair.private),
            PhoneDescription(deviceName = "Test phone", label = "AARE"),
            callbacks = object : AapSession.Callbacks {
                override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse) = emptyList<ServiceChannel>()
                override fun onClosed(session: AapSession, reason: String, error: Throwable?) {
                    closeReason = reason
                    closed.countDown()
                }
            },
            options = SessionOptions(versionRequestTimeoutMs = timeoutMs),
        )
        try {
            phone.start()
            check(phone, huSocket)
        } finally {
            phone.stop()
            huSocket.close()
        }
    }

    @Test
    fun aSilentHeadUnitIsGivenUpAfterTheTimeout() = withSilentHeadUnit(timeoutMs = 200) { phone, _ ->
        assertTrue("session should end", closed.await(5, TimeUnit.SECONDS))
        assertEquals("no version request from head unit", closeReason)
        assertEquals(AapSession.State.VERSION, phone.closedDuring)
    }

    /** An unplugged cable: the long wait for a slow head unit must not outlive the link. */
    @Test
    fun aLinkThatGoesAwayEndsTheWaitAtOnce() =
        withSilentHeadUnit(SessionOptions.USB_VERSION_REQUEST_TIMEOUT_MS) { phone, headUnit ->
            headUnit.close()
            assertTrue("session should end", closed.await(5, TimeUnit.SECONDS))
            assertEquals(AapSession.State.VERSION, phone.closedDuring)
        }
}
