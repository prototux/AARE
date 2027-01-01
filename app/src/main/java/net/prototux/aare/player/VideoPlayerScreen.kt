package net.prototux.aare.player

import android.view.KeyEvent
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import android.os.SystemClock
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.carAdjustable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Placeholder
import net.prototux.aare.media.formatTime

/**
 * Something the player can play: a content:// or http(s) URI, with a title for the screen. A
 * Jellyfin video also has its [jellyfinId]: the player asks the server how to play it (as it is,
 * or re-encoded to the bitrate cap) and falls back to [uri].
 */
data class VideoItem(val uri: String, val title: String, val subtitle: String? = null, val jellyfinId: String? = null, val liveChannelId: String? = null) {
    /** A Jellyfin Live TV channel: no end, no seeking, no carrying on where it was left. */
    val live: Boolean get() = liveChannelId != null
}

/**
 * A video on the car screen, with AARE's own player ([CarVideoPlayer]).
 *
 * The picture is for parked use only: while driving it is hidden behind a
 * notice and the sound carries on (a film becomes an audiobook). Knob: turning moves between the
 * on-screen buttons (back 10 s, play/pause, forward 10 s, the sound sync, the progress bar) and
 * pressing presses the one in focus. On the progress bar ([carAdjustable]), pressing Select starts
 * scrubbing — turning (or tilting left and right) steps 10 s a click, building up slowly while the
 * clicks keep coming (see scrub), and pressing Select again or tilting up/down leaves it; touch
 * taps or drags it. With the controls hidden, the first turn or press only shows them, focus on
 * play/pause. The car's media keys play, pause and seek. Back closes the video ([onClose]).
 *
 * Leaving the video, by Back or for another app, keeps its position ([VideosMemory]): opening it
 * again carries on from there.
 *
 * The picture is a [SurfaceView]: the car screen is a Presentation on a virtual display, so
 * SurfaceFlinger composites the video layer into the encoder's input like any window, without the
 * extra GPU copy a TextureView makes. A secure (DRM) surface would stay black there; nothing here
 * plays DRM content.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    runtime: CarRuntime, driving: Boolean, item: VideoItem, settings: Settings, onClose: () -> Unit,
    /** Next (+1) or previous (-1) channel, for live TV picked from a list. */
    onStep: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // One player per video: it's released when the video closes (below), never reused after that.
    val player = remember(item.uri) { CarVideoPlayer.create(context) }
    var playing by remember { mutableStateOf(false) }
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    /** Times play opened the video anew after an error ([PlayPress.REOPEN]). */
    var reopened by remember(item.uri) { mutableIntStateOf(0) }
    var buffering by remember { mutableStateOf(true) }
    /** Bumped on every key or touch: shows the controls for a while. */
    var pokes by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    var syncMs by remember { mutableIntStateOf(settings.videoSyncMs) }
    var fit by remember { mutableStateOf(VideoFit.of(settings.videoFit)) }
    /** Zoom in percent of the fitted picture, 0 for just filling the screen; [fillPct] is what that is now. */
    var zoomPct by remember { mutableIntStateOf(settings.videoZoomPct) }
    var fillPct by remember { mutableIntStateOf(100) }
    var lastScrub by remember { mutableLongStateOf(0L) }
    /** Clicks in a row the same way (each within [SCRUB_STREAK_MS] of the last): the step grows with it. */
    var scrubStreak by remember { mutableIntStateOf(0) }
    var scrubDir by remember { mutableIntStateOf(0) }

    DisposableEffect(item.uri) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0L)
                if (state == Player.STATE_ENDED) controls = true
            }
            override fun onPlayerError(e: PlaybackException) {
                // Live, paused for long enough that the server dropped what was paused on: back to live.
                if (item.live && e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    DiagLog.add("car video: fell behind the live stream, back to live")
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                error = e.errorCodeName
            }
        }
        player.addListener(listener)
        CarPlayerAudio.setActive(true)
        // Not the title: people post this log in issues.
        DiagLog.add("car video: playing ${when { item.liveChannelId != null -> "a Live TV channel"; item.jellyfinId != null -> "a Jellyfin video"; else -> "a video from the phone" }}")
        CarVideoPlayer.syncMs = settings.videoSyncMs
        onDispose {
            // Only once it started: a video closed while its stream was still being asked for keeps its place.
            if (player.currentMediaItem != null && !item.live) VideosMemory.save(item.uri, player.currentPosition, player.duration, player.playWhenReady, player.playbackState == Player.STATE_ENDED)
            player.removeListener(listener)
            player.release()
            CarPlayerAudio.setActive(false)
            CarPlayerAudio.setPlaying(false)
        }
    }
    // What to play: the URI, or for Jellyfin what the server says (the file, or a re-encode).
    LaunchedEffect(item.uri, reopened) {
        // Opened anew after an error: the server lets go of the old stream first (an IPTV account may allow only one).
        encodings.remove(player)?.let { stop -> withContext(Dispatchers.IO + NonCancellable) { runCatching(stop) } }
        // ... and carries on from where it stopped.
        val stoppedAt = if (player.currentMediaItem != null) player.currentPosition else VideosMemory.resumeAt(item.uri)
        var url = item.uri
        var hls = false
        var headers: Map<String, String>? = null
        val id = item.jellyfinId
        val liveId = item.liveChannelId
        val account = if (id != null || liveId != null) JellyfinAccount.load(settings) else null
        if (liveId != null) {
            if (account == null) { error = context.getString(R.string.videos_jellyfin_not_set_up); return@LaunchedEffect }
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            // A channel flip or Back while the server opens the stream: the opening runs to its end
            // (not cancellable), and if the screen has gone by then, withContext throws instead of
            // returning it, so the stream is closed here, or the account's stream slot stays taken.
            var justOpened: JellyfinLiveStream? = null
            val opened = try {
                withContext(Dispatchers.IO + NonCancellable) {
                    runCatching { client.openLiveStream(liveId, settings.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
                        .also { justOpened = it.getOrNull() }
                }
            } catch (e: CancellationException) {
                justOpened?.let { s -> Thread({ runCatching { client.closeLiveStream(s) } }, "jellyfin-stop").start() }
                throw e
            }
            val s = opened.getOrElse { e ->
                DiagLog.add("car video: Jellyfin couldn't open the channel: ${e.message}")
                error = if (e is PlainHttpRefused) e.userMessage(context) else e.message ?: e.javaClass.simpleName
                return@LaunchedEffect
            }
            // Closed with the video: an IPTV account often allows only one or two streams at once.
            encodings[player] = { client.closeLiveStream(s) }
            url = s.url
            hls = true
            LiveTvMemory.played(settings, liveId)
            DiagLog.add("car video: Jellyfin, ${s.note}")
        } else if (id != null && account != null) {
            val client = JellyfinClient(account)
            headers = client.playbackHeaders()
            val streamResult = withContext(Dispatchers.IO) {
                runCatching { client.stream(id, settings.jellyfinMaxKbps, java.util.Locale.getDefault().isO3Language) }
            }
            val refusal = streamResult.exceptionOrNull() as? PlainHttpRefused
            if (refusal != null) {
                error = refusal.userMessage(context)
                return@LaunchedEffect
            }
            streamResult
                .onSuccess { s ->
                    url = s.url
                    hls = s.playSessionId != null
                    DiagLog.add("car video: Jellyfin, ${s.note}")
                    s.playSessionId?.let { session -> encodings[player] = { runCatching { client.stopEncoding(session) } } }
                }
                .onFailure { DiagLog.add("car video: Jellyfin didn't say how to play it (${it.javaClass.simpleName}), playing the file as it is") }
            val urlCheck = withContext(Dispatchers.IO) {
                runCatching { HomeNetwork.requireHomeAddress(java.net.URL(url), account.allowLanHttp) }
            }
            val urlRefusal = urlCheck.exceptionOrNull() as? PlainHttpRefused
            if (urlRefusal != null) {
                error = urlRefusal.userMessage(context)
                return@LaunchedEffect
            }
        }
        val media = MediaItem.Builder().setUri(url).setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
        if (hls) media.setMimeType(MimeTypes.APPLICATION_M3U8)
        val h = headers
        if (h != null) {
            // Jellyfin: every request (playlists, segments, the file) carries the sign-in, so a
            // redirect is followed only on the same server (SameHostHttpDataSource).
            val http = SameHostHttpDataSource.Factory(h, java.net.URL(account?.server ?: url), account?.allowLanHttp == true)
            player.setMediaSource(DefaultMediaSourceFactory(http).createMediaSource(media.build()))
        } else player.setMediaItem(media.build())
        val resume = if (item.live) 0L else stoppedAt
        if (resume > 0) {
            player.seekTo(resume)
            DiagLog.add("car video: carrying on from ${formatTime(resume)}")
        }
        player.prepare()
        player.playWhenReady = item.live || reopened > 0 || VideosMemory.wasPlaying(item.uri)
    }
    // A server re-encode ends with the video.
    DisposableEffect(player) {
        onDispose { encodings.remove(player)?.let { stop -> Thread(stop, "jellyfin-stop").start() } }
    }
    // On the phone's speaker only when no car takes the sound.
    LaunchedEffect(player) { CarPlayerAudio.toCar.collect { player.volume = if (it) 0f else 1f } }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
            delay(500)
        }
    }
    // Controls fade a few seconds after the last key, unless paused.
    LaunchedEffect(pokes, playing) {
        controls = true
        if (!playing) return@LaunchedEffect
        delay(CONTROLS_MS)
        controls = false
    }

    fun seek(ms: Long) {
        if (item.live) return
        val d = player.duration
        val to = (player.currentPosition + ms).coerceAtLeast(0L).let { if (d > 0) it.coerceAtMost(d) else it }
        player.seekTo(to)
        position = to
        pokes++
    }
    /**
     * Scrubs [detents] knob clicks. The step builds up slowly while the clicks keep coming the
     * same way: 10 s for the first three, then 30 s for three, then 1 min for four, then 2 min.
     * A pause or a turn back starts again at 10 s.
     */
    fun scrub(detents: Int) {
        if (detents == 0) return
        val now = SystemClock.uptimeMillis()
        val dir = if (detents > 0) 1 else -1
        if (now - lastScrub > SCRUB_STREAK_MS || dir != scrubDir) scrubStreak = 0
        lastScrub = now
        scrubDir = dir
        var total = 0L
        repeat(kotlin.math.abs(detents)) {
            scrubStreak++
            total += when {
                scrubStreak <= 3 -> SEEK_MS
                scrubStreak <= 6 -> 30_000L
                scrubStreak <= 10 -> 60_000L
                else -> 120_000L
            }
        }
        seek(dir * total)
    }
    fun seekTo(ms: Long) {
        player.seekTo(ms.coerceAtLeast(0L))
        position = ms.coerceAtLeast(0L)
        pokes++
    }
    fun nudgeSync(ms: Int) {
        syncMs = (syncMs + ms).coerceIn(-SYNC_MAX_MS, SYNC_MAX_MS)
        settings.videoSyncMs = syncMs
        CarVideoPlayer.syncMs = syncMs
        pokes++
    }
    fun zoomBy(steps: Int) {
        zoomPct = nudgeZoom(zoomPct, fillPct, steps)
        settings.videoZoomPct = zoomPct
        pokes++
    }
    fun nextFit() {
        fit = fit.next()
        settings.videoFit = fit.id
        pokes++
    }
    fun press() = playPress(player.playWhenReady, ended = player.playbackState == Player.STATE_ENDED, heldBack = CarVideoPlayer.heldBack(player), failed = error != null)
    fun playPause() {
        when (press()) {
            PlayPress.PAUSE -> player.playWhenReady = false
            PlayPress.PLAY -> {
                // Live: play again means now, not where it was paused.
                if (item.live) player.seekToDefaultPosition()
                player.playWhenReady = true
            }
            PlayPress.REPLAY -> {
                if (item.live) player.seekToDefaultPosition() else player.seekTo(0)
                if (CarVideoPlayer.heldBack(player)) CarVideoPlayer.retakeFocus(player) else player.playWhenReady = true
            }
            PlayPress.RETAKE -> CarVideoPlayer.retakeFocus(player)
            PlayPress.REOPEN -> {
                error = null
                reopened++
            }
        }
        pokes++
    }

    // Keyed on the player: the keys must drive this video's player, not a released one.
    DisposableEffect(player) {
        val back: () -> Boolean = { onClose(); true }
        runtime.registerScreenBack(CarRuntime.VIDEOS_ID, back)
        val input = object : CarRuntime.CarScreenInput {
            override fun onKey(code: Int, down: Boolean, longPress: Boolean): Boolean {
                if (code in KNOB_KEYS) {
                    // Controls showing: the knob works the on-screen controls (carClickable / carAdjustable).
                    if (controls || driving) {
                        pokes++
                        return false
                    }
                    // Hidden: the first press or tilt only brings them back, with focus highlight visible.
                    CarFocusVisibility.keyInput = true
                    if (!down) pokes++
                    return true
                }
                when (code) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> if (!down) playPause()
                    KeyEvent.KEYCODE_MEDIA_PLAY -> if (!down && press() != PlayPress.PAUSE) playPause()
                    KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> if (!down && player.playWhenReady) { player.playWhenReady = false; pokes++ }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> if (down) seek(-SEEK_MS)
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (down) seek(SEEK_MS)
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (!down) { if (item.live) onStep?.invoke(-1) else seek(-BIG_SEEK_MS) }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> if (!down) { if (item.live) onStep?.invoke(1) else seek(BIG_SEEK_MS) }
                    else -> return false
                }
                return true
            }

            // Turning moves the focus (or scrubs when SeekBar is adjusting); with controls hidden it shows them first.
            override fun onRotary(delta: Int): Boolean {
                val shown = controls || driving
                if (!shown) CarFocusVisibility.keyInput = true
                pokes++
                return !shown
            }
        }
        runtime.screenInput = input
        onDispose {
            runtime.unregisterScreenBack(CarRuntime.VIDEOS_ID, back)
            if (runtime.screenInput === input) runtime.screenInput = null
        }
    }

    Box(modifier.background(Color.Black).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { pokes++ }) {
        when {
            error != null -> Placeholder(stringResource(R.string.video_error, error!!), loading = false, icon = Icons.Rounded.Movie)
            driving -> Placeholder(stringResource(R.string.video_paused_driving), loading = false, icon = Icons.Rounded.Movie)
            else -> {
                AndroidView(
                    factory = { ctx -> VideoFrame(ctx).also { player.setVideoSurfaceView(it.surface) } },
                    update = { it.ratio = ratio; it.fit = fit; it.zoomPct = zoomPct; it.onFillPct = { pct -> fillPct = pct } },
                    onRelease = { player.clearVideoSurfaceView(it.surface) },
                    modifier = Modifier.fillMaxSize(),
                )
                if (buffering) Placeholder("", loading = true)
            }
        }
        AnimatedVisibility(controls || driving, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Controls(item, playing, position, duration, syncMs, fit, if (zoomPct > 0) zoomPct else fillPct, onZoom = ::zoomBy, onBack = onClose, onPlayPause = ::playPause, onSeek = ::seek, onSync = ::nudgeSync, onFit = ::nextFit,
                onSeekTo = ::seekTo, onScrub = ::scrub, onStep = onStep)
        }
    }
}

