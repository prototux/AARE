package net.prototux.aare.audio

import net.prototux.aare.aap.channels.CarMic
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
        override val config = null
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
}
