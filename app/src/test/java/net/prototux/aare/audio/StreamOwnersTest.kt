package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Test

/** A late end of a capture and the one that has taken its place in the helper. */
class StreamOwnersTest {
    private val streams = StreamOwners()
    private val helper = Any()
    private val calls = mutableListOf<String>()

    private fun start(name: String, key: Int, owner: Any, helper: Any = this.helper) = streams.start(helper, key, owner) { calls += "start $name" }
    private fun stop(name: String, key: Int, owner: Any, helper: Any = this.helper) = streams.stop(helper, key, owner) { calls += "stop $name" }

    @Test fun aLateStopLeavesTheNextOneAlone() {
        val old = Any(); val new = Any()
        start("old", 1, old)
        start("new", 1, new)
        stop("old", 1, old)
        stop("new", 1, new)
        stop("new", 1, new)
        assertEquals(listOf("start old", "start new", "stop new"), calls)
    }

    @Test fun otherStreamsAndHelpersAreTheirOwn() {
        val music = Any(); val voice = Any(); val elsewhere = Any()
        start("music", 1, music)
        start("voice", 2, voice)
        start("elsewhere", 1, elsewhere, helper = Any())
        stop("music", 1, music)
        stop("voice", 2, voice)
        assertEquals(listOf("stop music", "stop voice"), calls.drop(3))
    }
}
