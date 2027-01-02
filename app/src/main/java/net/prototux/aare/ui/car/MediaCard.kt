package net.prototux.aare.ui.car

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
import net.prototux.aare.ui.theme.ButtonFill
import net.prototux.aare.ui.theme.CoverLook
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.CoverWash
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.PlayShape
import net.prototux.aare.ui.theme.ProgressLook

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
    val skin = LocalCarSkin.current
    // The user's own colour or picture for this card stays: no cover or its tone over all of it.
    val ownBackground = LocalCardColor.current != null || LocalCardImage.current != null
    Card(modifier, onClick = {
        if (hasIsland && !state.drivingRestricted && !cardIslandUp(wake.awake, np?.playing == true)) wake.wake() else open()
    }) { MediaCardColors(skin.cover, np, compact, ownBackground) { BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow card (a saved layout): less padding and smaller art. The buttons keep their full
        // size: without room for three, only play/pause shows.
        val narrow = LocalDashFit.current && !compact && maxWidth < 280.dp
        val touch = LocalCarDimens.current.touchTarget
        // A low card (800x480 with three cards): the cover row goes, as the buttons, last in the
        // column, would be squeezed instead. The cover still shows behind the card. The island is 8 dp
        // taller than the plain buttons: counted while driving too, so the card doesn't change then.
        val buttons = if (state.mediaCardButtonsSink) touch + 8.dp else touch
        val low = !compact && mediaCardLow(maxHeight, buttons + (trackProgressHeight(skin.progress, CARD_LINE) - CARD_LINE))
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
        val gap = if (narrow) 8.dp else 12.dp
        val sizes = mediaCardSizes(contentWidth, maxHeight - pad * 2, touch, buttons, gap)
        val plan = remember(skin, compact, np?.art != null, ownBackground, state.mediaCardButtonsSink, sizes) {
            if (compact) MediaCardPlan(if (skin.cover.place == CoverPlace.NONE) CoverPlace.NONE else CoverPlace.SMALL)
            else mediaCardPlan(skin.cover, skin.progress, skin.play.wheel && !state.mediaCardButtonsSink, np?.art != null, ownBackground, sizes)
        }
        // Too low for the cover beside the titles, but wide: everything in one row, as in a thin strip.
        val inRow = compact || !island && low && mediaCardInRow(skin.cover, plan, sizes)
        // A ring needs a round play button to be around.
        val ringed = skin.progress == ProgressLook.RING && skin.play.shape == PlayShape.ROUND
        val clock = if (np != null && np.durationMs > 0 && (!compact || ringed)) rememberTrackClock(np.positionMs, np.durationMs, np.playing, np.updatedAtMs) else null
        // There also without a position to show: the button stays the same one.
        val ring: (() -> Float)? = if (ringed) ({ clock?.fraction() ?: 0f }) else null
        MediaCardBackground(np, inRow, skin.cover, plan, ownBackground, plan.textFrom(maxHeight, pad, sizes), backdrop)
        val content: @Composable () -> Unit = { MediaTitles(np, media, plan, plan.titleLines(sizes)) }
        if (inRow) {
            Row(Modifier.fillMaxSize().padding(cardPadding(16.dp, 0.dp)), verticalAlignment = Alignment.CenterVertically) {
                if (plan.place != CoverPlace.NONE) {
                    Art(np, 80)
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    content()
                    if (!compact && clock != null && ring == null) {
                        Spacer(Modifier.height(BESIDE_BAR_GAP))
                        TrackProgress(plan.progress, clock::fraction, clock.playing, line = CARD_LINE)
                    }
                }
                if (!compact) Spacer(Modifier.width(16.dp))
                MediaButtons(np, actions, ring = ring)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(pad)) {
                if (!low && (plan.place == CoverPlace.SMALL || plan.place == CoverPlace.NONE)) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (plan.place == CoverPlace.SMALL) {
                        Art(np, if (narrow) 56 else 72)
                        Spacer(Modifier.width(if (narrow) 10.dp else 16.dp))
                    }
                    if (media != null) AppIcon(media, if (narrow) 24 else 28)
                }
                // The cover in a place of its own, with the titles; the buttons below stay the same ones (the knob may be on them).
                MediaCardCover(plan, sizes, np, media, { state.mediaQueue }, clock.takeIf { ring == null }, content)
                Spacer(Modifier.weight(1f))
                // No visualizer behind them: the title and progress bar sink to the bottom with the
                // island, instead of sitting over the empty space it leaves.
                val follow = island && backdrop == null
                val drop = with(LocalDensity.current) { (touch + 8.dp + gap).toPx() }
                Column(Modifier.offset { IntOffset(0, if (follow) ((1f - rise.value).coerceIn(0f, 1f) * drop).roundToInt() else 0) }) {
                    if (!plan.titlesAtCover) {
                        content()
                        Spacer(Modifier.height(gap))
                    }
                    if (clock != null && ring == null && !plan.progressBeside) {
                        TrackProgress(plan.progress, clock::fraction, clock.playing, line = CARD_LINE)
                        if (plan.times) CardTimes(clock)
                        Spacer(Modifier.height(gap))
                    }
                }
                when {
                    island -> CardIsland(np, actions, touch, unfold, rise, ring, contentWidth, Modifier.fillMaxWidth())
                    plan.wheel > 0.dp -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PlayWheel(plan.wheel, np?.playing == true, actions, ring) }
                    else -> PlayRow(np?.playing == true, actions, skips, contentWidth, ring)
                }
            }
        }
    } } }
}

