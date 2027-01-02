package net.prototux.aare.privileged

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The privileged state and each feature's gate, as they were before they were gathered in one place. */
class PrivilegedStateTest {
    private fun state(sdk: Int, running: Boolean = false, allows: Boolean = false, root: Boolean = false) =
        PrivilegedState.read(sdk, running = { running }, allows = { allows }, rootAllowed = root, rootFound = false)

    private fun PrivilegedState.gates() = mapOf(
        "audioShizuku" to audioShizuku,
        "audioRoot" to audioRoot,
        "shellAudioHelper" to shellAudioHelper,
        "carMicShizuku" to carMicShizuku,
        "carMicRoot" to carMicRoot,
        "carMic" to carMic,
        "launcherShizuku" to launcherShizuku,
        "launcherRoot" to launcherRoot,
        "appLauncher" to appLauncher,
        "locationSwitch" to locationSwitch,
        "locationBridge" to locationBridge,
        "voiceSession" to voiceSession,
        "wifiApproval" to wifiApproval,
        "bluetoothPairing" to bluetoothPairing,
        "setupGrants" to setupGrants,
    )

    @Test fun nothingWithoutShizukuOrRoot() {
        for (sdk in listOf(23, 29, 31, 36)) assertTrue("$sdk", state(sdk).gates().values.none { it })
    }

    @Test fun shizukuOnAndroid12AndLaterOpensEverythingButRoot() {
        val gates = state(31, running = true, allows = true).gates()
        assertEquals(setOf("audioRoot", "carMicRoot", "launcherRoot"), gates.filterValues { !it }.keys)
    }

    @Test fun shizukuOnAndroid10And11OnlyForTheCarMicAndTheSetup() {
        for (sdk in listOf(29, 30)) {
            val gates = state(sdk, running = true, allows = true).gates()
            assertEquals("$sdk", setOf("shellAudioHelper", "carMicShizuku", "carMic", "setupGrants"), gates.filterValues { it }.keys)
        }
    }

    @Test fun shizukuBelowAndroid10OnlyForTheSetup() {
        // The audio helper has no gate of its own: its callers have theirs.
        assertEquals(setOf("shellAudioHelper", "setupGrants"), state(28, running = true, allows = true).gates().filterValues { it }.keys)
    }

    @Test fun rootOnAndroid12AndLater() {
        val gates = state(31, root = true).gates()
        assertEquals(setOf("audioRoot", "carMicRoot", "carMic", "launcherRoot", "appLauncher", "locationSwitch",
            "locationBridge", "voiceSession"), gates.filterValues { it }.keys)
    }

    @Test fun rootBelowAndroid12IsNeverUsed() {
        // Even for the car mic, whose Shizuku path starts at Android 10.
        for (sdk in listOf(23, 29, 30)) assertTrue("$sdk", state(sdk, root = true).gates().values.none { it })
    }

    @Test fun shizukuWithoutPermission() {
        val s = state(34, running = true, allows = false)
        assertFalse(s.shizukuReady)
        assertTrue(s.shizukuNeedsPermission)
        assertTrue(s.gates().values.none { it })
    }

    @Test fun permissionIsOnlyAskedWhenShizukuRuns() {
        var asked = false
        val s = PrivilegedState.read(34, running = { false }, allows = { asked = true; true }, rootAllowed = false, rootFound = false)
        assertFalse(asked)
        assertNull(s.shizukuPermission)
        assertFalse(s.shizukuNeedsPermission)
    }

    @Test fun aFailingShizukuReadsAsNotRunning() {
        val s = PrivilegedState.read(34, running = { error("binder died") }, allows = { true }, rootAllowed = false, rootFound = true)
        assertFalse(s.shizukuRunning)
        assertFalse(s.shizukuReady)
        assertTrue(s.rootFound)
    }

    @Test fun anUnreadablePermissionIsNeitherReadyNorMissing() {
        val s = PrivilegedState.read(34, running = { true }, allows = { error("no binder") }, rootAllowed = false, rootFound = false)
        assertTrue(s.shizukuRunning)
        assertNull(s.shizukuPermission)
        assertFalse(s.shizukuReady)
        assertFalse(s.shizukuNeedsPermission)
    }

    @Test fun refusedRootClosesTheRootGatesOnly() {
        val refused = PrivilegedState.read(36, running = { true }, allows = { true }, rootAllowed = true, rootFound = true, rootRefused = true)
        assertTrue(refused.rootAllowed)
        assertFalse(refused.rootUsable)
        assertFalse(refused.audioRoot)
        assertFalse(refused.carMicRoot)
        assertFalse(refused.launcherRoot)
        // Shizuku's gates stay as they are, so its paths take over.
        assertEquals(state(36, running = true, allows = true).gates(), refused.gates())
    }

    @Test fun rootAllowedAndNotRefusedIsUsable() {
        val root = state(31, root = true)
        assertTrue(root.rootUsable)
        assertTrue(root.audioRoot)
        assertFalse(root.rootRefused)
    }

    @Test fun thePhonesAddressNeedsOneOfTheTwo() {
        assertTrue(state(24, root = true).phoneAddress)
        assertTrue(PrivilegedState.read(24, running = { true }, allows = { true }, rootAllowed = false, rootFound = false, rootRefused = false).phoneAddress)
        assertFalse(PrivilegedState.read(36, running = { true }, allows = { false }, rootAllowed = false, rootFound = true, rootRefused = false).phoneAddress)
    }
}
