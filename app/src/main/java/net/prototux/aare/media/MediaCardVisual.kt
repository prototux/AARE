package net.prototux.aare.media

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The visualizer behind the dashboard's media card: mono, set up like the others.
 * Runs only while it's on screen and the music plays (leaving the dashboard stops it).
 * [ownCard]: the dashboard's visualizer card, shown whatever the media card's setting.
 */
@Composable
internal fun MediaCardVisual(
    hub: DefaultMediaHub,
    modifier: Modifier,
    ownCard: Boolean = false,
    channel: net.prototux.aare.audio.Mix = net.prototux.aare.audio.Mix.MONO,
    bars: String? = null,
) {
    val settings = hub.settings
    @Suppress("UNUSED_EXPRESSION") hub.visualSettings // recompose when they change
    if (!ownCard && !settings.visualizer.visualizerOnCard) return
    val visual = NowPlayingVisuals.style(settings)
    val playback by hub.playback.collectAsState()
    BoxWithConstraints(modifier) {
        val frames = rememberSpectrumFrames(
            bandsFor(maxWidth), stereo = false, running = playback?.playing == true && !hub.visualFullScreen,
            delayMs = { settings.visualizer.visualizerDelayMs }, verboseLog = false, fallDbPerSec = fallDbPerSec(settings), single = channel,
        )
        // The right channel mirrored, low on the right, as in the stereo visual: a left and a right card side by side read as one.
        val mirror = if (channel == net.prototux.aare.audio.Mix.RIGHT) Modifier.graphicsLayer(scaleX = -1f) else Modifier
        if (frames.hasSound) visual.Content(frames, stereo = false, style = visualStyle(settings, bars), modifier = Modifier.matchParentSize().then(mirror))
    }
}
