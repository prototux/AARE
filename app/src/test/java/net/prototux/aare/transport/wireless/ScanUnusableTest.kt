package net.prototux.aare.transport.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When the wait for a `changingWifi` screen's network in a scan is skipped, because a scan can't show it. */
class ScanUnusableTest {
    @Test fun withThePermissionAndLocationOnTheWaitRuns() {
        assertNull(scanUnusable(fineLocation = true, locationOn = true))
    }

    @Test fun withLocationOffItIsSkipped() {
        assertEquals("Location is off", scanUnusable(fineLocation = true, locationOn = false))
    }

    @Test fun withoutThePermissionItIsSkipped() {
        assertEquals("no precise location permission", scanUnusable(fineLocation = false, locationOn = true))
        assertEquals("no precise location permission", scanUnusable(fineLocation = false, locationOn = false))
    }
}