@Composable
private fun Controls(
    item: VideoItem, playing: Boolean, position: Long, duration: Long, syncMs: Int, fit: VideoFit, zoomShown: Int, onZoom: (Int) -> Unit,
    onBack: () -> Unit, onPlayPause: () -> Unit, onSeek: (Long) -> Unit, onSync: (Int) -> Unit, onFit: () -> Unit,
    onSeekTo: (Long) -> Unit, onScrub: (Int) -> Unit, onStep: ((Int) -> Unit)?,
) {
    // Each time the controls come up, the knob starts on play/pause.
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back), onClick = onBack)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), maxLines = 1) }
            }
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (item.live) Row(verticalAlignment = Alignment.CenterVertically) {
                // No progress bar: a channel has no end to scrub to.
                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFE53935)))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.live_tv_live), color = Color.White, style = MaterialTheme.typography.labelLarge)
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(position), color = Color.White, style = MaterialTheme.typography.labelLarge)
                SeekBar(position, duration, onSeekTo, onScrub, Modifier.weight(1f).padding(horizontal = 12.dp))
                Text(if (duration > 0) formatTime(duration) else "--:--", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                // Picture size, on the left: pressing goes fit, zoom, stretch.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Rounded.AspectRatio, stringResource(R.string.video_fit_change), onClick = onFit)
                    Column(Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.video_fit_label), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                        Text(stringResource(when (fit) { VideoFit.FIT -> R.string.video_fit_fit; VideoFit.ZOOM -> R.string.video_fit_zoom; VideoFit.STRETCH -> R.string.video_fit_stretch }) +
                            (if (fit == VideoFit.ZOOM) " $zoomShown%" else ""),
                            color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    // Zoom: less and more, 5 % a press, for any shape of screen.
                    if (fit == VideoFit.ZOOM) {
                        CircleButton(Icons.Rounded.Remove, stringResource(R.string.video_zoom_out), onClick = { onZoom(-1) })
                        Spacer(Modifier.width(4.dp))
                        CircleButton(Icons.Rounded.Add, stringResource(R.string.video_zoom_in), onClick = { onZoom(1) })
                    }
                }
                // Live: the channels either side instead of seeking (when picked from a list).
                if (!item.live) CircleButton(Icons.Rounded.Replay10, stringResource(R.string.video_back_10), onClick = { onSeek(-SEEK_MS) })
                else if (onStep != null) CircleButton(Icons.Rounded.SkipPrevious, stringResource(R.string.live_tv_previous_channel), onClick = { onStep(-1) })
                Spacer(Modifier.width(24.dp))
                CircleButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (playing) R.string.video_pause else R.string.video_play),
                    onClick = onPlayPause, filled = true, modifier = Modifier.focusRequester(playFocus))
                Spacer(Modifier.width(24.dp))
                if (!item.live) CircleButton(Icons.Rounded.Forward10, stringResource(R.string.video_forward_10), onClick = { onSeek(SEEK_MS) })
                else if (onStep != null) CircleButton(Icons.Rounded.SkipNext, stringResource(R.string.live_tv_next_channel), onClick = { onStep(1) })
                // Sound sync, on the right: earlier, the offset, later.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Rounded.Remove, stringResource(R.string.video_sync_earlier), onClick = { onSync(-SYNC_STEP_MS) })
                    Column(Modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.video_sync_label), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                        Text(if (syncMs == 0) "0 ms" else "%+d ms".format(syncMs), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    CircleButton(Icons.Rounded.Add, stringResource(R.string.video_sync_later), onClick = { onSync(SYNC_STEP_MS) })
                }
            }
        }
    }
}

