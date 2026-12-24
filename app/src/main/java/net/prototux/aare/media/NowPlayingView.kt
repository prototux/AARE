package net.prototux.aare.media

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.carAdjustable
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.outOfFocus
import kotlin.math.abs

/**
 * Now playing: big art, title/artist/album, progress (seekable when the app allows it), transport
 * buttons, the app's extra buttons and a queue button. Side by side in landscape, stacked where that
 * leaves no room for the text beside the art ([coverOnTop]).
 * With the visualizer on, its bars rise behind the title and progress, and a button on the art
 * opens it on the whole screen (parked, or in passenger mode: [driving] is false then).
 */
@Composable
internal fun NowPlayingView(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, driving: Boolean, floatingBar: Boolean = false, canBrowse: Boolean = true, setView: (MediaView) -> Unit) {
    // On a car with a knob, play/pause takes the focus when the track info is there, unless the knob
    // has moved since this opened (a few tries: the button comes in a frame or two later).
    val enteredAtMove = remember { CarFocusVisibility.knobMoves }
    val playFocus = remember { FocusRequester() }
    var playFocused by remember { mutableStateOf(false) }
    val hasInfo = state.info != null
    LaunchedEffect(hasInfo) {
        if (!hasInfo || playFocused) return@LaunchedEffect
        for (attempt in 0 until PLAY_FOCUS_TRIES) {
            if (attempt <= 1) withFrameNanos { } else delay(PLAY_FOCUS_RETRY_MS)
            if (!CarFocusVisibility.rotary || !CarFocusVisibility.keyInput || CarFocusVisibility.knobMoves != enteredAtMove) return@LaunchedEffect
            if (runCatching { playFocus.requestFocus() }.getOrDefault(false)) {
                playFocused = true
                return@LaunchedEffect
            }
        }
    }
    val info = state.info
    if (info == null) {
        // right after a tap the app needs a moment to resolve the item: wait before saying "nothing"
        var waited by remember { mutableStateOf(false) }
        var tries by remember { mutableIntStateOf(0) }
        LaunchedEffect(tries) {
            delay(4_000)
            waited = true
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            state.error?.let { ErrorCard(it, Modifier.fillMaxWidth().padding(16.dp)) }
            Placeholder(if (waited) stringResource(R.string.media_nothing_playing) else stringResource(R.string.media_starting), loading = !waited && state.error == null,
                modifier = Modifier.weight(1f), icon = Icons.Rounded.MusicNote)
            if (waited) {
                if (canBrowse) Pill(stringResource(R.string.media_action_browse), selected = true, onClick = { setView(MediaView.BROWSE) }, icon = Icons.Rounded.LibraryMusic)
                else Pill(stringResource(R.string.media_action_play), selected = true, onClick = { waited = false; tries++; source.playPause() }, icon = Icons.Rounded.PlayArrow)
                Spacer(Modifier.height(32.dp))
            }
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        // a soft backdrop of the art, fading into the background
        // While driving there's no visual at all: the plain player, its controls always there.
        val visualOn = NowPlayingVisuals.onNowPlaying(hub.settings.nowPlayingVisual, driving) != null
        if (info.art != null && (!visualOn || hub.settings.visualizerArtBackground)) {
            // The picture itself fades, not under the background's color, which is none in a glass theme: it ended in a hard line there.
            val fade = remember(floatingBar) { if (floatingBar) Brush.verticalGradient(0.12f to Color.Black, 1f to Color.Transparent)
                // Slowly from the top as well: under the page's header it began as a gray band.
                else Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black.copy(alpha = 0.2f), 0.3f to Color.Black.copy(alpha = 0.8f), 0.42f to Color.Black, 1f to Color.Transparent) }
            // Out of focus: sharp, its letters and lines showed beside the cover, like a second one behind it.
            val blurred = remember(info.art) { outOfFocus(info.art).asImageBitmap() }
            Image(blurred, null,
                Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(fade, blendMode = BlendMode.DstIn) },
                contentScale = ContentScale.Crop, alpha = 0.22f)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            val stacked = coverOnTop(maxWidth, maxHeight)
            val settings = hub.settings
            @Suppress("UNUSED_EXPRESSION") hub.visualSettings // recompose when they change
            val visual = NowPlayingVisuals.onNowPlaying(settings.nowPlayingVisual, driving)
            // The bars behind the details, and the full-screen button once there's sound to show.
            var frames by remember { mutableStateOf<SpectrumFrames?>(null) }
            val strip: @Composable (Modifier) -> Unit = { mod ->
                if (visual != null) BoxWithConstraints(mod) {
                    val f = rememberSpectrumFrames(
                        bandsFor(maxWidth), stereo = false, running = info.playing && !hub.visualFullScreen,
                        delayMs = { settings.visualizerDelayMs }, verboseLog = settings.verboseProtocolLog, fallDbPerSec = fallDbPerSec(settings),
                    )
                    LaunchedEffect(f) { frames = f }
                    if (f.hasSound) visual.Content(f, stereo = false, style = visualStyle(settings), modifier = Modifier.fillMaxSize())
                }
            }
            // Without bars here to tell, the button shows while it plays.
            val showFullScreen = settings.visualizerFullScreen && !driving && (if (visual != null) frames?.hasSound == true else info.playing)
            val art: @Composable (Modifier) -> Unit = { mod ->
                Box(mod) {
                    ArtBox(info.art, Icons.Rounded.MusicNote, Modifier.fillMaxSize(), MaterialTheme.shapes.large)
                    if (showFullScreen) {
                        CircleButton(Icons.Rounded.Fullscreen, stringResource(R.string.visualizer_full_screen), onClick = { hub.visualFullScreen = true },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape))
                    }
                }
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (stacked) {
                    // The cover in the middle of what is left over the rest, which lies at the bottom, in reach.
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { art(Modifier.sizeIn(maxWidth = 560.dp).aspectRatio(1f)) }
                    Spacer(Modifier.height(16.dp))
                    // matchParentSize: the bars take the details' height, without measuring them twice.
                    Box(Modifier.fillMaxWidth()) {
                        strip(Modifier.matchParentSize())
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { WideDetails(state, info, source) }
                    }
                } else if (visual != null) {
                    // The art a quarter smaller and the text level with its top; the bars fill the
                    // room below the progress down to the bottom, under the floating controls.
                    val wake = remember { IslandWake() }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().wakes(wake)) {
                        val artTop = maxHeight * (1f - VISUAL_ART_HEIGHT) / 2
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            art(Modifier.fillMaxHeight(VISUAL_ART_HEIGHT).aspectRatio(1f))
                            Spacer(Modifier.width(28.dp))
                            Column(Modifier.weight(1f).fillMaxHeight().padding(top = artTop)) {
                                // Room at the end of the text for the floating library button.
                                Details(state, info, source, textEnd = if (floatingBar) LocalCarDimens.current.touchTarget + 8.dp else 0.dp)
                                Spacer(Modifier.height(12.dp))
                                strip(Modifier.weight(1f).fillMaxWidth())
                            }
                        }
                        IslandControls(hub, source, state, setView, wake, wakeKey = info.title to info.playing, Modifier.align(Alignment.BottomCenter), playFocus)
                    }
                } else {
                    Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        art(Modifier.fillMaxHeight().aspectRatio(1f))
                        Spacer(Modifier.width(28.dp))
                        Column(Modifier.weight(1f)) { Details(state, info, source) }
                    }
                }
                if (stacked || visual == null) {
                    Spacer(Modifier.height(if (stacked) 4.dp else 12.dp))
                    Controls(hub, source, state, setView, playFocus)
                }
            }
        }
    }
}

