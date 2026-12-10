package net.prototux.aare.permissions

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Test

/** Each capability's Android-version gate and Shizuku grant, as the screens and features had them. */
class CapabilityTest {
    @Test
    fun versionGates() {
        val since = mapOf(
            Capability.BACKGROUND_LOCATION to Build.VERSION_CODES.Q,
            Capability.COMPANION_DEVICE to Build.VERSION_CODES.TIRAMISU,
            Capability.SHIZUKU to Build.VERSION_CODES.N,
        )
        for (c in Capability.entries) {
            val first = since[c] ?: Build.VERSION_CODES.M
            for (sdk in Build.VERSION_CODES.M..Build.VERSION_CODES.CINNAMON_BUN) {
                assertEquals("$c on $sdk", sdk >= first, c.appliesOn(sdk))
            }
        }
    }

    @Test
    fun shizukuGrantsOnlyWhatTheSetupGrants() {
        assertEquals(
            mapOf(
                Capability.RUNTIME_PERMISSIONS to Capability.ShizukuGrant.PERMISSIONS,
                Capability.NOTIFICATION_LISTENER to Capability.ShizukuGrant.NOTIFICATION_LISTENER,
            ),
            Capability.entries.filter { it.shizukuGrant != null }.associateWith { it.shizukuGrant },
        )
    }
}
