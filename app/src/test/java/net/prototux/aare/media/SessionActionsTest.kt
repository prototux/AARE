package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionActionsTest {
    private fun buttons(vararg ids: String) = SourceState(actions = ids.map { CustomAction(it, it, null) {} })

    private fun shown(own: SourceState, vararg sessions: Pair<String, SourceState>): List<String> =
        withSessionActions("player", own, sessions.toList()).actions.map { it.id }

    @Test
    fun aPlayerThatGaveUsNoneShowsThoseOfItsPhoneSession() {
        assertEquals(listOf("like", "shuffle"), shown(buttons(), "other" to buttons("close"), "player" to buttons("like", "shuffle")))
    }

    @Test
    fun whatItGaveUsGoesFirst() {
        assertEquals(listOf("like"), shown(buttons("like"), "player" to buttons("close")))
    }

    @Test
    fun neverAnotherApps() {
        assertEquals(emptyList<String>(), shown(buttons(), "other" to buttons("like")))
    }

    @Test
    fun noneAnywhere() {
        assertEquals(emptyList<String>(), shown(buttons()))
        assertEquals(emptyList<String>(), shown(buttons(), "player" to buttons()))
    }

    /** They'd be on the screen twice, next to AARE's own. */
    @Test
    fun playPreviousAndNextAreLeftOut() {
        for (standard in listOf(1, 6, 7, 8, 9)) assertTrue(isTransportButton("androidx.media3.session.PLAYER_COMMAND_$standard"))
        assertFalse("shuffle", isTransportButton("androidx.media3.session.PLAYER_COMMAND_14"))
        assertFalse(isTransportButton("com.example.LIKE"))
    }
}
