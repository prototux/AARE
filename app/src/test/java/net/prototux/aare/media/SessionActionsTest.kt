package net.prototux.aare.media

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionActionsTest {
    private class Source(override val packageName: String, override val isConnection: Boolean) : PlaybackSource {
        override val key = packageName
        override val state = MutableStateFlow(SourceState())
        override fun playPause() = false
        override fun play() = Unit
        override fun pause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun skipTo(entry: QueueEntry) = Unit
    }

    private fun buttons(vararg ids: String) = SourceState(actions = ids.map { CustomAction(it, it, null) {} })

    private fun shown(own: SourceState, vararg sessions: Pair<String, SourceState>): List<String> =
        withSessionActions(listOf(Source("player", true) to own), sessions.map { (app, state) -> Source(app, false) to state })
            .single().second.actions.map { it.id }

    @Test
    fun aPlayerThatGaveUsNoneShowsThoseOfItsPhoneSession() {
        assertEquals(listOf("like", "shuffle"), shown(buttons(), "player" to buttons("like", "shuffle")))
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
}
