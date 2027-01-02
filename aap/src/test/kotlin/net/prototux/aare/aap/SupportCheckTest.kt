package net.prototux.aare.aap

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.ByeByeReasonOuterClass.ByeByeReason
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.aap.sim.HeadUnitSimulator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A head unit that only checks whether the phone can project, and connects for real later (#274). */
class SupportCheckTest {
    private val links = mutableListOf<Link>()

    @After
    fun tearDown() = links.forEach { it.phone.stop(); it.hu.stop() }

    /** A phone and a head unit on one link. */
    private inner class Link(options: SessionOptions, configure: HeadUnitSimulator.() -> Unit) : AapSession.Callbacks {
        val checked = CountDownLatch(1)
        val running = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val discoveries = AtomicInteger()
        val notes = CopyOnWriteArrayList<String>()
        @Volatile var closeReason: String? = null
        @Volatile var closeError: Throwable? = null
        val hu: HeadUnitSimulator
        val phone: AapSession

        init {
            val server = ServerSocket(0)
            hu = HeadUnitSimulator(SocketTransport(Socket("127.0.0.1", server.localPort))).apply(configure)
            val id = SelfSignedCertificate.generate("phone")
            phone = AapSession(SocketTransport(server.accept()), PhoneIdentity(id.certificate, id.keyPair.private),
                PhoneDescription(deviceName = "Test phone", label = "AARE"), callbacks = this, options = options)
            server.close()
            links += this
        }

        fun start() = apply { phone.start(); hu.start() }

        override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse): List<ServiceChannel> {
            discoveries.incrementAndGet()
            return emptyList()
        }
        override fun onSupportCheck(session: AapSession) = checked.countDown()
        override fun onNote(session: AapSession, line: String) { notes += line }
        override fun onRunning(session: AapSession) = running.countDown()
        override fun onClosed(session: AapSession, reason: String, error: Throwable?) {
            closeReason = reason
            closeError = error
            closed.countDown()
        }

        fun assertToldYes() {
            assertTrue("no answer to the check", checked.await(10, TimeUnit.SECONDS))
            assertTrue("no goodbye", hu.byeBye.await(5, TimeUnit.SECONDS))
            assertEquals(ByeByeReason.PROBE_SUPPORTED, hu.byeByeReason)
        }

        fun assertRuns() {
            assertTrue("session should run", running.await(10, TimeUnit.SECONDS))
            assertEquals(AapSession.State.RUNNING, phone.state)
            assertFalse(phone.onlyChecked)
            assertEquals("told of the car once, and not for a check", 1, discoveries.get())
        }

        fun assertEndedInOrder() {
            assertTrue("session should end", closed.await(5, TimeUnit.SECONDS))
            assertEquals(SupportCheck.ENDED, closeReason)
            assertNull("a check is no failure, or the phone would show one and reconnect", closeError)
            assertTrue(phone.onlyChecked)
            assertEquals("session must not have run", 1L, running.count)
            assertEquals("the app is not told of a car", 0, discoveries.get())
        }
    }

    private val wireless = SessionOptions()
    /** As over USB, but for the limit on the wait for the version request. */
    private val cable = SessionOptions(staysAfterSupportCheck = true, versionRequestTimeoutMs = 300)

    // ------------------------------------------------------------------ the rules

    @Test
    fun onlyTheFieldMakesACheck() {
        val empty = ServiceDiscoveryResponse.newBuilder().setDisplayName("Car")
        assertFalse("no services is not a check", SupportCheck.asked(empty.build()))
        assertFalse(SupportCheck.asked(empty.clone().setProbeForSupport(false).build()))
        assertTrue(SupportCheck.asked(empty.clone().setProbeForSupport(true).build()))
        assertTrue(SupportCheck.asked(empty.clone().setProbeForSupport(true).addChannels(Service.newBuilder().setId(1)).build()))
    }

    @Test
    fun theLogTellsTheFieldTheServicesAndTheSize() {
        val empty = ServiceDiscoveryResponse.newBuilder()
        assertEquals("0 services in 230 bytes, no support check", SupportCheck.describe(empty.build(), 230))
        assertEquals("0 services in 230 bytes, support check: yes", SupportCheck.describe(empty.clone().setProbeForSupport(true).build(), 230))
        assertEquals("1 services in 9 bytes, support check: no",
            SupportCheck.describe(empty.clone().setProbeForSupport(false).addChannels(Service.newBuilder().setId(1)).build(), 9))
    }

    @Test
    fun onlyAVersionRequestInTheClearStartsOver() {
        fun message(id: Int, channel: Int = 0, control: Boolean = false, encrypted: Boolean = false) = AapMessage(channel, control, encrypted, id, ByteArray(4))
        assertTrue(SupportCheck.startsOver(message(ControlMsg.VERSION_REQUEST)))
        assertFalse(SupportCheck.startsOver(message(ControlMsg.VERSION_REQUEST, encrypted = true)))
        assertFalse(SupportCheck.startsOver(message(ControlMsg.VERSION_REQUEST, channel = 1)))
        assertFalse(SupportCheck.startsOver(message(ControlMsg.VERSION_REQUEST, control = true)))
        assertFalse(SupportCheck.startsOver(message(ControlMsg.BYEBYE_RESPONSE)))
    }

    // ------------------------------------------------------------------ a link that ends with the check

    @Test
    fun aCheckIsAnsweredWithItsOwnGoodbyeAndTheNextConnectionRuns() {
        val check = Link(wireless) { supportChecks = 1 }.start()
        check.assertToldYes()
        check.assertEndedInOrder()
        assertTrue("nothing is opened", check.hu.openedChannels.isEmpty())
        assertFalse(check.phone.linkLost)

        Link(wireless) {}.start().assertRuns()
    }

    @Test
    fun aHeadUnitThatDoesNotAnswerTheGoodbyeDoesNotHoldTheLink() {
        val check = Link(wireless) { supportChecks = 1; answerByeBye = false }.start()
        check.assertToldYes()
        check.assertEndedInOrder()
    }

    /** As on main: no services and no field is a session with nothing in it. */
    @Test
    fun anEmptyListWithoutTheFieldStillRuns() {
        val link = Link(wireless) { brokenDiscovery = ServiceDiscoveryResponse.newBuilder().setDisplayName("Car").build().toByteArray() }.start()
        link.assertRuns()
        assertEquals("a goodbye", 1L, link.hu.byeBye.count)
    }

    // ------------------------------------------------------------------ a link that stays

    @Test
    fun theHeadUnitMayConnectForRealOnTheSameLink() {
        val link = Link(cable) { supportChecks = 1; startsOverAfterCheck = true }.start()
        link.assertToldYes()
        link.assertRuns()
        assertEquals("one link all along", 1L, link.closed.count)
        assertEquals("the check, the way back and the real list: ${link.notes}", 3, link.notes.size)
        assertTrue(link.notes[0], link.notes[0].startsWith("discovery: 0 services in ") && link.notes[0].endsWith("support check: yes"))
        assertTrue(link.notes[1], link.notes[1].startsWith("the car connects for real on the link of its check, "))
        assertTrue(link.notes[2], link.notes[2].endsWith("no support check"))
    }

    @Test
    fun itMayCheckTwiceAndNeedsNoAnswerToTheGoodbye() {
        val link = Link(cable) { supportChecks = 2; startsOverAfterCheck = true; answerByeBye = false }.start()
        link.assertToldYes()
        link.assertRuns()
    }

    /** It may take the driver minutes to start the projection: no limit, and no error when the cable goes instead. */
    @Test
    fun theWaitForTheRealConnectionHasNoLimitAndEndsInOrder() {
        val link = Link(cable) { supportChecks = 1 }.start()
        link.assertToldYes()
        assertFalse("the limit for a silent head unit", link.closed.await(1, TimeUnit.SECONDS))
        assertEquals(AapSession.State.VERSION, link.phone.state)
        assertNull("as if it never answered: a new link replaces this one", link.phone.headUnitVersion)

        link.hu.stop()
        link.assertEndedInOrder()
        assertTrue("the app still hears that the link is gone", link.phone.linkLost)
    }

    /** A link made after the one of the check, which the head unit ended. */
    @Test
    fun aNewLinkAfterACheckWaitsWithoutALimitToo() {
        val link = Link(SessionOptions(staysAfterSupportCheck = true, versionRequestTimeoutMs = 200, afterSupportCheck = true)) {}
        link.phone.start()
        assertFalse("the limit for a silent head unit", link.closed.await(700, TimeUnit.MILLISECONDS))
        assertTrue(link.phone.onlyChecked)
        link.hu.start()
        link.assertRuns()
    }
}
