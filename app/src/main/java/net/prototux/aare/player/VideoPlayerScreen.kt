package net.prototux.aare.player

import android.view.KeyEvent
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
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
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Island
import net.prototux.aare.media.Placeholder
import net.prototux.aare.media.formatTime
import net.prototux.aare.media.islandHide
import net.prototux.aare.media.islandShow
import net.prototux.aare.ui.theme.LocalCarDimens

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
    /** Channel list [item] came from, kept in [VideoSession] so expanding a floating live stream keeps stepping. */
    queue: List<VideoItem> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // The video's player lives in VideoSession, so it can carry on in the floating window or the
    // dashboard's card after this view goes.
    val session = VideoSession
    LaunchedEffect(item.uri) {
        session.open(context, item, settings, queue)
        session.mode = VideoSession.Mode.FULL
    }
    // Leaving this view (Back, or another app) while the video plays: it carries on in the floating
    // window. Paused or ended, it closes, keeping its place.
    // Keyed on nothing: a new item (the next live channel) replaces the video, it doesn't leave.
    // Only the last one on screen: when the app beside the video changes, the old pair of panes fades
    // out while the new one is up already, with a player in each. The old one's must not take the
    // video away from the new one.
    val current by rememberUpdatedState(item)
    DisposableEffect(Unit) {
        session.playersOnScreen++
        onDispose {
            session.playersOnScreen--
            if (session.playersOnScreen == 0 && session.item?.uri == current.uri && session.mode == VideoSession.Mode.FULL) {
                if (session.wantsToPlay) session.mode = VideoSession.Mode.FLOATING else session.close()
            }
        }
    }
    val player = session.player?.takeIf { session.item?.uri == item.uri }
    val playing = session.playing
    val position = session.position
    val duration = session.duration
    val error = session.error
    val buffering = player == null || session.buffering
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

    LaunchedEffect(session.ended) { if (session.ended > 0) controls = true }
    // Controls fade a few seconds after the last key, unless paused.
    LaunchedEffect(pokes, playing) {
        controls = true
        if (!playing) return@LaunchedEffect
        delay(CONTROLS_MS)
        controls = false
    }

    fun seek(ms: Long) {
        if (item.live) return
        session.seekBy(ms)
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
        if (item.live) return
        session.seekTo(ms)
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
    fun playPause() {
        session.playPause()
        pokes++
    }

    // Keyed on the player: the keys must drive this video's player, not a released one.
    val onStepLatest by rememberUpdatedState(onStep)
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
                    KeyEvent.KEYCODE_MEDIA_PLAY -> if (!down && session.press() != PlayPress.PAUSE) playPause()
                    KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> if (!down && session.wantsToPlay) { session.pause(); pokes++ }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> if (down) seek(-SEEK_MS)
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> if (down) seek(SEEK_MS)
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (!down) { if (current.live) onStepLatest?.invoke(-1) else seek(-BIG_SEEK_MS) }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> if (!down) { if (current.live) onStepLatest?.invoke(1) else seek(BIG_SEEK_MS) }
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
            error != null -> Placeholder(stringResource(R.string.video_error, error), loading = false, icon = Icons.Rounded.Movie)
            driving -> Placeholder(stringResource(R.string.video_paused_driving), loading = false, icon = Icons.Rounded.Movie)
            else -> {
                if (session.mode == VideoSession.Mode.FULL) {
                    SessionPicture(fit, zoomPct, Modifier.fillMaxSize(), onFillPct = { pct -> fillPct = pct })
                }
                if (buffering) Placeholder("", loading = true)
            }
        }
        // Back, play and forward (or channel step on live TV) float as an island that folds and
        // sinks away with the controls; the rest fades. The island stays put, so the row leaves its
        // room empty and VideoKnobOrder threads focus through it in on-screen order.
        val playFocus = remember { FocusRequester() }
        val knob = remember { VideoKnobOrder() }
        val hasSides = !item.live || onStep != null
        var islandSize by remember { mutableStateOf(IntSize.Zero) }
        AnimatedVisibility(controls || driving, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Controls(item, position, duration, syncMs, fit, if (zoomPct > 0) zoomPct else fillPct, onZoom = ::zoomBy, onBack = onClose, onSync = ::nudgeSync, onFit = ::nextFit,
                onSeekTo = ::seekTo, onScrub = ::scrub, onScrubbingChange = { pokes++ }, playFocus = playFocus, islandSize = islandSize, hasSides = hasSides, knob = knob)
        }
        VideoIsland(controls || driving, item.live, playing, onPlayPause = ::playPause, onSeek = ::seek, onStep = onStep,
            playFocus = playFocus, knob = knob,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).onSizeChanged { islandSize = it })
    }
}

