package net.prototux.aare.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.OutputStream

class LinkPaceTest {
    private var nowNs = 1_000_000_000L
    private val pace = LinkPace { nowNs }

    private fun pass(ms: Long) { nowNs += ms * 1_000_000 }

    private fun write(ms: Long) {
        pace.writeBegins()
        pass(ms)
        pace.writeEnded()
    }

    @Test
    fun aLinkThatKeepsUpHasNoLine() {
        pace.pingAnswered(LinkPace.SLOW_PING_MS)
        write(LinkPace.HELD_UP_MS)
        assertNull("at the limits", pace.line(unansweredMs = 0))
        assertNull("nothing at all", pace.line(unansweredMs = 0))
    }

    @Test
    fun aSlowPingGivesTheLastAndTheWorst() {
        pace.pingAnswered(620)
        pace.pingAnswered(45)
        assertEquals("link: last ping 45 ms, worst 620 ms, writes held up 0 ms in 10 s", pace.line(0))
        assertNull("each line is for its own ten seconds", pace.line(0))
    }

    @Test
    fun aPingStillUnderWayCounts() {
        pace.pingAnswered(40)
        assertEquals("link: last ping 40 ms, worst 4200 ms, writes held up 0 ms in 10 s", pace.line(4_200))
    }

    @Test
    fun heldUpWritesAddUp() {
        write(150)
        write(90)
        assertEquals("link: last ping unanswered, worst 0 ms, writes held up 240 ms in 10 s", pace.line(0))
        assertNull(pace.line(0))
    }

    /** Hundreds of writes a second that only copy their bytes add up too, and say nothing of the link. */
    @Test
    fun writesThatReturnAtOnceDoNotCount() {
        repeat(1_000) { write(1) }
        assertNull(pace.line(0))
    }

    @Test
    fun aWriteThatHangsIsSplitBetweenTheLines() {
        pace.writeBegins()
        pass(10_000)
        assertEquals("link: last ping unanswered, worst 0 ms, writes held up 10000 ms in 10 s", pace.line(0))
        pass(3_000)
        pace.writeEnded()
        assertEquals("link: last ping unanswered, worst 0 ms, writes held up 3000 ms in 10 s", pace.line(0))
    }

    @Test
    fun theFrameWriterTellsWhatTheLinkTook() {
        val slow = object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray, off: Int, len: Int) = pass(250)
        }
        FrameWriter(slow, pace) { null }.write(0, false, false, AapMessage.plaintext(0x0001, byteArrayOf(0, 1)))
        assertEquals("link: last ping unanswered, worst 0 ms, writes held up 250 ms in 10 s", pace.line(0))
    }
}
