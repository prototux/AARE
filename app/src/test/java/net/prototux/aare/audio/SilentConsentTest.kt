package net.prototux.aare.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentConsentTest {
    private fun wanted(sdk: Int = 34, carAudio: Boolean = true, method: CaptureMethod? = CaptureMethod.PLAYBACK_CAPTURE, withoutAsking: Boolean = true) =
        CaptureMethods.silentConsentWanted(sdk, carAudio, { method }, { withoutAsking })

    @Test
    fun takenBackOnlyWhenCarAudioWouldUseItAndAndroidGivesItWithoutAsking() {
        assertTrue(wanted())
        assertFalse("Android asks: the user gives it", wanted(withoutAsking = false))
        assertFalse("car audio off", wanted(carAudio = false))
        assertFalse("a better method (root, Shizuku, policy) needs no consent", wanted(method = CaptureMethod.SHIZUKU))
        assertFalse("no method at all", wanted(method = null))
        assertFalse("before Android 10 there's no playback capture", wanted(sdk = 28))
    }

    @Test
    fun theAppOpIsNotReadWhenNothingElseWantsIt() {
        var read = false
        CaptureMethods.silentConsentWanted(34, carAudio = false, method = { CaptureMethod.PLAYBACK_CAPTURE }, withoutAsking = { read = true; true })
        assertFalse(read)
    }
}
