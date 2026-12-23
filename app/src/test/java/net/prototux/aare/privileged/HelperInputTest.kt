package net.prototux.aare.privileged

import net.prototux.aare.audio.AudioPolicyCapture
import net.prototux.aare.audio.CaptureMethods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the privileged helpers accept: what AARE sends, nothing more. */
class HelperInputTest {
    @Test fun packageNames() {
        for (ok in listOf("com.waze", "net.prototux.aare", "com.google.android.apps.maps", "a.b", "org.example_1.App2", "com.x.1digit"))
            assertTrue(ok, HelperInput.packageName(ok))
        for (bad in listOf(null, "", "waze", ".com.waze", "com.waze.", "com..waze", "1com.waze", "_com.waze", "com.waze;id",
            "com.waze --user 0", "com/waze", "com.waze\n", "com.waze'", "\$(id).x", "com.wäze", "-n.com"))
            assertFalse(bad.toString(), HelperInput.packageName(bad))
    }

    @Test fun keys() {
        val max = 316
        assertTrue(HelperInput.key(0, 4, max)) // Back, down
        assertTrue(HelperInput.key(1, 4, max)) // Back, up
        assertTrue(HelperInput.key(0, max, max))
        assertFalse(HelperInput.key(0, 0, max)) // KEYCODE_UNKNOWN
        assertFalse(HelperInput.key(0, -1, max))
        assertFalse(HelperInput.key(0, max + 1, max))
        assertFalse(HelperInput.key(2, 4, max)) // ACTION_MULTIPLE
        assertFalse(HelperInput.key(-1, 4, max))
    }

    @Test fun touches() {
        for (action in 0..3) assertTrue(HelperInput.touch(action, 10f, 20f))
        assertTrue(HelperInput.touch(2, -5f, 5000f)) // out of the view: kept on the display, below
        assertFalse(HelperInput.touch(5, 10f, 20f)) // a second finger: AARE sends one
        assertFalse(HelperInput.touch(-1, 10f, 20f))
        assertFalse(HelperInput.touch(0, Float.NaN, 20f))
        assertFalse(HelperInput.touch(0, 10f, Float.POSITIVE_INFINITY))
    }

    @Test fun touchesStayOnTheDisplay() {
        assertEquals(0f, HelperInput.onDisplay(-12f, 800), 0f)
        assertEquals(400.5f, HelperInput.onDisplay(400.5f, 800), 0f)
        assertEquals(799f, HelperInput.onDisplay(800f, 800), 0f)
        assertEquals(799f, HelperInput.onDisplay(1e9f, 800), 0f)
        assertEquals(0f, HelperInput.onDisplay(10f, 0), 0f)
    }

    @Test fun policyUsagesAreTheCarChannelsOnly() {
        // Every set AARE asks for.
        assertTrue(HelperInput.policyUsages(CaptureMethods.MEDIA_USAGES))
        assertTrue(HelperInput.policyUsages(CaptureMethods.GUIDANCE_USAGES))
        assertTrue(HelperInput.policyUsages(CaptureMethods.MEDIA_USAGES + CaptureMethods.GUIDANCE_USAGES))
        // A call (voice communication, its signalling), alarm, notification, ringtone, accessibility, call assistant.
        for (usage in listOf(2, 3, 4, 5, 6, 11, 13, 17))
            assertFalse("usage $usage", HelperInput.policyUsages(CaptureMethods.MEDIA_USAGES + usage))
        assertFalse(HelperInput.policyUsages(intArrayOf()))
        assertFalse(HelperInput.policyUsages(null))
    }

    @Test fun pcmFormats() {
        assertTrue(HelperInput.pcm(48_000, 2))
        assertTrue(HelperInput.pcm(16_000, 1))
        assertFalse(HelperInput.pcm(0, 2))
        assertFalse(HelperInput.pcm(-48_000, 2))
        assertFalse(HelperInput.pcm(Int.MAX_VALUE, 2))
        assertFalse(HelperInput.pcm(48_000, 0))
        assertFalse(HelperInput.pcm(48_000, 3))
    }

    @Test fun policyVolumes() {
        assertTrue(HelperInput.policyVolume(AudioPolicyCapture.VOLUME_AS_IS))
        assertTrue(HelperInput.policyVolume(AudioPolicyCapture.VOLUME_FULL))
        assertTrue(HelperInput.policyVolume(AudioPolicyCapture.VOLUME_REPAIR))
        assertFalse(HelperInput.policyVolume(3))
        assertFalse(HelperInput.policyVolume(-1))
    }

    @Test fun anEdgeMarginLeavesTheAppRoom() {
        assertTrue(HelperInput.edgeMargin(0))
        assertTrue(HelperInput.edgeMargin(19)) // 16 dp on a 185 dpi car
        assertFalse(HelperInput.edgeMargin(-1))
        assertFalse(HelperInput.edgeMargin(201))
    }
}
