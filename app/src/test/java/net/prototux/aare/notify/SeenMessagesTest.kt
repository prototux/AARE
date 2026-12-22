package net.prototux.aare.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenMessagesTest {
    private val seen = SeenMessages()
    private fun line(text: String, timeMs: Long = 1_000, sender: String = "Jo") = Conversation.Line(sender, text, timeMs, fromUser = false)

    @Test
    fun aConversationPostedAgainUnchangedIsNoNews() {
        assertTrue(seen.isNews("a", line("hi")))
        assertFalse(seen.isNews("a", line("hi")))
        // The same words in another conversation are.
        assertTrue(seen.isNews("b", line("hi")))
    }

    @Test
    fun anyOtherLastMessageIsNews() {
        seen.isNews("a", line("hi", timeMs = 5_000))
        assertTrue(seen.isNews("a", line("there", timeMs = 5_000)))
        assertTrue(seen.isNews("a", line("there", timeMs = 5_000, sender = "Al")))
        // A sender whose clock is behind.
        assertTrue(seen.isNews("a", line("there", timeMs = 4_000, sender = "Al")))
    }

    @Test
    fun onlySoManyConversationsAreRemembered() {
        seen.isNews("first", line("hi"))
        repeat(256) { seen.isNews("k$it", line("hi")) }
        assertTrue(seen.isNews("first", line("hi")))
        assertFalse(seen.isNews("k255", line("hi")))
    }
}
