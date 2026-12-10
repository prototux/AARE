package net.prototux.aare.host

import org.junit.Assert.assertEquals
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

    @Test
    fun theLogLineNamesTheCallAndTheExceptionClassOnly() {
        assertEquals("onAppCreate failed (java.lang.NullPointerException)",
            startFailureReason("onAppCreate", "java.lang.NullPointerException: home of Jane\n\tat a.b.C.d(C.java:1)"))
        assertEquals("getAppInfo failed (android.os.DeadObjectException)",
            startFailureReason("getAppInfo", "android.os.DeadObjectException"))
    }

    @Test
    fun theLogLineLeavesOutTextThatIsNoClassName() {
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", "unknown error"))
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", "Route to Main Street 5: none"))
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", ""))
    }

    @Test
    fun theLogLineSaysGoogleOnlyForARefusal() {
        assertEquals("onHandshakeCompleted refused, it only accepts Google's host",
            startFailureReason("onHandshakeCompleted", "java.lang.SecurityException: uid 10234 is not allowed"))
    }
}
