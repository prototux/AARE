package net.prototux.aare.notify

import android.app.Notification
import net.prototux.aare.notify.SeenNotices.News
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which notifications of the picked apps reach the car, and when they're news. */
class AppNoticeTest {
    private val seen = SeenNotices()
    private val near = "Home" to "You're nearly home"

    @Test fun whatRunsOrHeadsAGroupIsNoNotice() {
        assertTrue(isNotice(0, null, hasProgress = false))
        assertTrue(isNotice(Notification.FLAG_AUTO_CANCEL, Notification.CATEGORY_ALARM, hasProgress = false))
        for (flag in listOf(Notification.FLAG_ONGOING_EVENT, Notification.FLAG_FOREGROUND_SERVICE, Notification.FLAG_GROUP_SUMMARY))
            assertFalse(isNotice(flag or Notification.FLAG_AUTO_CANCEL, null, hasProgress = false))
        assertFalse(isNotice(0, null, hasProgress = true))
        assertFalse(isNotice(0, Notification.CATEGORY_TRANSPORT, hasProgress = false))
        assertFalse(isNotice(0, Notification.CATEGORY_CALL, hasProgress = false))
    }

    @Test fun theAppsNameStandsInForAMissingTitle() {
        assertEquals("Gate" to "Open", noticeWords(" Gate ", "Open", "Smart home"))
        assertEquals("Smart home" to "Open", noticeWords(null, "Open", "Smart home"))
        assertEquals("Gate" to "", noticeWords("Gate", "  ", "Smart home"))
        assertNull(noticeWords("", null, "Smart home"))
    }

    @Test fun onlyButtonsThatWorkFromTheCar() {
        fun works(label: String? = "Open", intent: Boolean = true, text: Boolean = false, unlock: Boolean = false, screen: Boolean = false) =
            buttonWorksInCar(label, intent, text, unlock, screen)
        assertTrue(works())
        assertFalse(works(label = " "))
        assertFalse(works(intent = false))
        assertFalse(works(text = true))
        // Android would ask for the phone's lock first: a tap in the car must not get around that.
        assertFalse(works(unlock = true))
        assertFalse(works(screen = true))
    }

    @Test fun theSameWordsAgainAreNoNews() {
        assertEquals(News.NEW, seen.news("a", near, once = false, nowMs = 0))
        assertEquals(News.NONE, seen.news("a", near, once = false, nowMs = 5_000))
        assertEquals(News.NEW, seen.news("b", near, once = false, nowMs = 5_000))
        // Posted again much later, the phone rings again too.
        assertEquals(News.NEW, seen.news("a", near, once = false, nowMs = 600_000))
    }

    @Test fun anAppThatAlertsOnceChangesItQuietly() {
        assertEquals(News.NEW, seen.news("a", near, once = true, nowMs = 0))
        assertEquals(News.QUIET, seen.news("a", "Home" to "The gate is open", once = true, nowMs = 1_000))
        assertEquals(News.NONE, seen.news("a", "Home" to "The gate is open", once = true, nowMs = 600_000))
    }

    @Test fun onceGoneTheSameWordsAreNewsAgain() {
        seen.news("a", near, once = true, nowMs = 0)
        seen.forget("a")
        assertEquals(News.NEW, seen.news("a", near, once = true, nowMs = 1_000))
    }
}
