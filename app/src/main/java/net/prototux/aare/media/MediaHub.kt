package net.prototux.aare.media

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.StateFlow

/** A media app found on the phone (media3 MediaLibraryService or legacy MediaBrowserService). */
data class MediaApp(
    val packageName: String,
    val service: ComponentName,
    val label: String,
    val icon: Bitmap?,
)

/** What the listener thinks of a song, as the player keeps it. */
enum class SongRating {
    NONE, LIKED, DISLIKED;

    /** What pressing the button for [button] makes of it: the button pressed once more takes it back. */
    fun pressed(button: SongRating): SongRating = if (this == button) NONE else button
}

/** What is playing, from whichever media app is active. */
data class PlaybackInfo(
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** SystemClock.elapsedRealtime() when positionMs was sampled, to extrapolate progress. */
    val sampledAtMs: Long,
    /**
     * Playing, or about to: also true while it buffers after a play. What decides whether to pause
     * or resume must go by this one, as [MediaHub.playPause] pauses a player that is buffering.
     */
    val playWanted: Boolean = playing,
    /** Null when the player takes no likes and dislikes from other apps, or not for this. */
    val rating: SongRating? = null,
)

/** One track of the playing app's queue. */
data class MediaQueueItem(val id: Long, val title: String, val subtitle: String, val current: Boolean)

/**
 * Media side of the car: discovery, one connection to the active media app, transport controls,
 * and the full-screen browse/now-playing UI.
 *
 * Implemented in this package. All methods are called on the main thread.
 */
interface MediaHub {
    /** Media apps installed on the phone; refreshed on package changes. */
    val apps: StateFlow<List<MediaApp>>

    /** The current playback, from the connected app or any active media session. */
    val playback: StateFlow<PlaybackInfo?>

    /** The queue of what [playback] follows, around the current track; empty when the app shares none. */
    val queue: StateFlow<List<MediaQueueItem>> get() = kotlinx.coroutines.flow.MutableStateFlow(emptyList())

    /** Plays the queue item [id] of [queue]. */
    fun skipTo(id: Long) {}

    /** Connects to [app] (if not already) and makes it the active one. */
    fun select(app: MediaApp)

    /**
     * Waits until the connection to the selected app is ready, at most [timeoutMs]. Also true when the app is
     * connected but its library did not load in time; false if it couldn't connect, there is none, or it timed out.
     * The default, for hubs without a connection to wait for, is false.
     */
    suspend fun awaitConnection(timeoutMs: Long): Boolean = false

    /** Plays or pauses. With nothing loaded in any player, [startWith]'s app starts, and goes on with what it last played. */
    fun playPause()

    /** The app that play starts when nothing is loaded: the one the host's media card names. */
    var startWith: () -> MediaApp?
        get() = { null }
        set(_) {}

    /** An app was asked to play with nothing loaded, and is on its way: that takes it a second or two. */
    val starting: StateFlow<Boolean> get() = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Plays the app chosen with [select], even while another one is paused: [playPause] would go on with that one. */
    fun playSelected() = playPause()
    fun next()
    fun previous()
    fun pause()

    /** Likes or dislikes what [playback] follows, or takes that back. */
    fun rate(rating: SongRating) {}

    /**
     * Full-screen UI for an app: browse tree (list/grid per content style), search, now playing.
     * [onShowVideo], when set, adds a "Show video" action to its top bar. [onOpenApp], when set, opens the
     * app itself on the car screen: offered, while parked, for an app that keeps its library to itself.
     */
    @Composable
    fun Screen(app: MediaApp, driving: Boolean, modifier: Modifier, onShowVideo: (() -> Unit)?, onOpenApp: (() -> Unit)?)

    /**
     * The visualizer behind the dashboard's media card; nothing when it's off. [ownCard]: the
     * dashboard's visualizer card, which shows it whatever the media card's setting.
     */
    @Composable
    fun CardVisual(modifier: Modifier, ownCard: Boolean = false, channel: net.prototux.aare.audio.Mix = net.prototux.aare.audio.Mix.MONO, bars: String? = null) {}

    /** A media view wants the whole car screen, rail included (the full-screen visualizer): show [FullScreen] over everything. */
    val fullScreen: Boolean get() = false
    fun exitFullScreen() {}
    /** Opens [FullScreen] when it's allowed (switched on, parked or passenger mode); false if it isn't. */
    fun enterFullScreen(driving: Boolean): Boolean = false

    /** The whole-screen view while [fullScreen]; any tap leaves it. The host routes Back and the knob to [exitFullScreen]. */
    @Composable
    fun FullScreen(driving: Boolean, modifier: Modifier) {}

    /** Disconnects everything. */
    fun release()
}
