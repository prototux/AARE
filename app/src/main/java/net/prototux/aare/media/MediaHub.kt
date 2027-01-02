package net.prototux.aare.media

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.session.MediaSession
import android.net.Uri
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
)

/** What came of [MediaHub.playSearch]. */
sealed interface SearchPlay {
    data class Plays(val info: PlaybackInfo) : SearchPlay
    data object NothingFound : SearchPlay
    /** The app has no search for others to use. */
    data object CantSearch : SearchPlay
    data object NotConnected : SearchPlay
    data object InCall : SearchPlay
}

/** One track of the playing app's queue. */
data class MediaQueueItem(
    val id: Long,
    val title: String,
    val subtitle: String,
    val current: Boolean,
    val art: Bitmap? = null,
    val artUri: Uri? = null,
    val artData: ByteArray? = null,
    val owner: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MediaQueueItem) return false
        return id == other.id && title == other.title && subtitle == other.subtitle && current == other.current &&
            art == other.art && artUri == other.artUri && artData.contentEquals(other.artData) && owner == other.owner
    }

    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + title.hashCode()
        r = 31 * r + subtitle.hashCode()
        r = 31 * r + current.hashCode()
        r = 31 * r + (art?.hashCode() ?: 0)
        r = 31 * r + (artUri?.hashCode() ?: 0)
        r = 31 * r + (artData?.contentHashCode() ?: 0)
        r = 31 * r + (owner?.hashCode() ?: 0)
        return r
    }
}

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

    /** Cached artwork for a queue item (or null if not in memory yet). */
    fun cachedArt(uri: Uri?, data: ByteArray?, owner: String?, maxPx: Int): Bitmap? = null

    /** Loads artwork for a queue item off the main thread and caches it; null when unavailable. */
    suspend fun loadArt(uri: Uri?, data: ByteArray?, owner: String?, maxPx: Int): Bitmap? = null

    /** Connects to [app] (if not already) and makes it the active one. */
    fun select(app: MediaApp)

    /**
     * Waits until the connection to the selected app is ready, at most [timeoutMs]. Also true when the app is
     * connected but its library did not load in time; false if it couldn't connect, there is none, or it timed out.
     * The default, for hubs without a connection to wait for, is false.
     */
    suspend fun awaitConnection(timeoutMs: Long): Boolean = false

    fun playPause()

    /**
     * [playPause], by the driver's own press rather than AARE's, followed up until the music plays: a player that takes
     * it and stays paused is asked once more ([PlayPress]), and with nothing loaded an app is started ([PlayerStart]).
     */
    fun playPausePressed() = playPause()

    /**
     * The sound is wanted for something else, or the drive is over: a [playPausePressed] the player has not
     * answered yet is no longer followed up. [pause] does this too; for where nothing plays that could be paused.
     */
    fun forgetPress() {}

    /** The app that [playPausePressed] starts when nothing is loaded: the one the host's media card names. */
    var startWith: () -> MediaApp?
        get() = { null }
        set(_) {}

    /**
     * Has [app] look for [query] and play what it finds, as the driver said it; back once it plays, or with the
     * reason why not. Takes as long as the app needs to start and search.
     */
    suspend fun playSearch(app: MediaApp, query: String): SearchPlay = SearchPlay.NotConnected

    fun next()
    fun previous()
    fun pause()

    /**
     * Full-screen UI for an app: browse tree (list/grid per content style), search, now playing.
     * [onShowVideo], when set, adds a "Show video" action to its top bar.
     */
    @Composable
    fun Screen(app: MediaApp, driving: Boolean, modifier: Modifier, onShowVideo: (() -> Unit)?)

    /** The now-playing view of a car app's own [session]. [onBrowse] returns to the app's library. */
    @Composable
    fun SessionPlayer(session: MediaSession.Token, driving: Boolean, modifier: Modifier, onBrowse: () -> Unit) {}

    /**
     * The visualizer behind the dashboard's media card; nothing when it's off. [ownCard]: the
     * dashboard's visualizer card, which shows it whatever the media card's setting.
     */
    @Composable
    fun CardVisual(modifier: Modifier, ownCard: Boolean = false, channel: net.prototux.aare.audio.Mix = net.prototux.aare.audio.Mix.MONO, bars: String? = null) {}

    /** Whether the visualizer behind the dashboard's media card is enabled in settings. */
    val cardVisualOn: Boolean get() = false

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
