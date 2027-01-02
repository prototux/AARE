package net.prototux.aare.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.CarKnobCapture
import net.prototux.aare.ui.car.carClickable
import net.prototux.aare.ui.car.rotaryArea
import net.prototux.aare.ui.car.splitScreenFits
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTouchScale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the floating window rests (a corner of the screen) and how big it is. Kept while AARE runs. */
internal object VideoFloatingPlace {
    var right by mutableStateOf(true)
    var bottom by mutableStateOf(true)
    /** 0 small, 1 medium, 2 large: see [SIZE_SHARES]. */
    var size by mutableIntStateOf(1)
    /** The knob is in the window, parked: holding it is for the window (on the picture, it moves it), not the dashboard's layout switch. */
    var holdMoves = false

    /** The corner as 0..3: top left, top right, bottom right, bottom left (clockwise, as the knob turns). */
    var corner: Int
        get() = when { !bottom && !right -> 0; !bottom -> 1; right -> 2; else -> 3 }
        set(v) { right = v == 1 || v == 2; bottom = v >= 2 }
}

/** Where the floating window can dock. */
internal enum class VideoDock {
    /** A split pane beside the app on screen. */
    BESIDE,
    /** The dashboard's video card. */
    CARD;

    companion object {
        /**
         * Where it can dock now: beside [appOnScreen] (null on the dashboard or the launcher), if
         * split screen is on ([splitOn]) and two panes fit in [contentWidth], or into the video card.
         * Too narrow for two panes, only the first is drawn: the video would play on unseen.
         */
        fun of(appOnScreen: String?, splitOn: Boolean, contentWidth: Dp, cardOnScreen: Boolean): VideoDock? = when {
            appOnScreen != null -> if (appOnScreen != CarRuntime.VIDEOS_ID && splitOn && splitScreenFits(contentWidth)) BESIDE else null
            cardOnScreen -> CARD
            else -> null
        }
    }
}

/** Result of stepping one detent in floating move mode: corner (0..3) and whether docking is highlighted. */
internal data class FloatingMoveStop(val corner: Int, val docking: Boolean)

/** Steps clockwise (+1) or counter-clockwise (-1) through the four corners and, when [canDock], the dock stop. */
internal fun nextFloatingStop(corner: Int, docking: Boolean, canDock: Boolean, delta: Int): FloatingMoveStop {
    val stops = if (canDock) 5 else 4
    val at = if (docking && canDock) 4 else corner.mod(4)
    val next = (at + delta).mod(stops)
    return if (next == 4) FloatingMoveStop(corner.mod(4), docking = true) else FloatingMoveStop(next, docking = false)
}

/**
 * Resting width (dp) of the floating window on a [maxWidthDp] × [maxHeightDp] usable area with
 * aspect [ratio] at preset [sizeIndex]. Never taller than the screen (e.g. a square video at Large
 * on a wide, short screen), and the minimum gives way on a narrow screen. The minimum is the
 * buttons' room, so it grows with them on a layout drawn smaller ([touchScale], LocalCarTouchScale).
 */
internal fun floatingRestWidthDp(maxWidthDp: Float, maxHeightDp: Float, ratio: Float, sizeIndex: Int, touchScale: Float = 1f): Float {
    val r = ratio.coerceIn(1f, 2.4f)
    val maxRestW = minOf(maxWidthDp * 0.6f, maxHeightDp * r).coerceAtLeast(0f)
    val share = SIZE_SHARES[sizeIndex.coerceIn(0, SIZE_SHARES.lastIndex)]
    return (maxWidthDp * share).coerceIn(minOf(MIN_WIDTH_DP * touchScale, maxRestW), maxRestW)
}

/**
 * Target width (dp): doubles when [expanded], capped to fit the usable area without overflowing either
 * axis. While [driving] the small size, whichever was picked, and it never grows: there's no picture
 * then, and what it covers may be the map.
 */
internal fun floatingTargetWidthDp(maxWidthDp: Float, maxHeightDp: Float, ratio: Float, sizeIndex: Int, expanded: Boolean, driving: Boolean = false, touchScale: Float = 1f): Float {
    val r = ratio.coerceIn(1f, 2.4f)
    if (driving) return floatingRestWidthDp(maxWidthDp, maxHeightDp, r, sizeIndex = 0, touchScale)
    val restW = floatingRestWidthDp(maxWidthDp, maxHeightDp, r, sizeIndex, touchScale)
    return if (expanded) minOf(restW * 2f, maxWidthDp * 0.75f, maxHeightDp * r).coerceAtLeast(0f) else restW
}