@Composable
private fun Controls(
    item: VideoItem, position: Long, duration: Long, syncMs: Int, fit: VideoFit, zoomShown: Int, onZoom: (Int) -> Unit,
    onBack: () -> Unit, onSync: (Int) -> Unit, onFit: () -> Unit,
    onSeekTo: (Long) -> Unit, onScrub: (Int) -> Unit, onScrubbingChange: (Boolean) -> Unit,
    playFocus: FocusRequester, islandSize: IntSize, hasSides: Boolean, knob: VideoKnobOrder,
) {
    // Each time the controls come up, the knob starts on play/pause.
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
                SeekBar(position, duration, onSeekTo, onScrub, onScrubbingChange, Modifier.weight(1f).padding(horizontal = 12.dp))
                Text(if (duration > 0) formatTime(duration) else "--:--", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                // Picture size, on the left: pressing goes fit, zoom, stretch.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Rounded.AspectRatio, stringResource(R.string.video_fit_change), onClick = onFit,
                        modifier = if (fit == VideoFit.ZOOM) Modifier else knob.leftEndModifier(hasSides, playFocus))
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
                        CircleButton(Icons.Rounded.Add, stringResource(R.string.video_zoom_in), onClick = { onZoom(1) }, modifier = knob.leftEndModifier(hasSides, playFocus))
                    }
                }
                // The island's place (see VideoIsland), so the groups either side keep theirs.
                with(LocalDensity.current) { Spacer(Modifier.size(islandSize.width.toDp(), islandSize.height.toDp())) }
                // Sound sync, on the right: earlier, the offset, later.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Rounded.Remove, stringResource(R.string.video_sync_earlier), onClick = { onSync(-SYNC_STEP_MS) },
                        modifier = knob.syncStartModifier(hasSides, playFocus))
                    Column(Modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.video_sync_label), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                        Text(if (syncMs == 0) "0 ms" else "%+d ms".format(syncMs), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    CircleButton(Icons.Rounded.Add, stringResource(R.string.video_sync_later), onClick = { onSync(SYNC_STEP_MS) },
                        modifier = knob.syncEndModifier())
                }
            }
        }
    }
}

/**
 * Transport controls as a floating island: back 10 s / play / forward 10 s (or previous/next
 * channel on Live TV when a queue is present). Up while [shown]; otherwise the sides fold into
 * play and it sinks off the bottom, where touches can't hit it.
 */
@Composable
private fun VideoIsland(
    shown: Boolean,
    live: Boolean,
    playing: Boolean,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onStep: ((Int) -> Unit)?,
    playFocus: FocusRequester,
    knob: VideoKnobOrder,
    modifier: Modifier,
) {
    val touch = LocalCarDimens.current.touchTarget
    val hasSides = !live || onStep != null
    val unfold = remember { Animatable(if (shown) 1f else 0f) }
    val rise = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(shown) { if (shown) islandShow(rise, unfold) else islandHide(rise, unfold) }
    Island(
        unfold = { unfold.value }, rise = { rise.value }, fromTop = false, modifier = modifier,
        pillHeight = touch + 8.dp, centerSize = touch + 16.dp, pillColor = Color.Black.copy(alpha = 0.55f),
        start = {
            if (!live) CircleButton(Icons.Rounded.Replay10, stringResource(R.string.video_back_10), onClick = { onSeek(-SEEK_MS) }, modifier = knob.islandStartModifier())
            else if (onStep != null) CircleButton(Icons.Rounded.SkipPrevious, stringResource(R.string.live_tv_previous_channel), onClick = { onStep(-1) }, modifier = knob.islandStartModifier())
        },
        center = {
            CircleButton(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (playing) R.string.video_pause else R.string.video_play),
                onClick = onPlayPause,
                filled = true,
                size = touch + 16.dp,
                modifier = knob.centerModifier(hasSides, playFocus),
            )
        },
        end = {
            if (!live) CircleButton(Icons.Rounded.Forward10, stringResource(R.string.video_forward_10), onClick = { onSeek(SEEK_MS) }, modifier = knob.islandEndModifier())
            else if (onStep != null) CircleButton(Icons.Rounded.SkipNext, stringResource(R.string.live_tv_next_channel), onClick = { onStep(1) }, modifier = knob.islandEndModifier())
        },
    )
}

