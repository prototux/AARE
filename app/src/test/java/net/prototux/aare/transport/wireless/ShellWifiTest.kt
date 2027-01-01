package net.prototux.aare.transport.wireless

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellWifiTest {
    @Test
    fun theWifiServiceRefusingTheShellIsARefusal() {
        // As an Android 17 phone answers (#472).
        val error = "exit 255: Exception occurred while executing 'network-requests-set-user-approved':\n" +
            "java.lang.SecurityException: Uid 2000 does not have access to network-requests-set-user-approved wifi command (or such command"
        assertTrue(ShellWifi.shellRefused(error))
    }

    @Test
    fun otherFailuresMayPassNextTime() {
        assertFalse(ShellWifi.shellRefused("the Wi-Fi service did not answer"))
        assertFalse(ShellWifi.shellRefused("exit 255: Unknown command: network-requests-set-user-approved"))
        assertFalse(ShellWifi.shellRefused("android.os.DeadObjectException"))
    }

    @Test
    fun aLeftOnApprovalIsTriedAFewStartsThenLeft() {
        for (tries in 0 until ShellWifi.MAX_RECOVER_TRIES) assertFalse("$tries", ShellWifi.giveUpRecovering(tries))
        assertTrue(ShellWifi.giveUpRecovering(ShellWifi.MAX_RECOVER_TRIES))
        assertTrue(ShellWifi.giveUpRecovering(ShellWifi.MAX_RECOVER_TRIES + 1))
    }
}