/**
 * The video in a small window floating over the car screen, after leaving the full player while it
 * plays ([VideoSession.Mode.FLOATING]), if that is on (Settings.videos.videoSmallWindow, off by default). It sits in a corner; dragged, it follows the finger and
 * settles in the nearest corner, or, let go against the left or right edge, docks ([onDock]: into
 * a split pane beside the app, or the dashboard's video card) when it can.
 *
 * A tap brings up its buttons for a few seconds and doubles its size (as does the knob moving into
 * it); it shrinks back when they go. A tap on the picture while it's big opens the full player
 * ([onExpand]). While driving the picture is hidden, as on the full player, and the sound carries on:
 * it's small then, with only pause and close, always there, and moves by touch alone.
 *
 * [insetStart], [insetEnd], [insetBottom]: room kept for the rail.
 */
@Composable
internal fun VideoFloating(
    driving: Boolean, onExpand: () -> Unit, onDock: () -> Boolean, modifier: Modifier,
    insetStart: Dp = 0.dp, insetEnd: Dp = 0.dp, insetBottom: Dp = 0.dp,
    /** Where it would dock now ("Dock beside the app", "Into the Video card"), or null when it can't. */
    dockLabel: String? = null,
) {
    val session = VideoSession
    val item = session.item ?: return
    val scope = rememberCoroutineScope()
    var wokeAt by remember { mutableLongStateOf(System.nanoTime()) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(wokeAt) {
        awake = true
        delay(FLOAT_BUTTONS_MS)
        awake = false
    }
    // The knob or a key: show the buttons, so the focus has something to land on.
    LaunchedEffect(CarFocusVisibility.inputAt) { if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) wokeAt = System.nanoTime() }
    // Move mode (a long press, or the move button): the knob turns it from corner to corner and on
    // to docking, tilting up or down makes it bigger or smaller, and a press puts it there.
    var moving by remember { mutableStateOf(false) }
    // Big: tapped (until the buttons go) or the knob is in it.
    var tapped by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(awake) { if (!awake) tapped = false }
    val big = awake && (tapped || (focused && CarFocusVisibility.keyInput))
    var docking by remember { mutableStateOf(false) }
    val dockLabelLatest by rememberUpdatedState(dockLabel)
    fun finishMove() {
        moving = false
        if (docking) { docking = false; onDock() }
        wokeAt = System.nanoTime()
    }
    fun step(d: Int) {
        val next = nextFloatingStop(VideoFloatingPlace.corner, docking, dockLabelLatest != null, d)
        docking = next.docking
        if (!docking) VideoFloatingPlace.corner = next.corner
    }
    LaunchedEffect(driving) { if (driving) { moving = false; docking = false } }
    DisposableEffect(focused, driving) {
        VideoFloatingPlace.holdMoves = focused && !driving
        onDispose { VideoFloatingPlace.holdMoves = false }
    }
    fun resize(d: Int) { VideoFloatingPlace.size = (VideoFloatingPlace.size + d).coerceIn(0, SIZE_SHARES.size - 1) }
    androidx.activity.compose.BackHandler(enabled = moving) {
        moving = false
        docking = false
        wokeAt = System.nanoTime()
    }
    DisposableEffect(moving) {
        if (!moving) return@DisposableEffect onDispose { }
        val handler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean? = { e ->
            val down = e.type == KeyEventType.KeyDown
            when (e.key) {
                Key.Tab -> { if (down) step(if (e.isShiftPressed) -1 else 1); true }
                Key.DirectionRight -> { if (down) step(1); true }
                Key.DirectionLeft -> { if (down) step(-1); true }
                Key.DirectionUp -> { if (down) resize(1); true }
                Key.DirectionDown -> { if (down) resize(-1); true }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (!down) finishMove(); true }
                else -> null
            }
        }
        CarKnobCapture.handler = handler
        onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
    }
    // Left alone in move mode: it stays where it is.
    LaunchedEffect(moving, VideoFloatingPlace.corner, VideoFloatingPlace.size, docking) {
        if (!moving) return@LaunchedEffect
        delay(MOVE_IDLE_MS)
        moving = false
        docking = false
    }
    // Shrinking in from the full player.
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f)) }

    BoxWithConstraints(modifier.fillMaxSize().padding(start = insetStart + MARGIN, end = insetEnd + MARGIN, top = MARGIN, bottom = insetBottom + MARGIN)) {
        val density = LocalDensity.current
        val ratio = if (driving) 16f / 9f else session.ratio.coerceIn(1f, 2.4f)
        val target = floatingTargetWidthDp(maxWidth.value, maxHeight.value, ratio, VideoFloatingPlace.size, expanded = big && !moving, driving = driving, touchScale = LocalCarTouchScale.current).dp
        val w by animateDpAsState(target, spring(dampingRatio = 0.8f, stiffness = 400f), label = "floatSize")
        val h = w / ratio
        // Never below 0: the size spring overshoots a little, and a drag's range must not be empty.
        val maxX = with(density) { (maxWidth - w).coerceAtLeast(0.dp).toPx() }
        val maxY = with(density) { (maxHeight - h).coerceAtLeast(0.dp).toPx() }
        fun rest() = Offset(if (VideoFloatingPlace.right) maxX else 0f, if (VideoFloatingPlace.bottom) maxY else 0f)
        val pos = remember { Animatable(rest(), Offset.VectorConverter) }
        var dragging by remember { mutableStateOf(false) }
        // Growing or shrinking keeps it in its corner; not under a finger, nor while gliding to another.
        LaunchedEffect(maxX, maxY) { if (!dragging && !pos.isRunning) pos.snapTo(rest()) }
        val dragMaxX by rememberUpdatedState(maxX)
        val dragMaxY by rememberUpdatedState(maxY)
        val dockNow by rememberUpdatedState(onDock)
        // For the drag handler, which outlives this composition: reads the size as it is now.
        fun restNow() = Offset(if (VideoFloatingPlace.right) dragMaxX else 0f, if (VideoFloatingPlace.bottom) dragMaxY else 0f)
        // Moved by the knob: glide there, then settle where the size has got to meanwhile.
        LaunchedEffect(VideoFloatingPlace.corner) {
            pos.animateTo(restNow(), spring(dampingRatio = 0.8f, stiffness = 400f))
            pos.snapTo(restNow())
        }
        // How far the finger pushed on past the left (negative) or right edge, in pixels.
        var push by remember { mutableStateOf(0f) }

        val touch = LocalCarDimens.current.touchTarget
        // Meet the car's touch target (76 dp) whenever the window has room, shrinking cleanly on compact sizes.
        val cornerBtn = minOf(touch, minOf(w / 3.4f, h / 2.2f)).coerceAtLeast(44.dp)
        val playBtn = minOf(touch, minOf(w / 2.6f, h / 1.8f)).coerceAtLeast(52.dp)
        val moveBtn = minOf(touch, (w - 28.dp) / 3f, h - 12.dp).coerceAtLeast(44.dp)

        Box(
            Modifier
                .offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                .size(w, h)
                .graphicsLayer { scaleX = grow.value; scaleY = grow.value }
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
                .border(if (moving) 3.dp else 0.dp, if (moving) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                .rotaryArea(floating = true)
                .onFocusChanged { focused = it.hasFocus }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { push = 0f; dragging = true },
                        onDragCancel = { dragging = false; scope.launch { pos.animateTo(restNow()); pos.snapTo(restNow()) } },
                        onDrag = { change, amount ->
                            change.consume()
                            val x = pos.value.x + amount.x
                            push = when {
                                x < 0f -> minOf(push, 0f) + x
                                x > dragMaxX -> maxOf(push, 0f) + (x - dragMaxX)
                                else -> 0f
                            }
                            scope.launch { pos.snapTo(Offset(x.coerceIn(0f, dragMaxX), (pos.value.y + amount.y).coerceIn(0f, dragMaxY))) }
                        },
                        onDragEnd = {
                            dragging = false
                            val p = pos.value
                            if (abs(push) > with(density) { DOCK_PUSH.toPx() } && dockNow()) return@detectDragGestures
                            VideoFloatingPlace.right = p.x > dragMaxX / 2
                            VideoFloatingPlace.bottom = p.y > dragMaxY / 2
                            scope.launch { pos.animateTo(restNow(), spring(dampingRatio = 0.75f, stiffness = 400f)); pos.snapTo(restNow()) }
                        },
                    )
                },
        ) {
            if (driving) {
                TwoButtons(item.title, w, h) { session.playPause() }
                return@Box
            }
            if (session.error != null) {
                NoPicture(item, driving = false)
            } else if (session.mode == VideoSession.Mode.FLOATING) {
                // Over a map's surface wherever the window floats, see VideoFrame.
                SessionPicture(VideoFit.FIT, 0, Modifier.fillMaxSize(), overlay = true)
            }
            // The whole window: a tap wakes the buttons, the next opens the full player.
            Box(Modifier.fillMaxSize().carClickable(RoundedCornerShape(16.dp), onLongClick = { moving = true; docking = false }) {
                when {
                    moving -> finishMove()
                    big -> onExpand()
                    else -> { tapped = true; wokeAt = System.nanoTime() }
                }
            })
            if (moving) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
                    if (h >= MOVE_HINT_MIN_H) Text(if (docking) dockLabel.orEmpty() else stringResource(R.string.video_floating_move_hint),
                        color = Color.White, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.TopCenter).padding(start = 12.dp, top = 10.dp, end = 12.dp))
                    // For touch: smaller, bigger, done (dragging moves it).
                    Row(Modifier.align(Alignment.BottomCenter).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloatingButton(Icons.Rounded.Remove, stringResource(R.string.video_floating_smaller), size = moveBtn) { resize(-1) }
                        FloatingButton(Icons.Rounded.Check, stringResource(R.string.video_floating_done), size = moveBtn, filled = true) { finishMove() }
                        FloatingButton(Icons.Rounded.Add, stringResource(R.string.video_floating_bigger), size = moveBtn) { resize(1) }
                    }
                }
            }
            AnimatedVisibility(big && !moving, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    FloatingButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), Modifier.align(Alignment.TopEnd).padding(6.dp), size = cornerBtn) { session.close() }
                    FloatingButton(Icons.Rounded.OpenInFull, stringResource(R.string.video_floating_expand), Modifier.align(Alignment.TopStart).padding(6.dp), size = cornerBtn, onClick = onExpand)
                    FloatingButton(Icons.Rounded.OpenWith, stringResource(R.string.video_floating_move), Modifier.align(Alignment.BottomStart).padding(6.dp), size = cornerBtn) { moving = true; docking = false }
                    Row(Modifier.align(Alignment.Center)) {
                        FloatingButton(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (session.playing) R.string.video_pause else R.string.video_play), size = playBtn, filled = true) {
                            session.playPause()
                            wokeAt = System.nanoTime()
                        }
                    }
                }
            }
        }
    }
}

