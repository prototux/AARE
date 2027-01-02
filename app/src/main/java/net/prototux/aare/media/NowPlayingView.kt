package net.prototux.aare.media

import android.os.SystemClock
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.SliderColors
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.CoverWash
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.PlayShape
import net.prototux.aare.ui.theme.ProgressLook
import net.prototux.aare.ui.theme.running
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.CoverColors
import net.prototux.aare.ui.car.CoverPicture
import net.prototux.aare.ui.car.PlayKey
import net.prototux.aare.ui.car.SkinButton
import net.prototux.aare.ui.car.TrackProgress
import net.prototux.aare.ui.car.TrackTime
import net.prototux.aare.ui.car.carAdjustable
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.icon
import net.prototux.aare.ui.car.plain
import net.prototux.aare.ui.car.rememberOneColor
import net.prototux.aare.ui.car.rememberTonedScheme
import net.prototux.aare.ui.car.skinTitle

/**
 * Now playing: big art, title/artist/album, progress (seekable when the app allows it), transport
 * buttons, the app's extra buttons and a queue button. Side by side in landscape, stacked in portrait.
 * With the visualizer on, its bars rise behind the title and progress, and a button on the art
 * opens it on the whole screen (parked, or in passenger mode: [driving] is false then).
 */
@Composable
internal fun NowPlayingView(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, driving: Boolean, floatingBar: Boolean = false, setView: (MediaView) -> Unit) {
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
        LaunchedEffect(Unit) {
            delay(4_000)
            waited = true
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            state.error?.let { ErrorCard(it, Modifier.fillMaxWidth().padding(16.dp)) }
            Placeholder(if (waited) stringResource(R.string.media_nothing_playing) else stringResource(R.string.media_starting), loading = !waited && state.error == null,
                modifier = Modifier.weight(1f), icon = Icons.Rounded.MusicNote)
            if (waited) {
                Pill(stringResource(R.string.media_action_browse), selected = true, onClick = { setView(MediaView.BROWSE) }, icon = Icons.Rounded.LibraryMusic)
                Spacer(Modifier.height(32.dp))
            }
        }
        return
    }
    val player: @Composable () -> Unit = { Player(hub, source, state, info, driving, floatingBar, playFocus, setView) }
    if (LocalCarSkin.current.cover.wash == CoverWash.TONE) CoverColors(rememberTonedScheme(info.art), player) else player()
}

