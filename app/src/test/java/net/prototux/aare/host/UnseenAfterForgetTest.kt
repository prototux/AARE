package net.prototux.aare.host

import org.junit.Assert.assertEquals
import org.junit.Test

class UnseenAfterForgetTest {
    @Test fun readingAConversationTakesItsUnseenEntriesOffTheBadge() {
        assertEquals(0, unseenAfterForget(listOf("alice", "alice"), unseen = 2, source = "alice"))
    }

    @Test fun anotherConversationsUnseenEntryKeepsItsBadge() {
        // Bob's new message on top, Alice's two already seen.
        assertEquals(1, unseenAfterForget(listOf("bob", "alice", "alice"), unseen = 1, source = "alice"))
    }

    @Test fun onlyTheUnseenOnesCount() {
        assertEquals(1, unseenAfterForget(listOf("alice", "bob", "alice"), unseen = 2, source = "alice"))
    }

    @Test fun aCountLargerThanTheListStaysWithinIt() {
        assertEquals(1, unseenAfterForget(listOf("bob", "alice"), unseen = 5, source = "alice"))
    }
}
