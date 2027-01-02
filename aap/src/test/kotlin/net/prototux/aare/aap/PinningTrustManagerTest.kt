package net.prototux.aare.aap

import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import net.prototux.aare.aap.cert.SelfSignedCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which head unit certificates get through the TLS handshake. */
class PinningTrustManagerTest {
    private val car = SelfSignedCertificate.generate("car").certificate
    private val other = SelfSignedCertificate.generate("other").certificate

    /** Knows [trusted] for every key, but lists it under none of those asked for. */
    private class KnowsItElsewhere(private val trusted: String) : PinStore {
        val added = mutableListOf<String>()
        override fun get(peerKey: String) = emptySet<String>()
        override fun trusts(peerKey: String, sha256: String) = sha256 == trusted
        override fun add(peerKey: String, sha256: String) { added += sha256 }
    }

    private fun PinningTrustManager.accepts(certificate: X509Certificate): Boolean = try {
        checkClientTrusted(arrayOf(certificate), "RSA")
        true
    } catch (_: CertificateException) {
        false
    }

    @Test fun aCertificateTheStoreTrustsByAnotherKeyGetsThrough() {
        val pins = KnowsItElsewhere(fingerprint(car))
        val manager = PinningTrustManager("usb:new", pins, trustOnFirstUse = false)
        assertTrue(manager.accepts(car))
        manager.commit()
        assertNull(manager.refusal)
        assertEquals("nothing new to trust", emptyList<String>(), pins.added)
    }

    @Test fun anotherCertificateIsRefusedThen() {
        val manager = PinningTrustManager("usb:new", KnowsItElsewhere(fingerprint(car)), trustOnFirstUse = false)
        assertFalse(manager.accepts(other))
        assertTrue(manager.refused)
        assertEquals(fingerprint(other), manager.refusal?.fingerprint)
        assertEquals("a new one, nothing was trusted for this key", false, manager.refusal?.changed)
    }

    /** The name on a self-signed certificate is the head unit's own, and stays out of the log. */
    @Test fun aSelfSignedCertificateIsSaidToBeSignedByItself() {
        val manager = PinningTrustManager("usb:new", MemoryPinStore(), trustOnFirstUse = false)
        assertFalse(manager.accepts(car))
        assertEquals("itself", manager.refusal?.issuer)
    }
}
