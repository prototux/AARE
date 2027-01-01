package net.prototux.aare.privileged

import android.os.IBinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who may call a privileged helper: AARE, and for teardown the Shizuku server that started it. */
class HelperCallerTest {
    private val aare = 10_123
    private val shell = 2000
    private val other = 10_456
    private val call = IBinder.FIRST_CALL_TRANSACTION + 2
    private val shellCommand = 0x5f434d44 // IBinder.SHELL_COMMAND_TRANSACTION, hidden

    @Test fun aareMayMakeAnyCall() {
        assertTrue(HelperCaller.allows(IBinder.FIRST_CALL_TRANSACTION, aare, aare, shell))
        assertTrue(HelperCaller.allows(call, aare, aare, shell))
        assertTrue(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, aare, aare, shell))
    }

    @Test fun anotherAppMayNot() {
        assertFalse(HelperCaller.allows(IBinder.FIRST_CALL_TRANSACTION, other, aare, shell))
        assertFalse(HelperCaller.allows(call, other, aare, shell))
        assertFalse(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, other, aare, shell))
        assertFalse(HelperCaller.allows(shellCommand, other, aare, shell))
        // AARE in another user is another uid.
        assertFalse(HelperCaller.allows(call, 1_000_000 + aare, aare, shell))
    }

    @Test fun theHelpersOwnUidMayOnlyTearItDown() {
        // Shizuku's server runs as the user service's uid and sends destroy when AARE removes it.
        assertTrue(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, shell, aare, shell))
        assertTrue(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, 0, aare, 0))
        assertFalse(HelperCaller.allows(call, shell, aare, shell))
        assertFalse(HelperCaller.allows(call, 0, aare, 0))
        // Root calling a shell helper is not its own uid.
        assertFalse(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, 0, aare, shell))
    }

    @Test fun theFrameworksOwnCallsAreOpen() {
        for (code in listOf(IBinder.INTERFACE_TRANSACTION, IBinder.PING_TRANSACTION, IBinder.DUMP_TRANSACTION)) {
            assertTrue(HelperCaller.allows(code, other, aare, shell))
            assertTrue(HelperCaller.allows(code, other, HelperCaller.UNKNOWN, shell))
        }
    }

    @Test fun anUnknownAareServesNoOne() {
        assertFalse(HelperCaller.allows(call, HelperCaller.UNKNOWN, HelperCaller.UNKNOWN, shell))
        assertFalse(HelperCaller.allows(call, aare, HelperCaller.UNKNOWN, shell))
        assertTrue(HelperCaller.allows(HelperCaller.DESTROY_TRANSACTION, shell, HelperCaller.UNKNOWN, shell))
    }

    @Test
    fun destroyIsTheBinderCodeShizukuSends() {
        // AIDL `destroy() = 16777114` is counted from FIRST_CALL_TRANSACTION (1): seen as 16777115 on a phone.
        assertEquals(16777115, HelperCaller.DESTROY_TRANSACTION)
    }
}