/** The card in the colours its cover asks for: [content] as it is, unless the theme lets the cover set them. */
@Composable
private fun MediaCardColors(look: CoverLook, np: NowPlaying?, compact: Boolean, ownBackground: Boolean, content: @Composable () -> Unit) {
    val full = look.place == CoverPlace.FULL
    val tone = look.wash == CoverWash.TONE
    if (!full && !tone) { content(); return }
    val theme = MaterialTheme.colorScheme
    val toned = if (tone) rememberTonedScheme(np?.art) else null
    CoverColors(
        when {
            ownBackground || np?.art == null -> null
            full && !compact -> remember(theme) { theme.overCover() }
            else -> toned
        },
        content,
    )
}

/** What the card's texts take up, at the text size set. */
@Composable
private fun mediaCardSizes(width: Dp, height: Dp, touch: Dp, buttons: Dp, gap: Dp): MediaCardSizes {
    val density = LocalDensity.current
    val type = MaterialTheme.typography
    return remember(width, height, touch, buttons, gap, density, type) {
        fun TextStyle.line(): Dp = with(density) { (if (lineHeight.isSp) lineHeight else fontSize * 1.3f).toDp() }
        MediaCardSizes(width, height, touch, buttons, title = type.titleLarge.line(), subtitle = type.bodyMedium.line(), times = type.labelMedium.line() + TIMES_GAP, gap = gap)
    }
}

private val TIMES_GAP = 4.dp

