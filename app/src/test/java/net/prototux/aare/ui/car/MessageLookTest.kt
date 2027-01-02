package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.MessageLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageLookTest {
    private val toast = CarNotice("t", "Toast", "", null)
    private val message = CarNotice("m", "Ada", "Hi", null, message = true)

    @Test fun bannerShowsTheFirstUnlessACardHasTheMessages() {
        val notices = listOf(message, toast)
        MessageLook.entries.forEach { assertEquals(message, bannerNotice(notices, it, cardShown = false)) }
        assertEquals(toast, bannerNotice(notices, MessageLook.CARD, cardShown = true))
        assertNull(bannerNotice(listOf(message), MessageLook.CARD, cardShown = true))
        assertEquals(message, bannerNotice(notices, MessageLook.BANNER, cardShown = true))
        assertEquals(message, bannerNotice(notices, MessageLook.STRIP, cardShown = true))
    }

    @Test fun cardTakesMessagesOnly() {
        assertEquals(message, cardMessage(listOf(toast, message)))
        assertNull(cardMessage(listOf(toast)))
    }

    @Test fun packageFromTheNotificationKey() {
        assertEquals("org.example.chat", packageOfKey("0|org.example.chat|12|null|10123"))
        assertNull(packageOfKey(null))
        assertNull(packageOfKey("n3"))
    }

    @Test fun noTypingWhileDriving() {
        assertTrue(cardOffersReply(canReply = true, driving = false, voiceReply = false))
        assertFalse(cardOffersReply(canReply = true, driving = true, voiceReply = false))
        assertTrue(cardOffersReply(canReply = true, driving = true, voiceReply = true))
        assertFalse(cardOffersReply(canReply = false, driving = false, voiceReply = true))
    }

    @Test fun lowCardIsOneRow() {
        assertTrue(messageCardInOneRow(120f))
        assertFalse(messageCardInOneRow(212f))
    }

    @Test fun stripStaysClearOfASideBar() {
        assertEquals(456f, stripWidthDp(480f), 0.1f)
        assertEquals(576f, stripWidthDp(800f), 0.1f)
        assertEquals(768f, stripWidthDp(1280f), 0.1f)
        assertEquals(1152f, stripWidthDp(1920f), 0.1f)
    }
}
