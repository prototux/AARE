package net.prototux.aare.host

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the car screen says after AARE opened an assistant on the phone itself. */
class AssistantPhoneNoticeTest {
    @Test fun opened() {
        assertEquals(Assistants.PhoneNotice.OPENED, Assistants.phoneNotice(opened = true, blocked = false))
    }

    @Test fun droppedInTheBackgroundAsksToOpenAareOnce() {
        assertEquals(Assistants.PhoneNotice.OPEN_AARE_ONCE, Assistants.phoneNotice(opened = true, blocked = true))
    }

    @Test fun nothingToOpen() {
        for (blocked in listOf(true, false)) assertEquals(Assistants.PhoneNotice.CANT_OPEN, Assistants.phoneNotice(opened = false, blocked = blocked))
    }
}