/** Pause and close side by side at full touch size, under the [title] where there's room for it. */
@Composable
private fun TwoButtons(title: String?, width: Dp, height: Dp, onPlay: () -> Unit) {
    val session = VideoSession
    val size = minOf(LocalCarDimens.current.touchTarget, (width - 24.dp) / 2, height - 12.dp).coerceAtLeast(44.dp)
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (title != null && height >= size + 44.dp) Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FloatingButton(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (session.playing) R.string.video_pause else R.string.video_play), size = size, filled = true, onClick = onPlay)
            FloatingButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), size = size) { session.close() }
        }
    }
}

/** In the picture's place: the video's title, or parked, why it can't play (play tries again). */
@Composable
private fun NoPicture(item: VideoItem, driving: Boolean) {
    val error = VideoSession.error
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
        Text(if (error != null && !driving) stringResource(R.string.video_error, error) else item.title,
            color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FloatingButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.size(size).clip(CircleShape).background(if (filled) Color.White.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.5f)).carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (filled) Color.Black else Color.White, modifier = Modifier.size(size * 0.55f))
    }
}

private const val FLOAT_BUTTONS_MS = 3_000L
/** The window's width, a share of the screen, small to large. */
internal val SIZE_SHARES = floatArrayOf(0.22f, 0.3f, 0.4f)
/** Move mode ends by itself after this long without input. */
private const val MOVE_IDLE_MS = 8_000L
/** Room for the three move buttons at full touch size (76 dp). */
internal const val MIN_WIDTH_DP = 256f
/** Below this the move hint would run into the move buttons: they say enough on their own. */
private val MOVE_HINT_MIN_H = 140.dp
private val MARGIN = 16.dp
/** Pushed on this far past the left or right edge, then let go: docks. */
private val DOCK_PUSH = 56.dp

