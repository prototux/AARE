package net.prototux.aare.host

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefusesOtherHostsTest {
    @Test
    fun aHostValidatorRefusalIsGoogleOnly() {
        assertTrue(refusesOtherHosts("java.lang.IllegalStateException: Unknown host 'net.prototux.aare', uid:10234"))
        assertTrue(refusesOtherHosts("Host is not allowed to connect"))
        assertTrue(refusesOtherHosts("java.lang.SecurityException: caller\n\tat a.b.C.d(C.java:1)"))
    }

    @Test
    fun theRefusalCountsAnywhereInTheStackTrace() {
        assertTrue(refusesOtherHosts("java.lang.RuntimeException: wrapped\nCaused by: java.lang.SecurityException: no"))
    }

    @Test
    fun anyOtherFailureIsGeneric() {
        assertFalse(refusesOtherHosts("java.lang.NullPointerException: session"))
        assertFalse(refusesOtherHosts("unknown error"))
        assertFalse(refusesOtherHosts(""))
    }

    /** Today's match is by exact case: other spellings get the generic message. */
    @Test
    fun theMatchIsCaseSensitive() {
        assertFalse(refusesOtherHosts("unknown host"))
        assertFalse(refusesOtherHosts("Not Allowed"))
        assertFalse(refusesOtherHosts("securityexception"))
    }
}
