package net.prototux.aare.ui.car

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Motion

/** Where the row gets the covers of other tracks: in memory already, or loaded off the main thread (null: there is none). */
@Stable
internal class CoverSource(val cached: (QueueTrack) -> Bitmap?, val load: suspend (QueueTrack) -> Bitmap?)

/** The size covers at the sides are loaded in: they are turned away, and smaller than the one in the middle. */
internal const val ROW_ART_PX = 256

/** The dashboard's [CoverSource]. */
@Composable
internal fun rememberDashCovers(): CoverSource {
    val hooks = LocalDashCardHooks.current
    return remember(hooks) {
        CoverSource(
            cached = { hooks.cachedMediaArt(it.artUri, it.artData, it.owner, ROW_ART_PX) },
            load = { hooks.loadMediaArt(it.artUri, it.artData, it.owner, ROW_ART_PX) },
        )
    }
}

/** A cover of the row: the queue's track at [index], [slot] places from the one playing (before it: negative). */
internal data class RowPlace(val slot: Int, val index: Int)

/**
 * The [each] nearest tracks with a cover on both sides of the playing one ([now]), which is always there itself. Tracks
 * without one ([has]) leave no gap. Looks [ROW_REACH] tracks far at most: a long queue without covers isn't tried in full.
 */
internal fun rowPlaces(size: Int, now: Int, each: Int, has: (Int) -> Boolean): List<RowPlace> {
    if (now !in 0 until size) return emptyList()
    val before = (now - 1 downTo maxOf(0, now - ROW_REACH)).asSequence().filter(has).take(each).toList()
    val after = (now + 1..minOf(size - 1, now + ROW_REACH)).asSequence().filter(has).take(each).toList()
    return before.mapIndexed { i, index -> RowPlace(-1 - i, index) }.reversed() + RowPlace(0, now) + after.mapIndexed { i, index -> RowPlace(i + 1, index) }
}

private const val ROW_REACH = 20

/** Where the row starts moving from when another track plays: the place the last one has now. Far away or gone: no movement. */
internal fun rowStart(places: List<RowPlace>, keys: List<String>, last: String?): Float =
    last?.let { key -> places.firstOrNull { keys[it.index] == key }?.slot?.toFloat() } ?: 0f

/** How many covers fit whole on each side of one [cover] large in a row [width] wide. */
internal fun rowSides(width: Dp, cover: Dp): Int =
    if (cover <= 0.dp) 0 else (1 + ((width / cover / 2 - FIRST_SIDE - 0.2f) / NEXT_SIDE).toInt()).coerceIn(1, 4)

/** How far from the middle a cover is drawn, in covers; [d]: its distance in places, a fraction while the row moves. */
internal fun rowShift(d: Float): Float = FIRST_SIDE * d.coerceIn(-1f, 1f) + NEXT_SIDE * (abs(d) - 1).coerceAtLeast(0f) * sign(d)

private const val FIRST_SIDE = 0.62f
private const val NEXT_SIDE = 0.25f
private const val SIDE_TURN = 58f
private const val ROW_MS = 450

/**
 * The queue's covers in a row: the playing one in the middle, [cover] large, those before and after it turned away at the
 * sides. Only the playing one when the player shares no queue. Nothing in here can be touched: the card opens the player.
 */
@Composable
internal fun CoverRow(
    queue: List<QueueTrack>, title: String?, playing: Bitmap?, cover: Dp, source: CoverSource, reflection: Boolean, filter: ColorFilter?, modifier: Modifier,
) {
    val now = remember(queue) { queue.indexOfFirst { it.current } }
    val keys = remember(queue) { queueRowKeys(queue) }
    // Tracks that name a cover which then can't be loaded.
    val missing = remember { mutableStateMapOf<String, Boolean>() }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.TopCenter) {
        if (now < 0) {
            RowCover(playing, cover, reflection, filter)
            return@BoxWithConstraints
        }
        val places = rowPlaces(queue.size, now, rowSides(maxWidth, cover)) { queue[it].hasCover && missingKey(keys[it], queue[it]) !in missing }
        val moves = LocalCarSkin.current.motion.kind != Motion.NONE
        val last = remember { arrayOfNulls<String>(1) }
        // Made together with the new order, so the row is never drawn in its final place before it moves there.
        val at = remember(keys[now]) {
            Animatable(if (moves) rowStart(places, keys, last[0]) else 0f).also { last[0] = keys[now] }
        }
        LaunchedEffect(at) { at.animateTo(0f, tween(ROW_MS)) }
        val shade = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 1f)
        for (place in places) key(keys[place.index]) {
            val track = queue[place.index]
            val own = rememberRowArt(track, source) { missing[missingKey(keys[place.index], track)] = true }
            // The player's picture is larger than the queue's, but for a moment it can still be the last track's.
            val art = if (place.slot != 0) own else if (track.title == title) playing ?: own else own ?: playing
            Column(
                Modifier.zIndex(-abs(place.slot).toFloat())
                    .absoluteOffset { IntOffset((cover.toPx() * rowShift(place.slot - at.value)).roundToInt(), 0) }
                    .graphicsLayer {
                        val side = (place.slot - at.value).coerceIn(-1f, 1f)
                        rotationY = -SIDE_TURN * side
                        cameraDistance = 9f * density
                        val s = 1f - 0.12f * abs(side)
                        scaleX = s
                        scaleY = s
                    },
            ) {
                // Those at the sides step back a little.
                RowCover(art, cover, reflection, filter) { abs((place.slot - at.value).coerceIn(-1f, 1f)).let { shade.copy(alpha = 0.3f * it) } }
            }
        }
    }
}

/** Players number their queues from the start again, so the key alone would stand for a track of the last one too. */
private fun missingKey(key: String, track: QueueTrack): String = "$key ${track.artUri}"

private val QueueTrack.hasCover: Boolean get() = art != null || artUri != null || artData != null

/** One cover with its reflection. [veil]: what is laid over it, read while drawing. */
@Composable
private fun RowCover(art: Bitmap?, side: Dp, reflection: Boolean, filter: ColorFilter?, veil: () -> Color = { Color.Transparent }) {
    Column {
        CoverPicture(art, Modifier.size(side).drawWithContent { drawContent(); drawRect(veil()) }, RectangleShape, filter)
        if (reflection && art != null) CoverReflection(art, side, filter)
    }
}

/** [track]'s own cover; null while it loads. [onMissing]: it has none after all. */
@Composable
private fun rememberRowArt(track: QueueTrack, source: CoverSource, onMissing: () -> Unit): Bitmap? {
    var loaded by remember(track.id, track.title, track.artUri, source) { mutableStateOf(track.art ?: source.cached(track)) }
    LaunchedEffect(track.id, track.title, track.artUri, source) {
        if (loaded != null || !track.hasCover) return@LaunchedEffect
        loaded = source.load(track)
        // The playing track stays in the row without one.
        if (loaded == null && !track.current) onMissing()
    }
    return track.art ?: loaded
}