/**
 * Whether the cover goes on top of the rest in a room of [width] x [height]: in portrait, and where the cover, as high
 * as the room, would leave the title and the progress a narrow strip beside it. That is so on a nearly square screen,
 * which a bar and a page's header make a little wider than high.
 */
internal fun coverOnTop(width: Dp, height: Dp): Boolean = height > width || height >= 480.dp && width - (height - PLAY_SIZE) < 360.dp

/** When the player was last touched, or the knob or a key used on it. */
private class IslandWake {
    var at by mutableLongStateOf(SystemClock.elapsedRealtime())
    fun now() { at = SystemClock.elapsedRealtime() }
}

/** Any touch, knob turn or key in this area wakes [wake]; nothing is consumed. */
private fun Modifier.wakes(wake: IslandWake): Modifier = this
    .onPreviewKeyEvent { wake.now(); false }
    .pointerInput(wake) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                wake.now()
            }
        }
    }

/**
 * The transport buttons as an island floating over the bars: the play button in the middle, bigger
 * than the pill around the others. A few seconds after [wake] (or [wakeKey] changing: a new track,
 * play or pause) the others fold into the play button and it drops away off the bottom; on the next
 * input it rises back and they unfold. Hidden, it's off the screen, so touches can't hit it.
 */
@Composable
private fun IslandControls(
    hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, setView: (MediaView) -> Unit,
    wake: IslandWake, wakeKey: Any?, modifier: Modifier, playFocus: FocusRequester,
) {
    val touch = LocalCarDimens.current.touchTarget
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(wakeKey) { wake.now() }
    // Any input anywhere on the car screen, also a knob turn or touch that lands outside the player.
    LaunchedEffect(CarFocusVisibility.inputAt) { if (CarFocusVisibility.inputAt != 0L) wake.now() }
    LaunchedEffect(wake.at) {
        awake = true
        delay(ISLAND_FADE_MS)
        awake = false
    }
    val unfold = remember { Animatable(1f) }
    val rise = remember { Animatable(1f) }
    LaunchedEffect(awake) {
        if (awake) islandShow(rise, unfold) else islandHide(rise, unfold)
    }
    BoxWithConstraints(modifier) {
        val hasQueue = state.queue.isNotEmpty()
        val slots = ((maxWidth - ISLAND_PLAY_SIZE - touch * 2) / touch).toInt() - (if (hasQueue) 1 else 0)
        val row = transportRow(state.actions, slots, state.canPrevious, state.canNext, state.reservePrevious, state.reserveNext)
        Island(
            unfold = { unfold.value }, rise = { rise.value }, fromTop = false,
            modifier = Modifier.padding(bottom = 4.dp), pillHeight = touch + 8.dp, centerSize = ISLAND_PLAY_SIZE,
            pillColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
            start = {
                row.left.forEach { ActionButton(hub, it) }
                row.previous?.let { ActionButton(hub, it) }
                    ?: CircleButton(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), onClick = source::previous, enabled = state.canPrevious)
            },
            center = {
                CircleButton(
                    if (state.showPause) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (state.showPause) R.string.media_action_pause else R.string.media_action_play),
                    onClick = source::playPause, filled = true, size = ISLAND_PLAY_SIZE,
                    modifier = Modifier.focusRequester(playFocus),
                )
            },
            end = {
                row.next?.let { ActionButton(hub, it) }
                    ?: CircleButton(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), onClick = source::next, enabled = state.canNext)
                row.right.forEach { ActionButton(hub, it) }
                if (hasQueue) CircleButton(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.media_queue_title), onClick = { setView(MediaView.QUEUE) })
            },
        )
    }
}

