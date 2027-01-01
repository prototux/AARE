package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayWatchTest {
    private var now = 1_000L
    private var phone = "phone locked"
    private val logged = ArrayList<String>()
    private val watch = PlayWatch({ now }, { phone }, { logged += it })

    /** A second passes [times] times, with sound at each or not. */
    private fun seconds(times: Int, sound: Boolean, last: Long = 0) {
        repeat(times) { now += 1_000; watch.sound(if (sound) now else last) }
    }

    @Test
    fun aPlayThatIsHeardIsTwoLines() {
        watch.playback("org.example", playing = true, wanted = true)
        seconds(60, sound = true)
        watch.playback("org.example", playing = false, wanted = false)
        assertEquals(listOf("music: org.example plays (phone locked)", "music: org.example is heard in the car", "music: org.example paused"), logged)
    }

    /** YouTube with the phone locked: it says it plays, and Android mutes it until the phone is unlocked. */
    @Test
    fun aMutedAppIsToldOnceAndAgainWhenItIsHeard() {
        watch.playback("org.example", playing = true, wanted = true)
        seconds(20, sound = false)
        assertEquals(listOf("music: org.example plays (phone locked)",
            "music: org.example says it plays, but NO SOUND comes from it for 5 s (phone locked)"), logged)
        phone = "phone unlocked"
        seconds(3, sound = true)
        assertEquals("music: org.example is heard again after 16 s (phone unlocked)", logged.last())
        assertEquals(3, logged.size)
    }

    @Test
    fun soundThatStopsWhileItPlaysIsTold() {
        watch.playback("org.example", playing = true, wanted = true)
        seconds(10, sound = true)
        seconds(10, sound = false, last = now)
        assertEquals("music: org.example says it plays, but NO SOUND comes from it for 5 s (phone locked)", logged.last())
        assertEquals(3, logged.size)
    }

    /** The end of the last app's sound is not this one's. */
    @Test
    fun soundFromBeforeThePlayIsNotItsOwn() {
        watch.playback("org.example", playing = true, wanted = true)
        val before = now - 200
        seconds(5, sound = false, last = before)
        assertEquals("music: org.example says it plays, but NO SOUND comes from it for 5 s (phone locked)", logged.last())
    }

    /** A seek in a video loads for a moment. */
    @Test
    fun aShortLoadSaysNothing() {
        watch.playback("org.example", playing = true, wanted = true)
        seconds(5, sound = true)
        logged.clear()
        watch.playback("org.example", playing = false, wanted = true)
        seconds(2, sound = false, last = now)
        watch.playback("org.example", playing = true, wanted = true)
        assertEquals(emptyList<String>(), logged)
    }

    @Test
    fun aLongLoadIsToldOnce() {
        watch.playback("org.example", playing = false, wanted = true)
        seconds(20, sound = false)
        assertEquals(listOf("music: org.example still loads after 6 s"), logged)
        watch.playback("org.example", playing = true, wanted = true)
        assertEquals("music: org.example plays (phone locked)", logged.last())
    }

    @Test
    fun withoutACaptureNothingIsSaidAboutItsSound() {
        watch.playback("org.example", playing = true, wanted = true)
        repeat(20) { now += 1_000; watch.sound(null) }
        assertEquals(listOf("music: org.example plays (phone locked)"), logged)
    }

    @Test
    fun whatIsPausedAtTheStartSaysNothing() {
        watch.playback("org.example", playing = false, wanted = false)
        watch.playback(null, playing = false, wanted = false)
        seconds(20, sound = false)
        assertEquals(emptyList<String>(), logged)
    }

    @Test
    fun anotherAppTakingOverIsTold() {
        watch.playback("org.example", playing = true, wanted = true)
        watch.playback("org.other", playing = true, wanted = true)
        assertEquals(listOf("music: org.example plays (phone locked)", "music: org.other plays (phone locked)"), logged)
    }
}
