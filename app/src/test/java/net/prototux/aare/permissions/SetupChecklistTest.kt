package net.prototux.aare.permissions

import android.os.Build
import net.prototux.aare.permissions.SetupChecklist.Item
import net.prototux.aare.permissions.SetupChecklist.Row
import net.prototux.aare.privileged.PrivilegedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "Finish setting up" card: the same rows, in the same order, as before the registry. */
class SetupChecklistTest {
    private fun privileged(sdk: Int, shizuku: Boolean = false, root: Boolean = false) =
        PrivilegedState.read(sdk, running = { shizuku }, allows = { shizuku }, rootAllowed = root, rootFound = root)

    private fun rows(sdk: Int, vararg granted: Capability, shizuku: Boolean = false, root: Boolean = false) =
        SetupChecklist.rows(privileged(sdk, shizuku, root)) { it in granted }

    private val all = arrayOf(Capability.RUNTIME_PERMISSIONS, Capability.NOTIFICATION_LISTENER, Capability.SCREEN_CAPTURE)

    @Test
    fun nothingGrantedShowsTheThreeRowsOnEveryVersion() {
        for (sdk in Build.VERSION_CODES.M..Build.VERSION_CODES.CINNAMON_BUN) {
            assertEquals(listOf(Row(Item.PERMISSIONS, false), Row(Item.NOTIFICATION_ACCESS, false), Row(Item.AUDIO, false)), rows(sdk))
        }
    }

    @Test
    fun everythingDoneHidesTheCard() {
        assertEquals(emptyList<Row>(), rows(Build.VERSION_CODES.M, *all))
        assertEquals(emptyList<Row>(), rows(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, Capability.RUNTIME_PERMISSIONS,
            Capability.NOTIFICATION_LISTENER, Capability.PRIVILEGED_AUDIO))
    }

    @Test
    fun audioIsAnyCaptureMethodWithItsGate() {
        val done = arrayOf(Capability.RUNTIME_PERMISSIONS, Capability.NOTIFICATION_LISTENER)
        // Shizuku or root count for the car audio from Android 12 only.
        assertEquals(emptyList<Row>(), rows(Build.VERSION_CODES.S, *done, shizuku = true))
        assertEquals(emptyList<Row>(), rows(Build.VERSION_CODES.S, *done, root = true))
        assertEquals(listOf(Row(Item.PERMISSIONS, true), Row(Item.NOTIFICATION_ACCESS, true), Row(Item.AUDIO, false)),
            rows(Build.VERSION_CODES.R, *done, root = true))
        // Android 11 with Shizuku: audio still missing, nothing Shizuku can grant, so no shortcut.
        assertEquals(listOf(Row(Item.PERMISSIONS, true), Row(Item.NOTIFICATION_ACCESS, true), Row(Item.AUDIO, false)),
            rows(Build.VERSION_CODES.R, *done, shizuku = true))
    }

    @Test
    fun theShizukuShortcutComesFirstWhileItCanGrantARow() {
        val sdk = Build.VERSION_CODES.TIRAMISU
        assertEquals(listOf(Row(Item.SHIZUKU_GRANT, false), Row(Item.PERMISSIONS, false), Row(Item.NOTIFICATION_ACCESS, true), Row(Item.AUDIO, true)),
            rows(sdk, Capability.NOTIFICATION_LISTENER, shizuku = true))
        assertEquals(listOf(Row(Item.SHIZUKU_GRANT, false), Row(Item.PERMISSIONS, true), Row(Item.NOTIFICATION_ACCESS, false), Row(Item.AUDIO, true)),
            rows(sdk, Capability.RUNTIME_PERMISSIONS, shizuku = true))
        // Shizuku that doesn't allow AARE yet: no shortcut.
        val waiting = PrivilegedState.read(sdk, running = { true }, allows = { false }, rootAllowed = false, rootFound = false)
        assertEquals(listOf(Item.PERMISSIONS, Item.NOTIFICATION_ACCESS, Item.AUDIO), SetupChecklist.rows(waiting) { false }.map { it.item })
    }

    @Test
    fun theCertificateComesBeforeEverythingAndroidGrants() {
        val sdk = Build.VERSION_CODES.TIRAMISU
        assertEquals(listOf(Item.CERTIFICATE, Item.PERMISSIONS, Item.NOTIFICATION_ACCESS, Item.AUDIO),
            SetupChecklist.rows(privileged(sdk), certificate = false) { false }.map { it.item })
        // It alone keeps the setup open; done too, nothing is left.
        assertEquals(Row(Item.CERTIFICATE, false), SetupChecklist.rows(privileged(sdk), certificate = false) { it in all }.first())
        assertEquals(emptyList<Row>(), SetupChecklist.rows(privileged(sdk), certificate = true) { it in all })
    }

    @Test
    fun theCertificateStepIsDoneWhenKeptUpToDateOrSkipped() {
        assertTrue(SetupChecklist.certificateDone(valid = true, autoUpdate = true, skipped = false))
        assertTrue(SetupChecklist.certificateDone(valid = false, autoUpdate = false, skipped = true))
        assertFalse(SetupChecklist.certificateDone(valid = true, autoUpdate = false, skipped = false))
        // Expired or removed: asked again, unless skipped.
        assertFalse(SetupChecklist.certificateDone(valid = false, autoUpdate = true, skipped = false))
    }

    @Test
    fun eachCapabilityIsAskedOnce() {
        val asked = mutableListOf<Capability>()
        SetupChecklist.rows(privileged(Build.VERSION_CODES.TIRAMISU)) { asked += it; false }
        assertEquals(asked.distinct(), asked)
    }
}