/**
 * The progress bar: knob-adjustable via [carAdjustable] (press Select to scrub by turning or
 * tilting left/right; press Select again or tilt up/down to leave it); a tap or drag seeks by touch.
 */
@Composable
private fun SeekBar(position: Long, duration: Long, onSeekTo: (Long) -> Unit, onScrub: (Int) -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val track = Color.White.copy(alpha = 0.3f)
    val fill = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    val highlight = focused && CarFocusVisibility.keyInput
    fun at(x: Float, width: Int) { if (duration > 0 && width > 0) onSeekTo((duration * (x / width).coerceIn(0f, 1f)).toLong()) }
    Canvas(
        modifier.height(32.dp).clip(shape)
            .onFocusChanged { focused = it.isFocused }
            .carAdjustable(shape, onStep = onScrub)
            .pointerInput(duration) { detectTapGestures { at(it.x, size.width) } }
            .pointerInput(duration) { detectHorizontalDragGestures { change, _ -> at(change.position.x, size.width) } },
    ) {
        val y = size.height / 2
        val inset = 12.dp.toPx()
        val w = size.width - 2 * inset
        val stroke = (if (highlight) 8.dp else 4.dp).toPx()
        drawLine(track, Offset(inset, y), Offset(inset + w, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(fill, Offset(inset, y), Offset(inset + w * fraction, y), strokeWidth = stroke, cap = StrokeCap.Round)
        if (highlight) drawCircle(Color.White, radius = 10.dp.toPx(), center = Offset(inset + w * fraction, y))
    }
}

/** What a press of play/pause does. */
internal enum class PlayPress {
    PAUSE, PLAY,
    /** Play again from the start. */
    REPLAY,
    /** Play on, taking the phone's sound back from the app that has it. */
    RETAKE,
    /** Open it anew after an error, and play on from where it stopped. */
    REOPEN,
}

/**
 * What a press of play/pause does now. The player's own "play when ready" ([playWhenReady]) isn't
 * enough: it stays on when a video [ended], and while another app's sound holds it back ([heldBack]:
 * the keyboard's voice typing can for a minute), and after an error ([failed]). Play means play then,
 * not pause.
 */
internal fun playPress(playWhenReady: Boolean, ended: Boolean, heldBack: Boolean, failed: Boolean): PlayPress = when {
    failed -> PlayPress.REOPEN
    ended -> PlayPress.REPLAY
    heldBack -> PlayPress.RETAKE
    playWhenReady -> PlayPress.PAUSE
    else -> PlayPress.PLAY
}

private const val SEEK_MS = 10_000L
/** Clicks closer together than this keep a scrub's step growing. */
private const val SCRUB_STREAK_MS = 700L
/** The server re-encodes running for a player, to end when it closes (main thread). */
private val encodings = HashMap<Player, () -> Unit>()
private const val BIG_SEEK_MS = 60_000L
private const val CONTROLS_MS = 4_000L
private const val SYNC_STEP_MS = 50
private const val SYNC_MAX_MS = 2_000

/** The knob's press and tilt (and a D-pad's keys): they work the on-screen buttons. */
private val KNOB_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
)
