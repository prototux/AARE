package net.prototux.aare.ui.car

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.media.Island
import net.prototux.aare.media.islandHide
import net.prototux.aare.media.islandShow
import net.prototux.aare.ui.theme.LocalCarDimens

/** What the host draws behind the dashboard's media card (the visualizer), or null for nothing. */
val LocalMediaCardBackdrop = staticCompositionLocalOf<(@Composable (modifier: Modifier) -> Unit)?> { null }

@Composable
internal fun MediaCard(state: CarUiState, actions: CarActions, compact: Boolean, modifier: Modifier) {
    val np = state.nowPlaying
    val media = state.app(np?.appId ?: state.activeMediaAppId)
    // With the setting on and parked, the buttons float as an island that sinks away when idle while playing, as on now
    // playing: the knob or a new track brings it back, and so does a tap while it's down (the next
    // tap opens the player). Paused, it stays up. Without the visualizer behind it, the title and
    // progress bar sink with it. While driving the buttons stay fixed so pausing is always one tap.
    val backdrop = LocalMediaCardBackdrop.current
    val wake = rememberCardWake(np)
    var hasIsland by remember { mutableStateOf(false) }
    val open = { media?.let(actions::openApp) ?: actions.openLauncher() }
    Card(modifier, onClick = {
        if (hasIsland && !state.drivingRestricted && !cardIslandUp(wake.awake, np?.playing == true)) wake.wake() else open()
    }) { BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow card (a saved layout): less padding and smaller art. The buttons keep their full
        // size: without room for three, only play/pause shows.
        val narrow = LocalDashFit.current && !compact && maxWidth < 280.dp
        val touch = LocalCarDimens.current.touchTarget
        // A low card (800x480 with three cards): the cover row goes, as the buttons, last in the
        // column, would be squeezed instead. The cover still shows behind the card. The island is 8 dp
        // taller than the plain buttons: counted while driving too, so the card doesn't change then.
        val low = !compact && mediaCardLow(maxHeight, if (state.mediaCardButtonsSink) touch + 8.dp else touch)
        val pad = cardPad(if (low) 12.dp else if (narrow) 14.dp else 24.dp)
        val contentWidth = maxWidth - pad * 2
        val skips = mediaSkipsFit(contentWidth, touch)
        val island = mediaCardUsesIsland(
            chosen = state.mediaCardButtonsSink,
            driving = state.drivingRestricted,
            compact = compact,
            narrow = narrow,
            hasNowPlaying = np != null,
            skipsFit = skips,
            contentWidth = contentWidth,
            touch = touch,
        )
        SideEffect { hasIsland = island }
        val up = cardIslandUp(wake.awake, np?.playing == true)
        // The island's animation, here so the title and progress can follow it down (see CardIsland).
        val unfold = remember { Animatable(1f) }
        val rise = remember { Animatable(1f) }
        LaunchedEffect(up) { if (up) islandShow(rise, unfold) else islandHide(rise, unfold) }
        MediaCardBackground(np, compact, backdrop)
        val content: @Composable () -> Unit = { MediaTitles(np, media) }
        if (compact) {
            Row(Modifier.fillMaxSize().padding(cardPadding(16.dp, 0.dp)), verticalAlignment = Alignment.CenterVertically) {
                Art(np, 80)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { content() }
                MediaButtons(np, actions)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(pad)) {
                if (!low) Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(np, if (narrow) 56 else 72)
                    Spacer(Modifier.width(if (narrow) 10.dp else 16.dp))
                    if (media != null) AppIcon(media, if (narrow) 24 else 28)
                }
                Spacer(Modifier.weight(1f))
                // No visualizer behind them: the title and progress bar sink to the bottom with the
                // island, instead of sitting over the empty space it leaves.
                val gap = if (narrow) 8.dp else 12.dp
                val follow = island && backdrop == null
                val drop = with(LocalDensity.current) { (touch + 8.dp + gap).toPx() }
                Column(Modifier.offset { IntOffset(0, if (follow) ((1f - rise.value).coerceIn(0f, 1f) * drop).roundToInt() else 0) }) {
                    content()
                    Spacer(Modifier.height(gap))
                    if (np != null && np.durationMs > 0) {
                        CardProgress(np)
                        Spacer(Modifier.height(gap))
                    }
                }
                if (island) {
                    CardIsland(np, actions, touch, unfold, rise, Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { MediaButtons(np, actions, skips = skips) }
                }
            }
        }
    } }
}

/** When the media card's island last woke, and whether it is still awake. */
private class CardWake {
    var wokeAt by mutableLongStateOf(android.os.SystemClock.elapsedRealtime())
    var awake by mutableStateOf(true)

    fun wake() { wokeAt = android.os.SystemClock.elapsedRealtime() }
}

/** Woken by a new track, play or pause, the knob and the keys; asleep [CARD_ISLAND_MS] later. */
@Composable
private fun rememberCardWake(np: NowPlaying?): CardWake {
    val card = remember { CardWake() }
    LaunchedEffect(np?.title, np?.playing) { card.wake() }
    // Knob and keys only: a touch's down would wake it before the tap could tell it was asleep.
    LaunchedEffect(CarFocusVisibility.inputAt) {
        if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) card.wake()
    }
    LaunchedEffect(card.wokeAt) {
        card.awake = true
        delay(CARD_ISLAND_MS)
        card.awake = false
    }
    return card
}