/**
 * The knob's way through the player's controls. The island is drawn apart from the rest (it floats
 * over them), so on its own the knob would reach it last; these put it in its place on screen:
 * picture size, then transport buttons, then sound sync.
 */
internal class VideoKnobOrder {
    val leftEnd = FocusRequester()
    val islandStart = FocusRequester()
    val islandEnd = FocusRequester()
    val syncStart = FocusRequester()

    /** The last control left of the island. */
    fun leftEndModifier(hasSides: Boolean, playFocus: FocusRequester): Modifier =
        Modifier.focusRequester(leftEnd).focusProperties { next = if (hasSides) islandStart else playFocus }

    /** The island's first side button. */
    fun islandStartModifier(): Modifier =
        Modifier.focusRequester(islandStart).focusProperties { previous = leftEnd }

    /** The island's center play/pause button. */
    fun centerModifier(hasSides: Boolean, playFocus: FocusRequester): Modifier =
        Modifier.focusRequester(playFocus).let {
            if (hasSides) it else it.focusProperties { previous = leftEnd; next = syncStart }
        }

    /** The island's last side button. */
    fun islandEndModifier(): Modifier =
        Modifier.focusRequester(islandEnd).focusProperties { next = syncStart }

    /** The first control right of the island (sound sync). */
    fun syncStartModifier(hasSides: Boolean, playFocus: FocusRequester): Modifier =
        Modifier.focusRequester(syncStart).focusProperties { previous = if (hasSides) islandEnd else playFocus }

    /**
     * The last control right of the island: stops Compose from stepping forward into the floating
     * [VideoIsland] (which is composed after [Controls]) in an infinite loop, letting [rotaryWrap]
     * wrap cleanly back to the top of the screen.
     */
    fun syncEndModifier(): Modifier = Modifier.focusProperties { next = FocusRequester.Cancel }
}

/**
 * The progress bar: knob-adjustable via [carAdjustable] (press Select to scrub by turning or
 * tilting left/right; press Select again or tilt up/down to leave it); a tap or drag seeks by touch.
 */
@Composable
private fun SeekBar(position: Long, duration: Long, onSeekTo: (Long) -> Unit, onScrub: (Int) -> Unit, onScrubbingChange: (Boolean) -> Unit, modifier: Modifier) {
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
            .carAdjustable(shape, onAdjustingChange = onScrubbingChange, onStep = onScrub)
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
internal const val BIG_SEEK_MS = 60_000L
private const val CONTROLS_MS = 4_000L
private const val SYNC_STEP_MS = 50
private const val SYNC_MAX_MS = 2_000

/** The knob's press and tilt (and a D-pad's keys): they work the on-screen buttons. */
private val KNOB_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
)

/**
 * The session's picture ([VideoSession]), [fit] and [zoomPct] as on the full player. Only one view
 * shows it at a time (the session's mode): the player draws into one surface.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SessionPicture(fit: VideoFit, zoomPct: Int, modifier: Modifier, overlay: Boolean = false, onFillPct: (Int) -> Unit = {}) {
    val player = VideoSession.player
    val ratio = VideoSession.ratio
    AndroidView(
        factory = { ctx -> VideoFrame(ctx, overlay) },
        update = { f ->
            f.ratio = ratio; f.fit = fit; f.zoomPct = zoomPct; f.onFillPct = onFillPct
            // A new player (another video or channel): the surface moves to it.
            if (f.tag !== player) {
                (f.tag as? androidx.media3.exoplayer.ExoPlayer)?.clearVideoSurfaceView(f.surface)
                player?.setVideoSurfaceView(f.surface)
                f.tag = player
            }
        },
        // Clears only if it's still this surface: the next view may already have taken the picture.
        onRelease = { f -> (f.tag as? androidx.media3.exoplayer.ExoPlayer)?.clearVideoSurfaceView(f.surface); f.tag = null },
        modifier = modifier,
    )
}
