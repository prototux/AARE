package net.prototux.aare.host.projected

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectedAppsTest {
    @Test
    fun googleMapsIsAKnownOne() {
        assertTrue(ProjectedApps.known("com.google.android.apps.maps"))
        assertFalse(ProjectedApps.known("com.waze"))
    }

    @Test
    fun aStubOfAndroidAutoIsNotEnough() {
        assertTrue(ProjectedApps.isWhole("18.3.665024-release"))
        assertFalse(ProjectedApps.isWhole("1.2.566700-stub"))
        assertFalse(ProjectedApps.isWhole(null))
    }
}
