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

    private fun touch(action: Int, vararg at: Pair<Float, Float>, ids: IntArray = IntArray(at.size) { it }) =
        HelperInput.touch(action, ids, FloatArray(at.size) { at[it].first }, FloatArray(at.size) { at[it].second })

    @Test fun touches() {
        for (action in 0..3) assertTrue(touch(action, 10f to 20f))
        assertTrue(touch(2, -5f to 5000f)) // out of the view: kept on the display, below
        assertFalse(touch(5, 10f to 20f)) // another finger, but there is only one
        assertFalse(touch(-1, 10f to 20f))
        assertFalse(touch(0, Float.NaN to 20f))
        assertFalse(touch(0, 10f to Float.POSITIVE_INFINITY))
        assertFalse(touch(2))
    }

    @Test fun touchesOfSeveralFingers() {
        val two = arrayOf(10f to 20f, 30f to 40f)
        for (action in listOf(2, 3, 5, 6, 5 or (1 shl 8), 6 or (1 shl 8))) assertTrue("$action", touch(action, *two))
        assertFalse(touch(0, *two)) // the first finger's down has no other in it
        assertFalse(touch(5 or (2 shl 8), *two)) // about a third one
        assertFalse(touch(2 or (1 shl 8), *two))
        assertFalse(touch(2, *two, ids = intArrayOf(3, 3)))
        assertFalse(touch(2, *two, ids = intArrayOf(0, 32)))
        assertFalse(touch(2, 10f to 20f, 30f to Float.NaN))
        assertFalse(HelperInput.touch(2, intArrayOf(0, 1), floatArrayOf(1f), floatArrayOf(1f, 2f)))
        assertFalse(touch(2, *Array(11) { 1f to 1f }))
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

    @Test fun onlyTheCarsKeyboardIsTurnedOnOrOff() {
        val own = net.prototux.aare.BuildConfig.APPLICATION_ID
        assertTrue(HelperInput.carInputMethod("$own/.launch.CarInputMethod"))
        assertFalse(HelperInput.carInputMethod("com.touchtype.swiftkey/com.touchtype.KeyboardService"))
        assertFalse(HelperInput.carInputMethod(own))
        assertFalse(HelperInput.carInputMethod(null))
        // The user's own, to give the phone back.
        assertTrue(HelperInput.component("com.touchtype.swiftkey/com.touchtype.KeyboardService"))
        assertTrue(HelperInput.component("com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"))
        for (bad in listOf(null, "", "com.example", "com.example/", "/.Class", "com.example/.A;id", "com.example/.A b", "--user/0", "com.example/.A/.B"))
            assertFalse("$bad", HelperInput.component(bad))
    }
}
