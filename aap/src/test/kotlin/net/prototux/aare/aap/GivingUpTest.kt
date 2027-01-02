package net.prototux.aare.aap

import aap_protobuf.service.control.message.ByeByeReasonOuterClass.ByeByeReason
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import com.google.protobuf.InvalidProtocolBufferException
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.aap.sim.HeadUnitSimulator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What a head unit hears when the phone gives up on it while the link still works. */
class GivingUpTest {
    private lateinit var huSocket: Socket
    private lateinit var hu: HeadUnitSimulator
    private lateinit var phone: AapSession
    private val running = CountDownLatch(1)
    private val closed = CountDownLatch(1)
    @Volatile private var closeReason: String? = null
    @Volatile private var closeError: Throwable? = null

    /** A list of services that stops in the middle of its first field. */
    private val unreadable = byteArrayOf(0x0a, 0x7f)

    private fun connect(configure: HeadUnitSimulator.() -> Unit = {}) {
        val server = ServerSocket(0)
        huSocket = Socket("127.0.0.1", server.localPort)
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
                override fun onClosed(session: AapSession, reason: String, error: Throwable?) {
                    closeReason = reason
                    closeError = error
                    closed.countDown()
                }
            },
        )
        phone.start()
        hu.start()
    }

    @After
    fun tearDown() {
        if (::phone.isInitialized) phone.stop()
        if (::hu.isInitialized) hu.stop()
    }

    private fun assertSaidGoodbye() {
        assertTrue("no goodbye", hu.byeBye.await(5, TimeUnit.SECONDS))
        assertEquals(ByeByeReason.USER_SELECTION, hu.byeByeReason)
    }

    @Test
    fun aListOfServicesThatCannotBeReadEndsWithAGoodbyeAndItsOwnReason() {
        connect { brokenDiscovery = unreadable }
        assertSaidGoodbye()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals("bad service discovery response", closeReason)
        assertTrue("$closeError", closeError is InvalidProtocolBufferException)
        assertFalse(phone.linkLost)
    }

    /** Takes the 10 s the phone waits for the answer. */
    @Test
    fun aHeadUnitThatNeverListsItsServicesHearsAGoodbye() {
        connect { brokenDiscovery = ByteArray(0) }
        assertTrue("session should end", closed.await(20, TimeUnit.SECONDS))
        assertSaidGoodbye()
        assertEquals("no service discovery response", closeReason)
        assertTrue("the end stays a failure, or nothing would reconnect", closeError is AapException)
    }

    @Test
    fun aHeadUnitThatDoesNotAnswerTheGoodbyeDoesNotHoldTheSession() {
        connect { brokenDiscovery = unreadable; answerByeBye = false }
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertSaidGoodbye()
        assertEquals("bad service discovery response", closeReason)
    }

    @Test
    fun hangingUpOnTheGoodbyeIsNotTheReason() {
        connect { brokenDiscovery = unreadable; answerByeBye = false }
        assertSaidGoodbye()
        hu.stop()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals("bad service discovery response", closeReason)
    }

    /** The head unit's side of the link stays open for reading, so a goodbye would be seen. */
    @Test
    fun aLinkThatFailedGetsNoGoodbye() {
        connect()
        assertTrue(running.await(10, TimeUnit.SECONDS))
        huSocket.shutdownOutput()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertEquals("read failed", closeReason)
        assertTrue("the phone should hang up", hu.closed.await(5, TimeUnit.SECONDS))
        assertEquals("a goodbye on a failed link", 1L, hu.byeBye.count)
    }
}
