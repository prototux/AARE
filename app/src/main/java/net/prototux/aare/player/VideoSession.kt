package net.prototux.aare.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.media.formatTime

/**
 * The one video on the car screen, shared by the views that can show it: the full player
 * ([VideoPlayerScreen], full screen or in a split pane), the floating window ([VideoFloating]) and
 * the dashboard's video card ([VideoCard]). [mode] says which of them has the picture; the others
 * show what's playing without it. It outlives the full player, so leaving that while the video
 * plays can carry on in the dashboard's card, or in the floating window if that is on (a setting, see
 * [placeAfterLeaving]), and the picture moves between the views without starting again. Works for local videos, Jellyfin VOD, and Jellyfin Live TV channels.
 *
 * Closing it ([close]) keeps a non-live video's place ([VideosMemory]), closes any server stream
 * or re-encode, and frees the player. Main thread.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal object VideoSession {
    enum class Mode { FULL, FLOATING, CARD }

    var item by mutableStateOf<VideoItem?>(null)
        private set
    /** The channel list the open video came from (for Live TV next/previous when expanding back). */
    var queue: List<VideoItem> = emptyList()
    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var mode by mutableStateOf(Mode.FULL)
    var playing by mutableStateOf(false)
        private set
    /** Width over height of the picture. */
    var ratio by mutableFloatStateOf(16f / 9f)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var buffering by mutableStateOf(true)
        private set
    /** Bumped when the video reaches its end, so the views bring their controls up. */
    var ended by mutableIntStateOf(0)
        private set

    /** Dashboard video cards on screen now: the floating window can dock into one. */
    var cardsOnScreen by mutableIntStateOf(0)

    /** Full players on screen now: two while one app beside the video fades into another (see [VideoPlayerScreen]). */
    var playersOnScreen = 0

    private val main = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var listener: Player.Listener? = null
    /** A Jellyfin re-encode or Live TV stream to close on the server when the video closes. */
    private var stopEncoding: (() -> Unit)? = null
    /** Opens the same video anew after an error ([PlayPress.REOPEN]). */
    private var reopen: (() -> Unit)? = null

    /** Plays [item], or keeps playing it if it's the one already open. One that failed is opened anew, where it stopped. */
    fun open(context: Context, item: VideoItem, settings: Settings, queue: List<VideoItem> = this.queue) {
        if (this.item?.uri == item.uri && player != null && error == null) {
            if (queue.isNotEmpty()) this.queue = queue
            return
        }
        close()
        val appContext = context.applicationContext
        val p = CarVideoPlayer.create(appContext)
        this.item = item
        this.queue = queue
        player = p
        playing = false
        ratio = 16f / 9f
        position = 0L
        duration = 0L
        error = null
        buffering = true
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) duration = p.duration.coerceAtLeast(0L)
                if (state == Player.STATE_ENDED) ended++
            }
            override fun onPlayerError(e: PlaybackException) {
                // Live, paused for long enough that the server dropped what was paused on: back to live.
                if (item.live && e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    DiagLog.add("car video: fell behind the live stream, back to live")
                    p.seekToDefaultPosition()
                    p.prepare()
                    return
                }
                error = e.errorCodeName
            }
        }
        p.addListener(l)
        listener = l
        CarPlayerAudio.setActive(true)
        // Not the title: people post this log in issues.
        DiagLog.add("car video: playing ${when { item.liveChannelId != null -> "a Live TV channel"; item.jellyfinId != null -> "a Jellyfin video"; else -> "a video from the phone" }}")
        CarVideoPlayer.syncMs = settings.videos.videoSyncMs
        val s = MainScope()
        scope = s
        var preparing = s.launch { prepare(appContext, p, item, settings, again = false) }
        reopen = {
            preparing.cancel()
            preparing = s.launch { prepare(appContext, p, item, settings, again = true) }
        }
        // On the phone's speaker only when no car takes the sound.
        s.launch { CarPlayerAudio.toCar.collect { p.volume = if (it) 0f else 1f } }
        s.launch {
            while (true) {
                position = p.currentPosition.coerceAtLeast(0L)
                if (p.duration > 0) duration = p.duration
                delay(500)
            }
        }
    }

    /**
     * What to play: the URI, or for Jellyfin / Live TV what the server says (the file, or a
     * re-encode). [again]: opened anew after an error, so it plays on from where it stopped.
     */
    private suspend fun prepare(context: Context, p: ExoPlayer, item: VideoItem, settings: Settings, again: Boolean) {
        // The server lets go of the old stream first (an IPTV account may allow only one).
        stopEncoding?.let { stop ->
            stopEncoding = null
            withContext(Dispatchers.IO + NonCancellable) { runCatching(stop) }
        }
        val stoppedAt = if (p.currentMediaItem != null) p.currentPosition else VideosMemory.resumeAt(item.uri)
        var url = item.uri
        var hls = false
        var headers: Map<String, String>? = null
        val id = item.jellyfinId
        val liveId = item.liveChannelId
        val account = if (id != null || liveId != null) JellyfinAccount.load(settings) else null
        if (liveId != null) {
            if (account == null) { error = context.getString(R.string.videos_jellyfin_not_set_up); return }
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            // A channel flip or close while the server opens the stream: the opening runs to its end
            // (not cancellable), and if this session was closed meanwhile, close the stream on a thread
            // so the account's IPTV stream slot isn't leaked.
            var justOpened: JellyfinLiveStream? = null
            val opened = try {
                withContext(Dispatchers.IO + NonCancellable) {
                    runCatching { client.openLiveStream(liveId, settings.videos.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
                        .also { justOpened = it.getOrNull() }
                }
            } catch (e: CancellationException) {
                justOpened?.let { s -> Thread({ runCatching { client.closeLiveStream(s) } }, "jellyfin-stop").start() }
                throw e
            }
            val s = opened.getOrElse { e ->
                DiagLog.add("car video: Jellyfin couldn't open the channel: ${e.message}")
                error = if (e is PlainHttpRefused) e.userMessage(context) else e.message ?: e.javaClass.simpleName
                return
            }
            if (player !== p) {
                Thread({ runCatching { client.closeLiveStream(s) } }, "jellyfin-stop").start()
                return
            }
            // Closed with the video: an IPTV account often allows only one or two streams at once.
            stopEncoding = { runCatching { client.closeLiveStream(s) } }
            url = s.url
            hls = true
            LiveTvMemory.played(settings, liveId)
            DiagLog.add("car video: Jellyfin, ${s.note}")
        } else if (id != null && account != null) {
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            val streamResult = withContext(Dispatchers.IO) {
                runCatching { client.stream(id, settings.videos.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
            }
            if (player !== p) return
            val refusal = streamResult.exceptionOrNull() as? PlainHttpRefused
            if (refusal != null) {
                error = refusal.userMessage(context)
                return
            }
            streamResult
                .onSuccess { st ->
                    url = st.url
                    hls = st.playSessionId != null
                    DiagLog.add("car video: Jellyfin, ${st.note}")
                    st.playSessionId?.let { session -> stopEncoding = { runCatching { client.stopEncoding(session) } } }
                }
                .onFailure { DiagLog.add("car video: Jellyfin didn't say how to play it (${it.javaClass.simpleName}), playing the file as it is") }
            val urlCheck = withContext(Dispatchers.IO) {
                runCatching { HomeNetwork.requireHomeAddress(java.net.URL(url), account.allowLanHttp) }
            }
            if (player !== p) return
            val urlRefusal = urlCheck.exceptionOrNull() as? PlainHttpRefused
            if (urlRefusal != null) {
                error = urlRefusal.userMessage(context)
                return
            }
        }
        if (player !== p) return
        val media = MediaItem.Builder().setUri(url).setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
        if (hls) media.setMimeType(MimeTypes.APPLICATION_M3U8)
        val h = headers
        if (h != null) {
            // Jellyfin: every request (playlists, segments, the file) carries the sign-in, so a
            // redirect is followed only on the same server (SameHostHttpDataSource).
            val http = SameHostHttpDataSource.Factory(h, java.net.URL(account?.server ?: url), account?.allowLanHttp == true)
            p.setMediaSource(DefaultMediaSourceFactory(http).createMediaSource(media.build()))
        } else p.setMediaItem(media.build())
        val resume = if (item.live) 0L else stoppedAt
        if (resume > 0) {
            p.seekTo(resume)
            DiagLog.add("car video: carrying on from ${formatTime(resume)}")
        }
        p.prepare()
        p.playWhenReady = item.live || again || VideosMemory.wasPlaying(item.uri)
    }

    /** Stops the video, keeping its place (for non-live items), and frees the player. */
    fun close() {
        val p = player ?: return
        val it = item
        scope?.cancel()
        scope = null
        reopen = null
        // Only once it started: a video closed while its stream was still being asked for keeps its place.
        if (it != null && p.currentMediaItem != null && !it.live) {
            VideosMemory.save(it.uri, p.currentPosition, p.duration, p.playWhenReady, p.playbackState == Player.STATE_ENDED)
        }
        listener?.let(p::removeListener)
        listener = null
        p.release()
        stopEncoding?.let { stop -> Thread(stop, "jellyfin-stop").start() }
        stopEncoding = null
        CarPlayerAudio.setActive(false)
        CarPlayerAudio.setPlaying(false)
        player = null
        item = null
        queue = emptyList()
        playing = false
        mode = Mode.FULL
        DiagLog.add("car video: closed")
    }

    /** Whether the video is meant to play (playing, or about to once it has loaded). */
    val wantsToPlay: Boolean get() = player?.let { playsOn(it.playWhenReady, ended = it.playbackState == Player.STATE_ENDED, failed = error != null) } == true

    /** What a press of play/pause does now ([playPress]), or null with no video open. */
    fun press(): PlayPress? = player?.let { p ->
        playPress(p.playWhenReady, ended = p.playbackState == Player.STATE_ENDED, heldBack = CarVideoPlayer.heldBack(p), failed = error != null)
    }

    fun playPause() {
        val p = player ?: return
        val live = item?.live == true
        when (press()) {
            PlayPress.PAUSE -> p.playWhenReady = false
            PlayPress.PLAY -> {
                // Live: play again means now, not where it was paused.
                if (live) p.seekToDefaultPosition()
                p.playWhenReady = true
            }
            PlayPress.REPLAY -> {
                if (live) p.seekToDefaultPosition() else p.seekTo(0)
                if (CarVideoPlayer.heldBack(p)) CarVideoPlayer.retakeFocus(p) else p.playWhenReady = true
            }
            PlayPress.RETAKE -> CarVideoPlayer.retakeFocus(p)
            PlayPress.REOPEN -> {
                error = null
                reopen?.invoke()
            }
            null -> Unit
        }
    }

    fun pause() { player?.playWhenReady = false }

    /**
     * The full player or the dashboard's card left the screen. If it was the last one showing the
     * video, the video moves on or closes ([placeAfterLeaving]). Decided once this frame is done: the
     * same change can bring another (the dashboard laid out anew, its card in another place).
     */
    fun onViewGone(settings: Settings) {
        main.post {
            val gone = when (mode) {
                Mode.FULL -> playersOnScreen == 0
                Mode.CARD -> cardsOnScreen == 0
                Mode.FLOATING -> false
            }
            if (player == null || !gone) return@post
            val place = placeAfterLeaving(wantsToPlay, cardOnScreen = cardsOnScreen > 0, window = settings.videos.videoSmallWindow)
            if (place != null) mode = place else close()
        }
    }

    /** The small window was switched off: a video in it stops, keeping its place. */
    fun closeWindow() { if (mode == Mode.FLOATING) close() }

    /** Seeks to [ms] from the start, within the video. Ignored for Live TV. */
    fun seekTo(ms: Long) {
        if (item?.live == true) return
        val p = player ?: return
        val d = p.duration
        val to = ms.coerceAtLeast(0L).let { if (d > 0) it.coerceAtMost(d) else it }
        p.seekTo(to)
        position = to
    }

    /**
     * The car's media keys while the video plays on in the floating window or the dashboard's card
     * (the full player takes them itself, while it's on screen; a key given one of these actions
     * comes here from there too). False when they aren't for the video ([videoTakesKeys]): then
     * they're the music's. [musicPlays]: the phone's own media does.
     */
    fun onMediaKey(context: Context, settings: Settings, code: Int, down: Boolean, musicPlays: Boolean): Boolean {
        if (!videoTakesKeys(mode.takeIf { player != null }, settings.videos.videoSmallWindow, videoPlays = press() == PlayPress.PAUSE, musicPlays)) return false
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> if (!down) playPause()
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!down && press() != PlayPress.PAUSE) playPause()
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> if (!down) pause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (!down) skip(context, settings, 1)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (!down) skip(context, settings, -1)
            else -> return false
        }
        return true
    }

    /** As the full player's next and previous keys: a minute on or back, or on Live TV the next or previous channel. */
    private fun skip(context: Context, settings: Settings, by: Int) {
        val now = item ?: return
        if (!now.live) { seekBy(by * BIG_SEEK_MS); return }
        val channels = queue
        val next = channelAfter(channels, now.uri, by) ?: return
        val place = mode
        open(context, next, settings, channels)
        mode = place
        // The Videos app left on the old channel: it comes back on this one.
        if (VideosMemory.stack.last() is VideoPage.Playing) VideosMemory.openPlaying(next, channels)
    }

    /** Seeks [ms] forward (back if negative). Ignored for Live TV. */
    fun seekBy(ms: Long) {
        if (item?.live == true) return
        player?.let { seekTo(it.currentPosition + ms) }
    }
}

/**
 * Where a video goes when the last view showing it leaves the screen; null: it closes, keeping its
 * place. Only one that plays on goes anywhere: to the dashboard's Video card if that is on screen
 * now, else to the small [window] if the user wants it (Settings.videos.videoSmallWindow).
 */
internal fun placeAfterLeaving(playsOn: Boolean, cardOnScreen: Boolean, window: Boolean): VideoSession.Mode? = when {
    !playsOn -> null
    cardOnScreen -> VideoSession.Mode.CARD
    window -> VideoSession.Mode.FLOATING
    else -> null
}

/**
 * Whether the car's media keys are for the video rather than the phone's music: while the video
 * plays, and while neither does, as the video is what's on screen. Not once something else plays and
 * the video is paused, or held back by it: that's what the driver hears.
 *
 * Only for a video in the dashboard's card, or with the small [window] on (Settings.videos.videoSmallWindow);
 * otherwise they go where they went before there was either. [mode]: where the video is, null with none open.
 */
internal fun videoTakesKeys(mode: VideoSession.Mode?, window: Boolean, videoPlays: Boolean, musicPlays: Boolean): Boolean =
    mode != null && (window || mode == VideoSession.Mode.CARD) && (videoPlays || !musicPlays)

/**
 * Whether a video goes on by itself. The player's own "play when ready" ([playWhenReady]) stays on
 * when the video [ended] or [failed]: there is nothing left to float then, only a black window.
 */
internal fun playsOn(playWhenReady: Boolean, ended: Boolean, failed: Boolean): Boolean = playWhenReady && !ended && !failed

/** The channel [by] places after the one at [uri] in [channels], round and round; null with no other. */
internal fun channelAfter(channels: List<VideoItem>, uri: String, by: Int): VideoItem? {
    if (channels.size < 2) return null
    val at = channels.indexOfFirst { it.uri == uri }.coerceAtLeast(0)
    return channels[(at + by).mod(channels.size)]
}
