package net.prototux.aare.car

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowsMessageTest {
    @Test
    fun aMutedAppsMessagesStayOutAndGroupsFollowTheirSwitch() {
        assertTrue(showsMessage("chat", group = false, groups = false, muted = emptySet()))
        assertFalse(showsMessage("chat", group = false, groups = true, muted = setOf("chat")))
        assertFalse(showsMessage("chat", group = true, groups = false, muted = setOf("other")))
        assertTrue(showsMessage("chat", group = true, groups = true, muted = setOf("other")))
    }

    @Test
    fun aMutedAppGetsNoAutoReply() {
        val filter = NotificationManager.INTERRUPTION_FILTER_ALL
        assertFalse(autoReplies("com.whatsapp", setOf("com.whatsapp"), filter))
        assertTrue(autoReplies("com.whatsapp", setOf("org.telegram.messenger"), filter))
    }

    @Test
    fun aSilencedPhoneAnswersNobody() {
        fun replies(filter: Int?) = autoReplies("com.whatsapp", emptySet(), filter)
        assertFalse(replies(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertFalse(replies(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        // What AARE itself sets while driving, with the auto-reply made for it.
        assertTrue(replies(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertTrue(replies(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
        assertTrue(replies(null))
    }

    @Test
    fun aSilencedPhoneAnnouncesNothingInTheCar() {
        assertFalse(announcesMessages(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertFalse(announcesMessages(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        // "Priority only": also what AARE's own Do Not Disturb sets while driving.
        assertTrue(announcesMessages(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertTrue(announcesMessages(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(announcesMessages(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
        assertTrue(announcesMessages(null))
    }
}
