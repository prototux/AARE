package net.prototux.aare.host

import org.junit.Assert.assertEquals
import org.junit.Test

class StartFailureReasonTest {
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

    /** Dotted text that is no throwable's class name is the app's as well. */
    @Test
    fun theLogLineLeavesOutDottedTextThatIsNoExceptionClass() {
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", "maps.example.com: unreachable"))
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", "jane.doe"))
        assertEquals("onAppCreate failed", startFailureReason("onAppCreate", "Jane.Doe: home"))
        assertEquals("onAppCreate failed (java.lang.StackOverflowError)", startFailureReason("onAppCreate", "java.lang.StackOverflowError"))
        assertEquals("onAppCreate failed (java.lang.Exception)", startFailureReason("onAppCreate", "java.lang.Exception: x"))
    }

    @Test
    fun theLogLineSaysGoogleOnlyForARefusal() {
        assertEquals("onHandshakeCompleted refused, it only accepts Google's host",
            startFailureReason("onHandshakeCompleted", "java.lang.SecurityException: uid 10234 is not allowed"))
    }
}
