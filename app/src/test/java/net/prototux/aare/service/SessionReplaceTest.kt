package net.prototux.aare.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionReplaceTest {
    @Test
    fun aNewUsbLinkReplacesAUsbRetryThatNeverReachedTheCar() {
        assertTrue(replacesSession(newWireless = false, oldWireless = false, oldReachedHeadUnit = false, oldAgeMs = 4_000))
    }

    @Test
    fun aRunningUsbSessionStays() {
        assertFalse(replacesSession(newWireless = false, oldWireless = false, oldReachedHeadUnit = true, oldAgeMs = 4_000))
    }

    @Test
    fun theSecondAnnouncementOfAReturningHeadUnitDoesNotReplaceTheFirst() {
        assertFalse(replacesSession(newWireless = false, oldWireless = false, oldReachedHeadUnit = false, oldAgeMs = 100))
    }

    @Test
    fun wirelessNeverReplacesOrIsReplaced() {
        assertFalse(replacesSession(newWireless = true, oldWireless = false, oldReachedHeadUnit = false, oldAgeMs = 4_000))
        assertFalse(replacesSession(newWireless = false, oldWireless = true, oldReachedHeadUnit = false, oldAgeMs = 4_000))
    }

    /** The `wireless` argument each kind's caller passed to startSession before there was a kind. */
    private val wirelessBefore = mapOf(LinkKind.USB to false, LinkKind.WIRELESS to true, LinkKind.HEAD_UNIT_SERVER to true)

    @Test
    fun everyPairOfKindsAnswersAsTheBooleansDid() {
        assertEquals(LinkKind.values().toSet(), wirelessBefore.keys)
        for (new in LinkKind.values()) for (old in LinkKind.values()) for (reached in listOf(false, true)) for (age in listOf(100L, REPLACE_AFTER_MS, 4_000L)) {
            assertEquals("$new over $old, reached=$reached, age=$age",
                replacesSession(wirelessBefore.getValue(new), wirelessBefore.getValue(old), reached, age),
                replacesSession(new, old, reached, age))
        }
    }

    @Test
    fun onlyUsbOverUsbEverReplaces() {
        for (new in LinkKind.values()) for (old in LinkKind.values()) {
            assertEquals("$new over $old", new == LinkKind.USB && old == LinkKind.USB,
                replacesSession(new, old, oldReachedHeadUnit = false, oldAgeMs = 4_000))
        }
    }

    @Test
    fun beforeAnySessionTheOldLinkCountsAsUsbAsTheUnsetBooleanDid() {
        assertTrue(replacesSession(LinkKind.USB, null, oldReachedHeadUnit = false, oldAgeMs = 4_000))
    }

    @Test
    fun aCertificateDownloadReconnectsOnlyAfterAWirelessSessionWithWirelessOn() {
        assertTrue(reconnectsAfterCertificateDownload(LinkKind.WIRELESS, wirelessOn = true))
        assertFalse(reconnectsAfterCertificateDownload(LinkKind.WIRELESS, wirelessOn = false))
        assertFalse(reconnectsAfterCertificateDownload(LinkKind.USB, wirelessOn = true))
        assertFalse(reconnectsAfterCertificateDownload(null, wirelessOn = true))
    }

    @Test
    fun theHeadUnitServerIsNeverAWirelessReconnectCandidate() {
        for (wirelessOn in listOf(false, true)) assertFalse(reconnectsAfterCertificateDownload(LinkKind.HEAD_UNIT_SERVER, wirelessOn))
        // Its Bluetooth is not watched either, which is what starts the reconnect after a dropped link.
        assertFalse(LinkKind.HEAD_UNIT_SERVER.watchesBluetooth("tcp") { false })
    }
}
