package net.prototux.aare.aap

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.shared.MessageStatusOuterClass.MessageStatus
import com.google.protobuf.InvalidProtocolBufferException
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.aap.sim.HeadUnitSimulator
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

/** Telling a link that failed from one the phone ended itself: what follows over USB depends on it. */
class LinkLostTest {
    private lateinit var hu: HeadUnitSimulator
    private lateinit var phone: AapSession
    private val running = CountDownLatch(1)
    private val closed = CountDownLatch(1)

    private fun connect(configure: HeadUnitSimulator.() -> Unit = {}) {
        val server = ServerSocket(0)
        val huSocket = Socket("127.0.0.1", server.localPort)
        val phoneSocket = server.accept()
        server.close()
        hu = HeadUnitSimulator(SocketTransport(huSocket)).apply(configure)
        val id = SelfSignedCertificate.generate("phone")
        phone = AapSession(
            SocketTransport(phoneSocket),
            PhoneIdentity(id.certificate, id.keyPair.private),
            PhoneDescription(deviceName = "Test phone", label = "AARE"),
            callbacks = object : AapSession.Callbacks {
                override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse) = emptyList<ServiceChannel>()
                override fun onRunning(session: AapSession) = running.countDown()
                override fun onClosed(session: AapSession, reason: String, error: Throwable?) = closed.countDown()
            },
        )
        phone.start()
        hu.start()
    }

    @After
    fun tearDown() { if (::hu.isInitialized) hu.stop() }

    @Test
    fun aLinkThatGoesAwayIsLost() {
        connect()
        assertTrue(running.await(10, TimeUnit.SECONDS))
        hu.stop()
        assertTrue(closed.await(10, TimeUnit.SECONDS))
        assertTrue(phone.linkLost)
    }

    @Test
    fun aRefusedCertificateLeavesTheLinkUp() {
        connect { authStatus = MessageStatus.STATUS_AUTHENTICATION_FAILURE_VALUE }
        assertTrue(closed.await(10, TimeUnit.SECONDS))
        assertFalse(phone.linkLost)
    }

    @Test
    fun aSessionThePhoneEndsDoesNotLoseItsLink() {
        connect()
        assertTrue(running.await(10, TimeUnit.SECONDS))
        phone.stop()
        assertTrue(closed.await(10, TimeUnit.SECONDS))
        assertFalse(phone.linkLost)
    }

    /** TLS and protobuf errors are I/O errors to Java, but say that the link carried something. */
    @Test
    fun onlyTheLinksOwnErrorsCount() {
        assertTrue(AapSession.isLinkError(IOException("read failed: EIO (I/O error)")))
        assertTrue(AapSession.isLinkError(EOFException()))
        assertFalse(AapSession.isLinkError(SSLHandshakeException("bad_certificate")))
        assertFalse(AapSession.isLinkError(InvalidProtocolBufferException("truncated")))
        assertFalse(AapSession.isLinkError(FramingException("bad frame")))
        assertFalse(AapSession.isLinkError(AapException("TLS closed")))
    }
}