/** The cover where the theme wants it larger than in the corner, with the titles under or beside it. Nothing for the small one. */
@Composable
private fun MediaCardCover(
    plan: MediaCardPlan, sizes: MediaCardSizes, np: NowPlaying?, media: CarAppEntry?, queue: () -> List<QueueTrack>, clock: TrackClock?, titles: @Composable () -> Unit,
) {
    val look = LocalCarSkin.current.cover
    val filter = if (look.oneColor) rememberOneColor() else null
    when (plan.place) {
        CoverPlace.MIDDLE -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            CoverWithApp(np, media, plan.cover, filter)
            if (look.reflection) np?.art?.let { CoverReflection(it, plan.cover, filter) }
            Spacer(Modifier.height(COVER_GAP))
            titles()
        }
        CoverPlace.ROW -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            CoverRow(
                queue(), np?.title, np?.art, plan.cover, rememberDashCovers(), look.reflection, filter,
                Modifier.fillMaxWidth().height(if (look.reflection) plan.cover * (1f + REFLECTION) else plan.cover),
            )
            Spacer(Modifier.height(COVER_GAP))
            titles()
        }
        CoverPlace.BESIDE -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (plan.progressBeside) CoverPicture(np?.art, Modifier.size(plan.cover), MaterialTheme.shapes.small, filter)
            else CoverWithApp(np, media, plan.cover, filter)
            Spacer(Modifier.width(BESIDE_GAP))
            Column(Modifier.weight(1f)) {
                titles()
                if (plan.progressBeside) {
                    Spacer(Modifier.height(BESIDE_BAR_GAP))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // The line keeps its place while there's nothing to show, as the player's icon is at its end.
                        Box(Modifier.weight(1f)) { if (clock != null) TrackProgress(plan.progress, clock::fraction, clock.playing, line = CARD_LINE) }
                        if (media != null) {
                            Spacer(Modifier.width(12.dp))
                            AppIcon(media, 28)
                        }
                    }
                }
            }
        }
        // On the picture itself, where there's height left above the titles.
        CoverPlace.FULL -> if (media != null && sizes.height >= sizes.titles + sizes.gap * 2 + trackProgressHeight(plan.progress, CARD_LINE) + sizes.buttons + FULL_ICON_ROOM) AppIcon(media, 44)
        CoverPlace.SMALL, CoverPlace.NONE -> {}
    }
}

private val FULL_ICON_ROOM = 52.dp

/** The cover with the player's icon at its lower corner, a little over the edge. */
@Composable
private fun CoverWithApp(np: NowPlaying?, media: CarAppEntry?, side: Dp, filter: ColorFilter?) {
    Box(Modifier.size(side)) {
        CoverPicture(np?.art, Modifier.fillMaxSize(), MaterialTheme.shapes.small, filter)
        if (media != null) Box(Modifier.align(Alignment.BottomEnd).offset(8.dp, 8.dp)) { AppIcon(media, (side.value * 0.23f).roundToInt().coerceIn(28, 48)) }
    }
}

/** Where the track is and how long it is, under the progress. */
@Composable
private fun CardTimes(clock: TrackClock) {
    val style = MaterialTheme.typography.labelMedium
    val plain = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(top = TIMES_GAP)) {
        val seconds by remember(clock) { derivedStateOf { clock.position() / 1000 } }
        TrackTime(seconds * 1000, style, plain)
        Spacer(Modifier.weight(1f))
        TrackTime(clock.durationMs, style, plain)
    }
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

/** Behind the card's content: the cover as the theme wants it there (by default faint and shaded), and what the host draws there (the visualizer). */
@Composable
private fun MediaCardBackground(
    np: NowPlaying?, compact: Boolean, look: CoverLook, plan: MediaCardPlan, ownBackground: Boolean, textFrom: Float, backdrop: (@Composable (Modifier) -> Unit)?,
) {
    val filter = if (look.oneColor) rememberOneColor() else null
    val card = MaterialTheme.colorScheme.surfaceContainer
    if (np?.art != null) when {
        plan.place == CoverPlace.FULL -> FullCover(np.art, textFrom, filter)
        look.wash == CoverWash.TONE -> if (!ownBackground) Box(Modifier.fillMaxSize().background(card))
        compact -> {}
        look.wash == CoverWash.FADED -> {
            Image(np.art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f, colorFilter = filter)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, card))))
        }
        look.wash == CoverWash.BLUR -> if (!ownBackground) BlurredBackground(np.art, card)
    }
    // Behind the text and buttons: the lower half of a full card, the whole of a compact one.
    backdrop?.let { drawBackdrop ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            drawBackdrop(if (compact) Modifier.fillMaxSize() else Modifier.fillMaxWidth().fillMaxHeight(0.5f))
        }
    }
}

