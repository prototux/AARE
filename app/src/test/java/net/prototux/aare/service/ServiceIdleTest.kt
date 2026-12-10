package net.prototux.aare.service

import net.prototux.aare.service.ServiceIdle.Snapshot
import net.prototux.aare.service.ServiceIdle.keepAlive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceIdleTest {
    /** Each condition alone, by name. */
    private val alone = mapOf(
        "hasSession" to Snapshot(hasSession = true),
        "usbPermissionPending" to Snapshot(usbPermissionPending = true),
        "usbWaiting" to Snapshot(usbWaiting = true),
        "serverListening" to Snapshot(serverListening = true),
        "wirelessConnecting" to Snapshot(wirelessConnecting = true),
        "reconnecting" to Snapshot(reconnecting = true),
        "consentHeld" to Snapshot(consentHeld = true),
        "certDownloading" to Snapshot(certDownloading = true),
    )

    /**
     * The service's idle() before there was a predicate, on the same conditions:
     * `session == null && usbPermissionPending == null && usbWait == null && tcpServer == null &&
     * wirelessJob?.isActive != true && reconnectJob?.isActive != true && projection == null`.
     */
    private fun idleBefore(s: Snapshot) = !s.hasSession && !s.usbPermissionPending && !s.usbWaiting && !s.serverListening &&
        !s.wirelessConnecting && !s.reconnecting && !s.consentHeld

    /** Every combination of the conditions the old formula knew. */
    private fun oldCombinations() = (0 until (1 shl 7)).map { bits ->
        fun bit(n: Int) = bits and (1 shl n) != 0
        Snapshot(hasSession = bit(0), usbPermissionPending = bit(1), usbWaiting = bit(2), serverListening = bit(3),
            wirelessConnecting = bit(4), reconnecting = bit(5), consentHeld = bit(6))
    }

    @Test
    fun nothingGoingOnIsIdle() {
        assertFalse(keepAlive(Snapshot()))
    }

    @Test
    fun eachConditionAloneKeepsTheService() {
        // A condition added to the snapshot without a row here would go untested.
        assertEquals(Snapshot::class.java.declaredFields.count { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }, alone.size)
        for ((name, snapshot) in alone) assertTrue(name, keepAlive(snapshot))
    }

    @Test
    fun aCertificateDownloadAloneKeepsTheService() {
        val downloading = Snapshot(certDownloading = true)
        assertTrue(keepAlive(downloading))
        // Before, the service counted as idle and stopped under the download.
        assertTrue(idleBefore(downloading))
    }

    @Test
    fun withoutADownloadIdleIsWhatTheOldFormulaSaid() {
        val all = oldCombinations()
        assertEquals(128, all.toSet().size)
        for (s in all) assertEquals("$s", idleBefore(s), !keepAlive(s))
    }

    @Test
    fun aDownloadKeepsTheServiceWhateverElseGoesOn() {
        for (s in oldCombinations()) assertTrue("$s", keepAlive(s.copy(certDownloading = true)))
    }
}