/** [NowPlayingView] with a track loaded. */
@Composable
private fun Player(
    hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, info: PlaybackInfo, driving: Boolean, floatingBar: Boolean, playFocus: FocusRequester,
    setView: (MediaView) -> Unit,
) {
    val look = LocalCarSkin.current.cover
    val filter = if (look.oneColor) rememberOneColor() else null
    Box(Modifier.fillMaxSize()) {
        // a soft backdrop of the art, fading into the background
        // While driving there's no visual at all: the plain player, its controls always there.
        val visualOn = NowPlayingVisuals.onNowPlaying(hub.settings.visualizer.nowPlayingVisual, driving) != null
        if (info.art != null && (!visualOn || hub.settings.visualizer.visualizerArtBackground)) {
            PlayerBackground(info.art, look, filter)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            val plan = rememberPlayerPlan(look, maxWidth, maxHeight)
            val stacked = plan.cover != PlayerCover.SIDE
            val settings = hub.settings
            @Suppress("UNUSED_EXPRESSION") hub.visualSettings // recompose when they change
            val visual = NowPlayingVisuals.onNowPlaying(settings.visualizer.nowPlayingVisual, driving)
            // The bars behind the details, and the full-screen button once there's sound to show.
            var frames by remember { mutableStateOf<SpectrumFrames?>(null) }
            val strip: @Composable (Modifier) -> Unit = { mod ->
                if (visual != null) BoxWithConstraints(mod) {
                    val f = rememberSpectrumFrames(
                        bandsFor(maxWidth), stereo = false, running = info.playing && !hub.visualFullScreen,
                        delayMs = { settings.visualizer.visualizerDelayMs }, verboseLog = settings.app.verboseProtocolLog, fallDbPerSec = fallDbPerSec(settings),
                    )
                    LaunchedEffect(f) { frames = f }
                    if (f.hasSound) visual.Content(f, stereo = false, style = visualStyle(settings), modifier = Modifier.fillMaxSize())
                }
            }
            // Without bars here to tell, the button shows while it plays.
            val showFullScreen = settings.visualizer.visualizerFullScreen && !driving && (if (visual != null) frames?.hasSound == true else info.playing)
            val fullScreen: @Composable (Modifier) -> Unit = { mod ->
                if (showFullScreen) {
                    CircleButton(Icons.Rounded.Fullscreen, stringResource(R.string.visualizer_full_screen), onClick = { hub.visualFullScreen = true },
                        modifier = mod.background(Color.Black.copy(alpha = 0.35f), CircleShape))
                }
            }
            val art: @Composable (Modifier) -> Unit = { mod ->
                Box(mod) {
                    CoverPicture(info.art, Modifier.fillMaxSize(), MaterialTheme.shapes.large, filter)
                    fullScreen(Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (stacked) {
                    when (plan.cover) {
                        PlayerCover.ROW -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { PlayerCoverRow(hub, state, info, plan.size, filter) }
                        PlayerCover.NONE -> Spacer(Modifier.weight(1f))
                        else -> art(Modifier.weight(1f, fill = false).sizeIn(maxWidth = 420.dp).aspectRatio(1f))
                    }
                    Spacer(Modifier.height(20.dp))
                    // matchParentSize: the bars take the details' height, without measuring them twice.
                    Box(Modifier.fillMaxWidth()) {
                        strip(Modifier.matchParentSize())
                        Column(Modifier.fillMaxWidth()) { Details(state, info, source, centred = plan.centred, short = plan.cover == PlayerCover.ROW) }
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
                    Spacer(Modifier.height(12.dp))
                    Controls(hub, source, state, setView, playFocus)
                }
            }
            // Without a picture of its own to sit on, in the corner, under the library button where that floats there.
            if (plan.cover == PlayerCover.ROW || plan.cover == PlayerCover.NONE) {
                fullScreen(Modifier.align(Alignment.TopEnd).padding(top = if (floatingBar) LocalCarDimens.current.touchTarget + 8.dp else 0.dp))
            }
        }
    }
}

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
        val look = LocalCarSkin.current.play
        val play = playerKeys(look, maxWidth, touch, ISLAND_PLAY_SIZE).play
        // A button that isn't round is as high as the pill it sits in.
        val playHeight = if (look.shape == PlayShape.ROUND) ISLAND_PLAY_SIZE else touch + 8.dp
        val slots = ((maxWidth - play - touch * 2) / touch).toInt() - (if (hasQueue) 1 else 0)
        val row = transportRow(state.actions, slots, state.canPrevious, state.canNext, state.reservePrevious, state.reserveNext)
        Island(
            unfold = { unfold.value }, rise = { rise.value }, fromTop = false,
            modifier = Modifier.padding(bottom = 4.dp), pillHeight = touch + 8.dp, centerSize = playHeight,
            pillColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
            start = {
                row.left.forEach { ActionButton(hub, it, touch) }
                PreviousButton(hub, source, state, row.previous, touch)
            },
            center = { PlayPauseButton(hub, source, state, play, playHeight, playFocus) },
            end = {
                NextButton(hub, source, state, row.next, touch)
                row.right.forEach { ActionButton(hub, it, touch) }
                if (hasQueue) QueueButton(touch, setView)
            },
        )
    }
}

private const val ISLAND_FADE_MS = 4_000L

/**
 * Title, artist, album and progress. [textEnd]: room kept at the end of the text only (the progress runs the full width).
 * [centred]: under a cover in the middle. [short]: one line for the title, no album, and the times beside the progress.
 */
@Composable
private fun Details(state: SourceState, info: PlaybackInfo, source: PlaybackSource, textEnd: Dp = 0.dp, centred: Boolean = false, short: Boolean = false) {
    val align = if (centred) TextAlign.Center else null
    Column(if (centred) Modifier.fillMaxWidth() else Modifier.padding(end = textEnd), horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) {
        state.error?.let {
            ErrorCard(it, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        Text(skinTitle(info.title), style = MaterialTheme.typography.headlineMedium, maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = align)
        if (info.artist.isNotEmpty()) {
            Text(skinTitle(info.artist), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
        }
        if (info.album.isNotEmpty() && !short) {
            Text(skinTitle(info.album), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
        }
    }
    Spacer(Modifier.height(16.dp))
    Progress(info, state.canSeek, timesBeside = short, source::seekTo)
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
        val look = LocalCarSkin.current.play
        val keys = playerKeys(look, maxWidth, touch, PLAY_SIZE)
        val playHeight = if (look.shape == PlayShape.ROUND) PLAY_SIZE else touch
        val slots = ((maxWidth - keys.play - keys.other * 2) / keys.other).toInt() - (if (hasQueue) 1 else 0)
        val row = transportRow(state.actions, slots, state.canPrevious, state.canNext, state.reservePrevious, state.reserveNext)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            val play: @Composable () -> Unit = { PlayPauseButton(hub, source, state, keys.play, playHeight, playFocus) }
            val left: @Composable () -> Unit = { row.left.forEach { ActionButton(hub, it, keys.other) } }
            if (look.first) play() else left()
            PreviousButton(hub, source, state, row.previous, keys.other)
            if (!look.first) play()
            NextButton(hub, source, state, row.next, keys.other)
            if (look.first) left()
            row.right.forEach { ActionButton(hub, it, keys.other) }
            if (hasQueue) QueueButton(keys.other, setView)
        }
    }
}

/** Previous, or the app's button that takes its place ([transportRow]). */
@Composable
private fun PreviousButton(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, instead: CustomAction?, width: Dp) {
    if (instead != null) ActionButton(hub, instead, width)
    else PlayerKey(PlayKey.PREVIOUS, LocalCarSkin.current.play.icon(PlayKey.PREVIOUS, state.showPause), stringResource(R.string.media_action_previous),
        width, LocalCarDimens.current.touchTarget, enabled = state.canPrevious, onClick = source::previous)
}

/** Next, or the app's button that takes its place ([transportRow]). */
@Composable
private fun NextButton(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, instead: CustomAction?, width: Dp) {
    if (instead != null) ActionButton(hub, instead, width)
    else PlayerKey(PlayKey.NEXT, LocalCarSkin.current.play.icon(PlayKey.NEXT, state.showPause), stringResource(R.string.media_action_next),
        width, LocalCarDimens.current.touchTarget, enabled = state.canNext, onClick = source::next)
}

@Composable
private fun PlayPauseButton(hub: DefaultMediaHub, source: PlaybackSource, state: SourceState, width: Dp, height: Dp, playFocus: FocusRequester) {
    PlayerKey(PlayKey.PLAY, LocalCarSkin.current.play.icon(PlayKey.PLAY, state.showPause),
        stringResource(if (state.showPause) R.string.media_action_pause else R.string.media_action_play),
        width, height, Modifier.focusRequester(playFocus), ring = rememberPlayRing(state.info), onClick = { hub.pressed(source) })
}

@Composable
private fun QueueButton(width: Dp, setView: (MediaView) -> Unit) {
    PlayerKey(null, Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.media_queue_title), width, LocalCarDimens.current.touchTarget) { setView(MediaView.QUEUE) }
}

private val PLAY_SIZE = 96.dp
private val ISLAND_PLAY_SIZE = 100.dp
private const val PLAY_FOCUS_TRIES = 4
private const val PLAY_FOCUS_RETRY_MS = 100L

/** Position extrapolated from the last sample while playing; a slider when seeking is allowed. */
@Composable
private fun Progress(info: PlaybackInfo, canSeek: Boolean, timesBeside: Boolean, seekTo: (Long) -> Unit) {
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
    // Where the knob last sent it: shown, and stepped on from, until the player's position catches
    // up. Per track: a new one starts from its own position.
    val track = listOf(info.packageName, info.title, info.artist, info.album, info.durationMs)
    var stepTarget by remember(track) { mutableLongStateOf(-1L) }
    var steps by remember(track) { mutableIntStateOf(0) }
    LaunchedEffect(track, steps) {
        if (stepTarget < 0) return@LaunchedEffect
        delay(KNOB_SEEK_HOLD_MS)
        stepTarget = -1L
    }
    val shownPos = if (stepTarget >= 0) stepTarget else pos
    val look = LocalCarSkin.current.progress
    val color = LocalCarColors.current.running
    val bar: @Composable () -> Unit = {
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
            val value = if (dragging) dragValue else fraction
            // A touch drag takes over from a knob step still being shown.
            val onDrag: (Float) -> Unit = { dragging = true; dragValue = it; stepTarget = -1L }
            val onDragged = {
                seekTo((dragValue * info.durationMs).toLong())
                dragging = false
            }
            val place = Modifier.fillMaxWidth().height(48.dp).then(keys)
            // The ring around the play button can't be dragged: with it there's the plain slider too.
            if (look == ProgressLook.LINE || look == ProgressLook.RING) {
                Slider(value = value, onValueChange = onDrag, onValueChangeFinished = onDragged, modifier = place,
                    colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color))
            } else {
                // The theme's progress, with an unseen slider over it for the touches: a slider can't
                // be given another track in the same way in every version of the library.
                Box(contentAlignment = Alignment.Center) {
                    TrackProgress(look, { value }, moving = info.playing && !dragging && stepTarget < 0)
                    Slider(value = value, onValueChange = onDrag, onValueChangeFinished = onDragged, modifier = place, colors = UnseenSlider)
                }
            }
        } else if (!ringed()) {
            TrackProgress(look, { fraction }, moving = info.playing, line = 8.dp)
            if (!timesBeside) Spacer(Modifier.height(8.dp))
        }
    }
    val shown = if (dragging) (dragValue * info.durationMs).toLong() else shownPos
    val timeStyle = MaterialTheme.typography.labelMedium
    val timeColor = MaterialTheme.colorScheme.onSurfaceVariant
    if (timesBeside) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackTime(shown, timeStyle, timeColor)
            Box(Modifier.weight(1f).padding(horizontal = 16.dp)) { if (info.durationMs > 0) bar() }
            if (info.durationMs > 0) TrackTime(info.durationMs, timeStyle, timeColor)
        }
        return
    }
    if (info.durationMs > 0) bar()
    Row(Modifier.fillMaxWidth()) {
        TrackTime(shown, timeStyle, timeColor)
        Spacer(Modifier.weight(1f))
        if (info.durationMs > 0) TrackTime(info.durationMs, timeStyle, timeColor)
    }
}

