package net.prototux.aare.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvTest {
    @Test fun aChannelPlayedGoesFirstInRecent() {
        assertEquals(listOf("c", "a", "b"), recentWith(listOf("a", "b"), "c"))
    }

    @Test fun aChannelPlayedAgainMovesUpWithoutRepeating() {
        assertEquals(listOf("b", "a", "c"), recentWith(listOf("a", "b", "c"), "b"))
    }

    @Test fun recentKeepsTheLastFew() {
        val full = (1..RECENT_CHANNELS).map { "c$it" }
        val after = recentWith(full, "new")
        assertEquals(RECENT_CHANNELS, after.size)
        assertEquals("new", after.first())
        assertTrue("c$RECENT_CHANNELS" !in after)
    }

    @Test fun aChannelIsALiveItemThatOpensByItsId() {
        val item = liveItem(JellyfinChannel("id1", "US: FOX NEWS HD", null, "The Five", hasImage = false, favorite = true))
        assertTrue(item.live)
        assertEquals("id1", item.liveChannelId)
        assertEquals("The Five", item.subtitle)
        assertEquals(null, item.jellyfinId)
    }
}