/** Behind the card's content: the cover, shaded, and what the host draws there (the visualizer). */
@Composable
private fun MediaCardBackground(np: NowPlaying?, compact: Boolean, backdrop: (@Composable (Modifier) -> Unit)?) {
    if (np?.art != null && !compact) {
        Image(np.art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer))))
    }
    // Behind the text and buttons: the lower half of a full card, the whole of a compact one.
    backdrop?.let { drawBackdrop ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            drawBackdrop(if (compact) Modifier.fillMaxSize() else Modifier.fillMaxWidth().fillMaxHeight(0.5f))
        }
    }
}

/** The track and who it's by, or the player's name with nothing playing. */
@Composable
private fun MediaTitles(np: NowPlaying?, media: CarAppEntry?) {
    if (np != null) {
        CardText(np.title, MaterialTheme.typography.titleMedium, minSize = 12.sp)
        CardText(np.subtitle, MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp)
    } else {
        CardText(media?.label ?: stringResource(R.string.media_fallback_label), MaterialTheme.typography.titleMedium, minSize = 12.sp, ellipsis = false)
        CardText(stringResource(R.string.media_nothing_playing), MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp, ellipsis = false)
    }
}

/** The track's progress bar, moving on its own while it plays. */
@Composable
private fun CardProgress(np: NowPlaying) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(np.playing, np.updatedAtMs) {
        now = android.os.SystemClock.elapsedRealtime()
        while (np.playing) {
            delay(500)
            now = android.os.SystemClock.elapsedRealtime()
        }
    }
    LinearProgressIndicator(
        progress = { mediaProgress(np.positionMs, np.durationMs, np.playing, np.updatedAtMs, now) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
    )
}

/**
 * Whether the dashboard's media card floats its controls as an [Island]: if [chosen] (a setting, off
 * by default: the buttons are always there), parked (never while
 * driving, so pause stays one tap), on a non-compact non-narrow card with a track loaded and room
 * for all three full-size buttons plus the pill's padding. With or without the visualizer behind it.
 */
internal fun mediaCardUsesIsland(
    chosen: Boolean,
    driving: Boolean,
    compact: Boolean,
    narrow: Boolean,
    hasNowPlaying: Boolean,
    skipsFit: Boolean,
    contentWidth: Dp,
    touch: Dp,
): Boolean = chosen && !driving && !compact && !narrow && hasNowPlaying && skipsFit &&
    contentWidth >= touch * 3 + CARD_ISLAND_EXTRA_WIDTH

/** Whether the media card's island is up: for a while after input, and all the time while paused (the visualizer has nothing to show then). */
internal fun cardIslandUp(awake: Boolean, playing: Boolean): Boolean = awake || !playing

/** Extra width needed by [CardIsland] over 3 × touchTarget (8 dp larger center button + 40 dp pill side padding). */
private val CARD_ISLAND_EXTRA_WIDTH = 48.dp

/** The media card's buttons as a floating island ([Island]), as [unfold] and [rise] animate it (see MediaCard). Keeps its height either way. */
@Composable
private fun CardIsland(np: NowPlaying?, actions: CarActions, size: Dp, unfold: Animatable<Float, *>, rise: Animatable<Float, *>, modifier: Modifier) {
    Box(modifier.height(size + 8.dp), contentAlignment = Alignment.Center) {
        Island(
            unfold = { unfold.value }, rise = { rise.value }, fromTop = false,
            pillHeight = size, centerSize = size + 8.dp,
            pillColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
            start = { RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false, size = size) { actions.mediaPrevious() } },
            center = {
                RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = true, size = size + 8.dp) { actions.mediaPlayPause() }
            },
            end = { RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false, size = size) { actions.mediaNext() } },
        )
    }
}

/** How long the media card's island stays up after the last input or track change, as on now playing. */
private const val CARD_ISLAND_MS = 4_000L

@Composable
private fun Art(np: NowPlaying?, sizeDp: Int) {
    val shape = MaterialTheme.shapes.small
    if (np?.art != null) {
        Image(np.art.asImageBitmap(), null, Modifier.size(sizeDp.dp).clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size((sizeDp / 2).dp))
        }
    }
}

@Composable
private fun MediaButtons(np: NowPlaying?, actions: CarActions, skips: Boolean = true) {
    if (skips) RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false) { actions.mediaPrevious() }
    RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = true) { actions.mediaPlayPause() }
    if (skips) RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false) { actions.mediaNext() }
}

/** Whether previous, play/pause and next all fit across [width] at full touch size [touch]; else only play/pause shows. */
internal fun mediaSkipsFit(width: Dp, touch: Dp): Boolean = width >= touch * 3

/** Whether a media card of [height] has no room for its cover row above the text, the progress and full-size buttons. */
internal fun mediaCardLow(height: Dp, touch: Dp): Boolean = height < MEDIA_CARD_ABOVE_BUTTONS + touch

/** The full card without its buttons: 48 dp of padding, the cover's 72, about 62 of text, and 30 of progress bar and gaps. */
private val MEDIA_CARD_ABOVE_BUTTONS = 212.dp