/**
 * The dashboard's video card. With the video docked here ([VideoSession.Mode.CARD]) it shows the
 * picture; a tap brings up the buttons for a few seconds, and a tap on the picture while they show
 * opens the full player ([onExpand]). With the video elsewhere (floating, or in the full player
 * beside another app), it shows the title, and a tap brings the video into the card. With nothing
 * playing it says so (and adds no knob stop). A card too small for every button at full touch size
 * shows two, pause and close: a tap on the picture is full screen already. Driving, those two are
 * always there. Leaving the dashboard while the video is here, it closes, or floats on if it plays and
 * the small window is on.
 */
@Composable
internal fun VideoCard(driving: Boolean, settings: Settings, onExpand: () -> Unit, modifier: Modifier) {
    val session = VideoSession
    DisposableEffect(Unit) {
        session.cardsOnScreen++
        onDispose {
            session.cardsOnScreen = (session.cardsOnScreen - 1).coerceAtLeast(0)
            session.onViewGone(settings)
        }
    }
    val item = session.item
    // A floating video goes into the card when one's on screen (a layout with a video card picked).
    LaunchedEffect(session.mode, item) { if (item != null && session.mode == VideoSession.Mode.FLOATING) session.mode = VideoSession.Mode.CARD }
    var wokeAt by remember { mutableLongStateOf(System.nanoTime()) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(wokeAt) {
        awake = true
        delay(FLOAT_BUTTONS_MS)
        awake = false
    }
    LaunchedEffect(CarFocusVisibility.inputAt) { if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) wokeAt = System.nanoTime() }
    val here = item != null && session.mode == VideoSession.Mode.CARD
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val touch = LocalCarDimens.current.touchTarget
        val cardWidth = maxWidth
        val cardHeight = maxHeight
        val cornerBtn = minOf(touch, minOf(cardWidth / 3.4f, cardHeight / 2.2f))
        val playBtn = minOf(touch, minOf(cardWidth / 2.6f, cardHeight / 1.8f))
        when {
            item == null -> Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Movie, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(32.dp))
                Text(stringResource(R.string.dash_video_none), color = Color.White.copy(alpha = 0.7f))
            }
            here && driving -> Unit // its title comes with the buttons, below
            here && session.error == null -> SessionPicture(VideoFit.FIT, 0, Modifier.fillMaxSize())
            else -> NoPicture(item, driving)
        }
        if (item != null) {
            Box(Modifier.fillMaxSize().carClickable(RoundedCornerShape(16.dp)) {
                when {
                    !here -> { session.mode = VideoSession.Mode.CARD; wokeAt = System.nanoTime() }
                    awake || driving -> onExpand()
                    else -> wokeAt = System.nanoTime()
                }
            })
            if (here && driving) TwoButtons(item.title, cardWidth, cardHeight) { session.playPause() }
            else if (here) AnimatedVisibility(awake, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                if (cornerBtn < touch) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    TwoButtons(title = null, cardWidth, cardHeight) {
                        session.playPause()
                        wokeAt = System.nanoTime()
                    }
                } else Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                    FloatingButton(Icons.Rounded.Close, stringResource(R.string.video_floating_close), Modifier.align(Alignment.TopEnd).padding(6.dp), size = cornerBtn) { session.close() }
                    FloatingButton(Icons.Rounded.OpenInFull, stringResource(R.string.video_floating_expand), Modifier.align(Alignment.TopStart).padding(6.dp), size = cornerBtn, onClick = onExpand)
                    FloatingButton(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (session.playing) R.string.video_pause else R.string.video_play), Modifier.align(Alignment.Center), size = playBtn, filled = true) {
                        session.playPause()
                        wokeAt = System.nanoTime()
                    }
                }
            }
        }
    }
}