private const val ISLAND_FADE_MS = 4_000L

/** Title, artist, album and progress. [textEnd]: room kept at the end of the text only (the progress runs the full width). */
@Composable
private fun Details(state: SourceState, info: PlaybackInfo, source: PlaybackSource, textEnd: Dp = 0.dp) {
    Column(Modifier.padding(end = textEnd)) {
        state.error?.let {
            ErrorCard(it, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        Text(info.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (info.artist.isNotEmpty()) {
            Text(info.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (info.album.isNotEmpty()) {
            Text(info.album, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(16.dp))
    Progress(info, state.canSeek, source::seekTo)
}

/** The same under the cover, across the full width: two lines of text in the middle, and the progress with its times beside it. */
@Composable
private fun WideDetails(state: SourceState, info: PlaybackInfo, source: PlaybackSource) {
    state.error?.let {
        ErrorCard(it, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
    }
    Text(info.title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val by = listOf(info.artist, info.album).filter { it.isNotEmpty() }.distinct()
    if (by.isNotEmpty()) {
        Text(by.joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Progress(info, state.canSeek, source::seekTo, timesBeside = true)
}

/**
 * The transport row across the full width: previous / play-pause / next in the middle, the app's
 * own buttons split on both sides (and in an unusable skip button's place, see [transportRow]),
 * the queue at the end. Extra buttons are dropped when narrow.
 */
@Composable
private fun Controls(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, setView: (MediaView) -> Unit, playFocus: FocusRequester) {
    val touch = LocalCarDimens.current.touchTarget
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hasQueue = state.queue.isNotEmpty()
        val slots = ((maxWidth - PLAY_SIZE - touch * 2) / touch).toInt() - (if (hasQueue) 1 else 0)
        val row = transportRow(state.actions, slots, state.canPrevious, state.canNext, state.reservePrevious, state.reserveNext)
        // Play stays in the middle, also with fewer buttons on one side of it, if there is room for that.
        val (before, after) = row.left.size + 1 to row.right.size + (if (hasQueue) 2 else 1)
        val centered = PLAY_SIZE + touch * (2 * maxOf(before, after)) <= maxWidth
        val nothing: @Composable (Int) -> Unit = { n -> if (centered) repeat(n) { Spacer(Modifier.width(touch)) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            nothing(after - before)
            row.left.forEach { ActionButton(hub, it) }
            row.previous?.let { ActionButton(hub, it) }
                ?: CircleButton(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), onClick = source::previous, enabled = state.canPrevious)
            CircleButton(
                if (state.showPause) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(if (state.showPause) R.string.media_action_pause else R.string.media_action_play),
                onClick = source::playPause, filled = true, size = PLAY_SIZE,
                modifier = Modifier.focusRequester(playFocus),
            )
            row.next?.let { ActionButton(hub, it) }
                ?: CircleButton(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), onClick = source::next, enabled = state.canNext)
            row.right.forEach { ActionButton(hub, it) }
            if (hasQueue) CircleButton(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.media_queue_title), onClick = { setView(MediaView.QUEUE) })
            nothing(before - after)
        }
    }
}

private val PLAY_SIZE = 96.dp
private val ISLAND_PLAY_SIZE = 100.dp
private const val PLAY_FOCUS_TRIES = 4
private const val PLAY_FOCUS_RETRY_MS = 100L

/**
 * Position extrapolated from the last sample while playing; a slider when seeking is allowed. With [timesBeside]
 * the times are at its ends instead of under it, which leaves it the height of a finger.
 */
@Composable
private fun Progress(info: PlaybackInfo, canSeek: Boolean, seekTo: (Long) -> Unit, timesBeside: Boolean = false) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(info.playing, info.sampledAtMs) {
        now = SystemClock.elapsedRealtime()
        while (info.playing) {
            delay(500)
            now = SystemClock.elapsedRealtime()
        }
    }
    val raw = if (info.playing) info.positionMs + (now - info.sampledAtMs) else info.positionMs
    val pos = if (info.durationMs > 0) raw.coerceIn(0, info.durationMs) else raw.coerceAtLeast(0)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    // Where the knob or a finger last sent it: shown, and stepped on from, until the player's position catches
    // up. Per track: a new one starts from its own position.
    val track = listOf(info.packageName, info.title, info.artist, info.album, info.durationMs)
    var stepTarget by remember(track) { mutableLongStateOf(-1L) }
    var steps by remember(track) { mutableIntStateOf(0) }
    LaunchedEffect(track, steps) {
        if (stepTarget < 0) return@LaunchedEffect
        delay(SEEK_HOLD_MS)
        stepTarget = -1L
    }
    LaunchedEffect(info.sampledAtMs) { if (stepTarget >= 0 && abs(info.positionMs - stepTarget) < SEEK_ARRIVED_MS) stepTarget = -1L }
    val shownPos = if (stepTarget >= 0) stepTarget else pos
    val shown = if (dragging) (dragValue * info.durationMs).toLong() else shownPos
    val time: @Composable (Long) -> Unit = {
        Text(formatTime(it), style = if (timesBeside) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val bar: @Composable (Modifier) -> Unit = { modifier ->
        val fraction = shownPos.toFloat() / info.durationMs
        if (canSeek) {
            val barShape = RoundedCornerShape(24.dp)
            // On a car with a knob the bar works like the split divider (carAdjustable): a press starts
            // scrubbing, the turn (or a tilt along it) then steps 10 s, a press or a tilt across ends it.
            // Until the press, a tilt moves the focus on: the slider itself can't take the focus, so its
            // own arrow keys (a seek on every tilt) never fire. Without a knob, the slider is as before.
            val keys = if (CarFocusVisibility.rotary) {
                Modifier.clip(barShape).carAdjustable(barShape) { step ->
                    stepTarget = knobSeekTarget(if (stepTarget >= 0) stepTarget else pos, step, info.durationMs)
                    steps++
                    seekTo(stepTarget)
                }.focusProperties { canFocus = false }
            } else {
                Modifier
            }
            Slider(
                value = if (dragging) dragValue else fraction,
                // A touch drag takes over from a knob step still being shown.
                onValueChange = { dragging = true; dragValue = it; stepTarget = -1L },
                onValueChangeFinished = fun() {
                    if (!dragging) return
                    // It stays there meanwhile: back at the old place for a moment, it looked like it hadn't worked.
                    stepTarget = (dragValue * info.durationMs).toLong()
                    steps++
                    seekTo(stepTarget)
                    dragging = false
                },
                modifier = modifier.height(if (timesBeside) LocalCarDimens.current.touchTarget else 48.dp).then(keys),
            )
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = modifier.height(8.dp).clip(RoundedCornerShape(4.dp)))
        }
    }
    when {
        timesBeside && info.durationMs > 0 -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            time(shown)
            bar(Modifier.weight(1f))
            time(info.durationMs)
        }
        info.durationMs > 0 -> {
            bar(Modifier.fillMaxWidth())
            if (!canSeek) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                time(shown)
                time(info.durationMs)
            }
        }
        else -> time(shown)
    }
}

/** How far one knob step moves the music on (or back). */
internal const val KNOB_SEEK_MS = 10_000L
/** How long the place sought stands in for the player's position (its reports lag the seek), if it doesn't report from near there earlier. */
private const val SEEK_HOLD_MS = 1_500L
private const val SEEK_ARRIVED_MS = 2_000L

/** Where one knob [step] (+1 on, -1 back) from [fromMs] lands, kept within the track. */
internal fun knobSeekTarget(fromMs: Long, step: Int, durationMs: Long): Long =
    (fromMs + step * KNOB_SEEK_MS).coerceIn(0L, durationMs.coerceAtLeast(0L))

/** An app-defined button: its icon (tinted like ours) or, failing that, a short label. */
@Composable
private fun ActionButton(hub: DefaultMediaHub, action: CustomAction) {
    val d = LocalCarDimens.current
    val icon = rememberIcon(hub.art, action.icon, 96)
    Box(
        Modifier.size(d.touchTarget).clip(CircleShape).carClickable(CircleShape) { action.run() },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon.asImageBitmap(), action.label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(d.iconSize))
        } else {
            ButtonText(action.label.take(6), MaterialTheme.typography.labelMedium, LocalContentColor.current)
        }
    }
}

/** The play queue; tapping an entry jumps to it. */
@Composable
internal fun QueueView(source: PlaybackSource, state: SourceState, done: () -> Unit) {
    if (state.queue.isEmpty()) {
        Placeholder(stringResource(R.string.media_queue_empty), loading = false, icon = Icons.Rounded.LibraryMusic)
        return
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.queue.indexOfFirst { it.current }.coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        // keyed on the position too: buggy apps repeat queue ids, and duplicate keys crash the list
        itemsIndexed(state.queue, key = { i, entry -> "$i:${entry.id}" }) { _, entry ->
            val bg = if (entry.current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
            Row(
                Modifier.fillMaxWidth().heightIn(min = LocalCarDimens.current.touchTarget).clip(MaterialTheme.shapes.medium).background(bg)
                    .carClickable(MaterialTheme.shapes.medium) { source.skipTo(entry); done() }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    if (entry.current) Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.subtitle.isNotEmpty()) {
                        Text(entry.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The art's share of the height with a visual. */
private const val VISUAL_ART_HEIGHT = 0.75f