private val UnseenSlider: SliderColors
    @Composable get() = SliderDefaults.colors(
        thumbColor = Color.Transparent, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
    )

/** How far one knob step moves the music on (or back). */
internal const val KNOB_SEEK_MS = 10_000L
/** How long a knob step's target stands in for the player's position (its reports lag the seek). */
private const val KNOB_SEEK_HOLD_MS = 1_500L

/** Where one knob [step] (+1 on, -1 back) from [fromMs] lands, kept within the track. */
internal fun knobSeekTarget(fromMs: Long, step: Int, durationMs: Long): Long =
    (fromMs + step * KNOB_SEEK_MS).coerceIn(0L, durationMs.coerceAtLeast(0L))

/** An app-defined button: its icon (tinted like ours) or, failing that, a short label. [width]: in a theme that shapes the buttons. */
@Composable
private fun ActionButton(hub: DefaultMediaHub, action: CustomAction, width: Dp) {
    val d = LocalCarDimens.current
    val look = LocalCarSkin.current.play
    val icon = rememberIcon(hub.art, action.icon, 96)
    val symbol: @Composable (Color) -> Unit = { ink ->
        if (icon != null) {
            Icon(icon.asImageBitmap(), action.label, tint = ink, modifier = Modifier.size(d.iconSize))
        } else {
            Text(action.label.take(6), style = MaterialTheme.typography.labelMedium, color = if (look.plain) Color.Unspecified else ink, maxLines = 1)
        }
    }
    if (!look.plain) {
        SkinButton(look, key = null, width, d.touchTarget, onClick = { action.run() }, symbol = symbol)
        return
    }
    Box(
        Modifier.size(d.touchTarget).clip(CircleShape).carClickable(CircleShape) { action.run() },
        contentAlignment = Alignment.Center,
    ) { symbol(MaterialTheme.colorScheme.onSurface) }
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
                    Text(skinTitle(entry.title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.subtitle.isNotEmpty()) {
                        Text(skinTitle(entry.subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The art's share of the height with a visual. */
private const val VISUAL_ART_HEIGHT = 0.75f
