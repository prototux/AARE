package net.prototux.aare.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenMessagesTest {
    private val seen = SeenMessages()
    private fun line(text: String, timeMs: Long = 1_000, sender: String = "Jo", fromUser: Boolean = false) = Conversation.Line(sender, text, timeMs, fromUser)
    private fun SeenMessages.isNews(key: String, line: Conversation.Line) = news(key, listOf(line), sinceMs = 0).isNotEmpty()
    private fun news(vararg lines: Conversation.Line, sinceMs: Long = 0) = seen.news("a", lines.toList(), sinceMs).map { it.text }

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

    @Test
    fun everyNewMessageOfAnUpdateIsNews() {
        assertEquals(listOf("hi"), news(line("hi")))
        assertEquals(listOf("there", "you ok?"), news(line("hi"), line("there", 2_000), line("you ok?", 3_000)))
        assertEquals(emptyList<String>(), news(line("hi"), line("there", 2_000), line("you ok?", 3_000)))
        // The app keeps only the newest ones.
        assertEquals(listOf("call me"), news(line("you ok?", 3_000), line("call me", 4_000)))
    }

    @Test
    fun aFirstNotificationsMessagesAreNewsSinceTheCarConnected() =
        assertEquals(listOf("there", "you ok?"), news(line("yesterday", 1_000), line("there", 5_000), line("you ok?", 6_000), sinceMs = 4_000))

    @Test
    fun whatTheUserAnsweredIsNoNews() {
        assertEquals(listOf("great"), news(line("hi"), line("yes", 2_000, sender = "", fromUser = true), line("great", 3_000)))
    }

    /** Older apps give every message the time of the last one. */
    @Test
    fun messagesSeenBeforeAreNoNewsWithANewTime() {
        news(line("hi", 1_000))
        assertEquals(listOf("there"), news(line("hi", 2_000), line("there", 2_000)))
    }

    @Test
    fun oneMessageIsReadAndShownAsBefore() {
        assertEquals("Jo. hi", spokenTogether(listOf(line("hi"))))
        assertEquals("hi", spokenTogether(listOf(line("hi", sender = ""))))
        assertEquals("hi", shownTogether(listOf(line("hi")), several = false))
    }

    @Test
    fun severalMessagesNameEachSenderOnce() {
        val lines = listOf(line("hi"), line("you ok?"), line("yes", sender = "Al"))
        assertEquals("Jo. hi. you ok?. Al. yes", spokenTogether(lines))
        assertEquals("Jo: hi\nJo: you ok?\nAl: yes", shownTogether(lines, several = true))
        // Only the newest few are read.
        assertEquals("Jo. 3. 4. 5. 6. 7", spokenTogether((1..7).map { line("$it") }))
    }
}
