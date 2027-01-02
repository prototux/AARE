package net.prototux.aare.audio

import net.prototux.aare.DiagLog
import net.prototux.aare.link.CarMic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MicRouterTest {
    /**
     * No car mic, and the phone's can't start: the unit-test android.jar's AudioRecord never
     * reaches STATE_INITIALIZED, like a mic that's busy in a call.
     */
    @Test
    fun aPhoneMicThatCantStartEndsTheClient() {
        val voice = Collections.synchronizedList(ArrayList<Boolean>())
        val router = MicRouter({ null }, { voice += it })
        repeat(2) { attempt ->
            val stopped = CountDownLatch(1)
            router.open({ _, _, _ -> }, { stopped.countDown() })
            assertTrue("attempt $attempt told to stop", stopped.await(5, TimeUnit.SECONDS))
        }
        // Each attempt opened and closed the voice session; the second one could start again.
        assertEquals(listOf(true, false, true, false), voice.toList())
    }

    private class SilentCar : CarMic {
        override val opened = true
        override var open = false
        override val format = null
        val asked = ArrayList<Boolean>()
        override fun openMic() { asked += true }
        override fun closeMic() { asked += false; open = false }
    }

    private val car = SilentCar()
    private val waiting = ArrayList<() -> Unit>()
    private val stopped = CountDownLatch(1)
    private val heard = Collections.synchronizedList(ArrayList<Int>())
    private val router = MicRouter({ car }, {}, later = { _, task -> waiting += task })

    /** The phone's mic fills in, and can't start here: the app keeps waiting for the car's, which may still come. */
    @Test
    fun aCarThatAnswersLateIsStillHeard() {
        val handle = router.open({ _, _, length -> heard += length }, { stopped.countDown() })
        waiting.single()()
        assertFalse("told to stop", stopped.await(300, TimeUnit.MILLISECONDS))
        car.open = true
        router.onCarMicOpened(true)
        router.onCarMic(ByteArray(640), 0, 640)
        assertEquals(listOf(640), heard.toList())
        handle.close()
        // Asked once and closed once: the car isn't told about the phone's mic.
        assertEquals(listOf(true, false), car.asked)
    }

    @Test
    fun aRefusalAfterAllLeavesOnlyThePhonesMic() {
        router.open({ _, _, _ -> }, { stopped.countDown() })
        waiting.single()()
        assertFalse("told to stop", stopped.await(300, TimeUnit.MILLISECONDS))
        router.onCarMicOpened(false)
        assertTrue("told to stop", stopped.await(5, TimeUnit.SECONDS))
    }

    /** What the car hears about its microphone and the voice sessions around it, in order. */
    private val told = ArrayList<String>()
    private val toldCar = object : CarMic {
        override val opened = true
        override var open = false
        override val format = null
        override fun openMic() { told += "open" }
        override fun closeMic() { told += "close"; open = false }
    }
    private val announcing = MicRouter({ toldCar }, { told += if (it) "car app" else "car app done" },
        phoneAppsSession = { told += if (it) "phone app" else "phone app done" }, later = { _, _ -> })

    @Test
    fun aPhoneAppsSessionIsAroundTheMicrophone() {
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.closeForPhoneApps()
        assertEquals(listOf("phone app", "open", "close", "phone app done"), told)
    }

    @Test
    fun aPhoneAppsSessionOutlastsACarApps() {
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.open({ _, _, _ -> }, {}).close()
        assertEquals(listOf("phone app", "open", "car app", "car app done", "phone app"), told)
        announcing.closeForPhoneApps()
        assertEquals(listOf("close", "phone app done"), told.drop(5))
    }

    @Test
    fun aCarAppsSessionCoversThePhoneApps() {
        val handle = announcing.open({ _, _, _ -> }, {})
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.closeForPhoneApps()
        handle.close()
        assertEquals("as without phone apps", listOf("open", "car app", "close", "car app done"), told)
    }

    @Test
    fun aRefusedMicrophoneEndsThePhoneAppsSession() {
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.onCarMicOpened(false)
        announcing.closeForPhoneApps()
        assertEquals(listOf("phone app", "open", "phone app done"), told)
    }

    private fun closedLines() = DiagLog.lines.value.filter { "car microphone: closed" in it }

    @Test
    fun theLogSaysWhatTheCarSentOnceItCloses() {
        DiagLog.clear()
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.onCarMicOpened(true)
        announcing.onCarMic(ByteArray(640) { 0x10 }, 0, 640)
        repeat(2) { announcing.onCarMic(ByteArray(640), 0, 640) }
        assertTrue(closedLines().isEmpty())
        announcing.closeForPhoneApps()
        // 0x1010 is 4112.
        assertTrue("${closedLines()}", closedLines().single().endsWith("3 messages from the car, 2 of them silent, loudest level 4112 of 32767"))
    }

    @Test
    fun aRefusedMicrophoneHasNoSuchLine() {
        DiagLog.clear()
        announcing.openForPhoneApps({ _, _, _ -> }, {})
        announcing.onCarMicOpened(false)
        announcing.shutdown()
        assertTrue(closedLines().isEmpty())
    }
}