/** The track and who it's by, or the player's name with nothing playing. Larger with a cover of its own place. */
@Composable
private fun MediaTitles(np: NowPlaying?, media: CarAppEntry?, plan: MediaCardPlan, lines: Int) {
    val type = MaterialTheme.typography
    val title = if (plan.titlesAtCover || plan.place == CoverPlace.FULL) type.titleLarge else type.titleMedium
    if (np != null) {
        CardText(skinCase(np.title), title, minSize = 12.sp, maxLines = lines)
        CardText(skinCase(np.subtitle), type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp)
    } else {
        CardText(skinCase(media?.label ?: stringResource(R.string.media_fallback_label)), title, minSize = 12.sp, ellipsis = plan.titlesAtCover)
        CardText(skinCase(stringResource(R.string.media_nothing_playing)), type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp, ellipsis = plan.titlesAtCover)
    }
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
/** The part of it that isn't the play button's: the pill's own padding. */
private val CARD_ISLAND_SIDES = 40.dp

/**
 * The media card's buttons as a floating island ([Island]), as [unfold] and [rise] animate it (see MediaCard). Keeps its
 * height either way. The play button is always the one in the middle, as the others fold into it.
 */
@Composable
private fun CardIsland(
    np: NowPlaying?, actions: CarActions, size: Dp, unfold: Animatable<Float, *>, rise: Animatable<Float, *>, ring: (() -> Float)?, width: Dp, modifier: Modifier,
) {
    val playing = np?.playing == true
    val center = size + 8.dp
    // A wide play button as wide as the island leaves it.
    val play = if (LocalCarSkin.current.play.shape == PlayShape.WIDE) (width - size * 2 - CARD_ISLAND_SIDES).coerceIn(center, size * 2) else center
    Box(modifier.height(center), contentAlignment = Alignment.Center) {
        Island(
            unfold = { unfold.value }, rise = { rise.value }, fromTop = false,
            pillHeight = size, centerSize = center,
            pillColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
            start = { PlayKeyButton(PlayKey.PREVIOUS, playing, actions, size = size) },
            center = { PlayKeyButton(PlayKey.PLAY, playing, actions, size = center, width = play, ring = ring) },
            end = { PlayKeyButton(PlayKey.NEXT, playing, actions, size = size) },
        )
    }
}

/** How long the media card's island stays up after the last input or track change, as on now playing. */
private const val CARD_ISLAND_MS = 4_000L

@Composable
private fun Art(np: NowPlaying?, sizeDp: Int) {
    val shape = MaterialTheme.shapes.small
    val filter = if (LocalCarSkin.current.cover.oneColor) rememberOneColor() else null
    if (np?.art != null) {
        Image(np.art.asImageBitmap(), null, Modifier.size(sizeDp.dp).clip(shape), contentScale = ContentScale.Crop, colorFilter = filter)
    } else {
        Box(Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size((sizeDp / 2).dp))
        }
    }
}

/** The three buttons of a card in one line, each as wide as it's high: the titles need the rest. */
@Composable
private fun MediaButtons(np: NowPlaying?, actions: CarActions, ring: (() -> Float)?) {
    val look = LocalCarSkin.current.play
    for ((i, key) in look.order(skips = true).withIndex()) {
        // Buttons one can see the edges of don't touch each other.
        if (i > 0 && look.skips != ButtonFill.NONE) Spacer(Modifier.width(8.dp))
        PlayKeyButton(key, np?.playing == true, actions, ring = ring)
    }
}

/** Whether previous, play/pause and next all fit across [width] at full touch size [touch]; else only play/pause shows. */
internal fun mediaSkipsFit(width: Dp, touch: Dp): Boolean = width >= touch * 3

/** Whether a media card of [height] has no room for its cover row above the text, the progress and full-size buttons. */
internal fun mediaCardLow(height: Dp, touch: Dp): Boolean = height < MEDIA_CARD_ABOVE_BUTTONS + touch

/** The full card without its buttons: 48 dp of padding, the cover's 72, about 62 of text, and 30 of progress bar and gaps. */
private val MEDIA_CARD_ABOVE_BUTTONS = 212.dp
