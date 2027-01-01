package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Test

class CallerIdentityTest {
    private val shell = 2000
    private val root = 0

    @Test
    fun theShellBeforeAndroid17KeepsThePackageContext() {
        assertEquals(CallerIdentity.SHELL, callerIdentity(shell, sdk = 36))
        assertEquals(CallerIdentity.SHELL, callerIdentity(shell, sdk = 29))
    }

    @Test
    fun theShellFromAndroid17SaysTheShellEverywhere() {
        assertEquals(CallerIdentity.SHELL_EVERYWHERE, callerIdentity(shell, sdk = 37))
        assertEquals(CallerIdentity.SHELL_EVERYWHERE, callerIdentity(shell, sdk = 38))
    }

    @Test
    fun rootKeepsItsOwnContextOnEveryVersion() {
        assertEquals(CallerIdentity.OWN, callerIdentity(root, sdk = 36))
        assertEquals(CallerIdentity.OWN, callerIdentity(root, sdk = 37))
    }
}
