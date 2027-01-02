package net.prototux.aare.media

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.BlurredBackground
import net.prototux.aare.ui.car.CoverRow
import net.prototux.aare.ui.car.CoverSource
import net.prototux.aare.ui.car.PlayKey
import net.prototux.aare.ui.car.QueueTrack
import net.prototux.aare.ui.car.REFLECTION
import net.prototux.aare.ui.car.ROW_ART_PX
import net.prototux.aare.ui.car.SkinButton
import net.prototux.aare.ui.car.plain
import net.prototux.aare.ui.car.rememberTrackClock
import net.prototux.aare.ui.theme.CoverLook
import net.prototux.aare.ui.theme.CoverPlace
import net.prototux.aare.ui.theme.CoverWash
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.PlayLook
import net.prototux.aare.ui.theme.PlayShape
import net.prototux.aare.ui.theme.ProgressLook

// How a theme draws the full player (CarSkin), used by NowPlayingView.

/** Where the full player has the cover. */
internal enum class PlayerCover {
    /** At the side, as high as the player; in portrait above ([ABOVE]). What a player without a theme's wish has. */
    SIDE, ABOVE,
    /** In a row with the covers before and after it. */
    ROW,
    NONE,
}

/** [size]: the middle cover of a [PlayerCover.ROW]. [centred]: the texts are under its middle. */
@Immutable
internal data class PlayerPlan(val cover: PlayerCover, val size: Dp = 0.dp, val centred: Boolean = false)

/**
 * The full player's arrangement in a room of [width] x [height]. [rowTexts] and [texts]: the height of everything that isn't
 * the cover, with a row above it (one line for title and artist each, the times beside the progress) and without.
 * A wide screen keeps the cover at the side, where it's largest, unless the theme wants the row and it has the height.
 */
internal fun playerPlan(look: CoverLook, width: Dp, height: Dp, texts: Dp, rowTexts: Dp): PlayerPlan {
    val portrait = height > width
    val plain = PlayerPlan(if (portrait) PlayerCover.ABOVE else PlayerCover.SIDE)
    return when (look.place) {
        CoverPlace.NONE -> PlayerPlan(PlayerCover.NONE)
        CoverPlace.ROW -> {
            val room = (height - rowTexts) / (if (look.reflection) 1f + REFLECTION else 1f)
            val size = minOf(room, width * 0.45f, MOST_ROW_COVER)
            if (size >= LEAST_ROW_COVER) PlayerPlan(PlayerCover.ROW, size, centred = true) else plain
        }
        CoverPlace.MIDDLE -> if (portrait || (width < height * 1.35f && height - texts >= LEAST_MIDDLE_COVER)) PlayerPlan(PlayerCover.ABOVE, centred = true) else plain
        else -> plain
    }
}

private val LEAST_ROW_COVER = 120.dp
private val MOST_ROW_COVER = 360.dp
private val LEAST_MIDDLE_COVER = 150.dp

@Composable
internal fun rememberPlayerPlan(look: CoverLook, width: Dp, height: Dp): PlayerPlan {
    val density = LocalDensity.current
    val type = MaterialTheme.typography
    return remember(look, width, height, density, type) {
        fun TextStyle.line(): Dp = with(density) { (if (lineHeight.isSp) lineHeight else fontSize * 1.3f).toDp() }
        val row = type.headlineMedium.line() + type.titleMedium.line() + PLAYER_BESIDES_TEXT
        playerPlan(look, width, height, texts = row + type.bodyMedium.line() + type.labelMedium.line(), rowTexts = row)
    }
}

/** The gaps, the seek bar and the buttons under the player's texts. */
private val PLAYER_BESIDES_TEXT = 20.dp + 16.dp + 48.dp + 12.dp + 96.dp

/** The widths of the full player's buttons: [play], and every [other]. */
@Immutable
internal data class PlayerKeys(val play: Dp, val other: Dp)

/** [plain]: how large the play button is where the theme has no shape of its own for it. */
internal fun playerKeys(look: PlayLook, width: Dp, touch: Dp, plain: Dp): PlayerKeys = when (look.shape) {
    PlayShape.ROUND -> PlayerKeys(plain, touch)
    PlayShape.WIDE -> PlayerKeys((width * 0.25f).coerceIn(touch, touch * 2.6f), touch)
    PlayShape.SQUARE -> {
        // Wider than high where seven of them fit, so the app's own buttons aren't dropped for it.
        val other = if (width >= touch * 10) touch * 1.35f else touch
        PlayerKeys(if (width >= touch * 4) other * 1.12f else other, other)
    }
}

/** One of the full player's buttons: [CircleButton] unless the theme draws it differently. [key] null: another one than the three. */
@Composable
internal fun PlayerKey(
    key: PlayKey?, icon: ImageVector, label: String, width: Dp, height: Dp,
    modifier: Modifier = Modifier, enabled: Boolean = true, ring: (() -> Float)? = null, onClick: () -> Unit,
) {
    val look = LocalCarSkin.current.play
    if (look.plain && ring == null) CircleButton(icon, label, onClick, filled = key == PlayKey.PLAY, enabled = enabled, size = height, modifier = modifier)
    else SkinButton(icon, label, look, key, width, height, modifier, enabled, ring, onClick)
}

/** True where the progress is a ring around the play button, which must be round for it. */
@Composable
internal fun ringed(): Boolean = LocalCarSkin.current.run { progress == ProgressLook.RING && play.shape == PlayShape.ROUND }

/** How far the track is, for the ring around the play button; null where the theme has none. */
@Composable
internal fun rememberPlayRing(info: PlaybackInfo?): (() -> Float)? {
    if (!ringed() || info == null) return null
    val clock = rememberTrackClock(info.positionMs, info.durationMs, info.playing, info.sampledAtMs)
    return clock::fraction
}

/** What the cover does to the player's background; by default it's faintly there, fading into it. */
@Composable
internal fun PlayerBackground(art: Bitmap, look: CoverLook, filter: ColorFilter?) {
    val background = MaterialTheme.colorScheme.background
    when (look.wash) {
        CoverWash.NONE -> {}
        CoverWash.FADED -> {
            Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.22f, colorFilter = filter)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, background))))
        }
        // From the top bar's colour into the tone: the bar above isn't part of the player.
        CoverWash.TONE -> Box(Modifier.fillMaxSize().background(remember(background) { Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.2f to background) }))
        CoverWash.BLUR -> BlurredBackground(art, background)
    }
}

/** The queue's covers in a row, the playing one in the middle. */
@Composable
internal fun PlayerCoverRow(hub: DefaultMediaHub, state: SourceState, info: PlaybackInfo, size: Dp, filter: ColorFilter?) {
    val reflection = LocalCarSkin.current.cover.reflection
    val queue = remember(state.queue) { state.queue.map { QueueTrack(it.id, it.title, it.subtitle, it.current, it.art, it.artUri, it.artData, it.owner) } }
    val covers = remember(hub) {
        CoverSource(
            cached = { hub.cachedArt(it.artUri, it.artData, it.owner, ROW_ART_PX) },
            load = { hub.loadArt(it.artUri, it.artData, it.owner, ROW_ART_PX) },
        )
    }
    CoverRow(queue, info.title, info.art, size, covers, reflection, filter, Modifier.fillMaxWidth().height(if (reflection) size * (1f + REFLECTION) else size))
}
