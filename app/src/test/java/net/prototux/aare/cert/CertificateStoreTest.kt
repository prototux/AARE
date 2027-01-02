package net.prototux.aare.cert

import java.util.Date
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.cert.SelfSignedCertificate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether there is a Google-issued certificate to offer, or one has to be downloaded after a refusal. */
class CertificateStoreTest {
    private fun entry(name: String, validYears: Int = 30) = SelfSignedCertificate.generate(name, validYears)
        .let { CertificateStore.Entry(name, PhoneIdentity(it.certificate, it.keyPair.private)) }

    private val own = entry("AARE phone")

    @Test fun theSelfSignedOneDoesNotCount() {
        assertFalse(CertificateStore.offersGoogleIssued(listOf(own), Date()))
    }

    @Test fun aValidOneIsThere() {
        assertTrue(CertificateStore.offersGoogleIssued(listOf(entry("Google Automotive Link"), own), Date()))
    }

    @Test fun anExpiredOneIsAsGoodAsNone() {
        assertFalse(CertificateStore.offersGoogleIssued(listOf(entry("Google Automotive Link", validYears = -1), own), Date()))
    }
}
