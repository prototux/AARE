package net.prototux.aare.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R

/**
 * An app's player from its own media session alone: now playing (art, title, transport, the app's
 * extra buttons: shuffle, repeat, radio…) and its queue, a tap on an entry playing it. For an app
 * that keeps its library from AARE (Spotify), this is what can be picked while driving, as Android
 * Auto's own player offers, without the app's full phone screen. No browse or search: the app
 * doesn't give them, so they fall back to now playing.
 */
@Composable
internal fun SessionPlayerView(hub: DefaultMediaHub, packageName: String, modifier: Modifier) {
    val source by remember(packageName) { hub.sessionOf(packageName) }.collectAsState(null)
    var view by remember(packageName) { mutableStateOf(MediaView.NOW_PLAYING) }
    Box(modifier.background(MaterialTheme.colorScheme.background)) {
        val s = source
        if (s == null) {
            Placeholder(stringResource(R.string.media_nothing_playing), loading = false, icon = Icons.Rounded.MusicNote)
            return@Box
        }
        val state by s.state.collectAsState()
        when (view) {
            MediaView.QUEUE -> QueueView(s, state) { view = MediaView.NOW_PLAYING }
            else -> NowPlayingView(hub, s, state) { v -> view = if (v == MediaView.QUEUE) MediaView.QUEUE else MediaView.NOW_PLAYING }
        }
    }
}
