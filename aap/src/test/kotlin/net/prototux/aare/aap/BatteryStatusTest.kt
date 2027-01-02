package net.prototux.aare.aap

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.aap.channels.sendBatteryStatus
import net.prototux.aare.aap.sim.HeadUnitSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Which head units are told the phone's battery level. */
class BatteryStatusTest {
    /** The battery level a head unit of this version gets, null for none. */
    private fun levelShownBy(major: Int, minor: Int): Int? {
        val server = ServerSocket(0)
        val huSocket = Socket("127.0.0.1", server.localPort)
        val phoneSocket = server.accept()
        server.close()
        val running = CountDownLatch(1)
        val hu = HeadUnitSimulator(SocketTransport(huSocket), protocolMajor = major, protocolMinor = minor)
        val id = SelfSignedCertificate.generate("phone")
        val phone = AapSession(
            SocketTransport(phoneSocket),
            PhoneIdentity(id.certificate, id.keyPair.private),
            PhoneDescription(deviceName = "Test phone", label = "AARE"),
            callbacks = object : AapSession.Callbacks {
                override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse) = emptyList<ServiceChannel>()
                override fun onRunning(session: AapSession) = running.countDown()
                override fun onClosed(session: AapSession, reason: String, error: Throwable?) {}
            },
        )
        try {
            phone.start()
            hu.start()
            assertTrue("session should run", running.await(10, TimeUnit.SECONDS))
            phone.sendBatteryStatus(levelPercent = 80, critical = false)
            // Sent in order: once the goodbye is there, the battery level would be too.
            phone.stop()
            assertTrue(hu.byeBye.await(5, TimeUnit.SECONDS))
            return hu.batteryLevels.poll()
        } finally {
            phone.stop()
            hu.stop()
        }
    }

    @Test
    fun anOlderHeadUnitIsNotSentAMessageItRefuses() {
        assertNull(levelShownBy(1, 1))
        assertNull(levelShownBy(1, 3))
    }

    @Test
    fun theOthersGetTheLevel() {
        assertEquals(80, levelShownBy(1, 4))
        assertEquals(80, levelShownBy(4, 2))
    }
}
