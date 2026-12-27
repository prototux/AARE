package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import java.util.WeakHashMap

/*
 * How things move on the car screen. Every movement answers a touch or says what has changed, and is over
 * in about a third of a second: a driver's eyes shouldn't be kept waiting for it.
 */

/** Something changing its size or place: off at once, and gently to a stop, never past it. */
internal fun <T> gliding(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f)

/** How long that takes, near enough, for what has to wait for it. */
internal const val GLIDE_MS = 300L

/** One thing in place of another: that is gone before this one comes, so that the two are never read through each other. */
internal fun fadeThrough() = ContentTransform(fadeIn(tween(200, delayMillis = 70)), fadeOut(tween(90)), sizeTransform = null)

/** The same thing laid out for another size, over how it was: what is in the same place in both stays there, and seems not to change. */
internal fun reshaped() = ContentTransform(fadeIn(tween(180)), fadeOut(tween(160, delayMillis = 50)), sizeTransform = null)

/**
 * One screen in place of another. A page of AARE's own ([page]) comes up a little as it fades in. A map or an
 * app only fades: it may be a surface of its own, which wouldn't move along.
 */
internal fun screenChange(page: Boolean, leavesPage: Boolean): ContentTransform {
    val fadeIn = fadeIn(tween(220, delayMillis = 60))
    val fadeOut = fadeOut(tween(110))
    return (if (page) fadeIn + scaleIn(tween(300, easing = LinearOutSlowInEasing), initialScale = 0.95f) else fadeIn) togetherWith
        (if (leavesPage) fadeOut + scaleOut(tween(110), targetScale = 0.98f) else fadeOut)
}

/** [content] of what is on now, a song's for one; with another [key], the next one's comes up in its place. */
@Composable
internal fun <T> Turning(value: T, key: (T) -> Any?, modifier: Modifier = Modifier, alignment: Alignment = Alignment.CenterStart, content: @Composable (T) -> Unit) =
    AnimatedContent(value, modifier, transitionSpec = {
        (fadeIn(tween(240, delayMillis = 30)) + slideInVertically(tween(320, easing = LinearOutSlowInEasing)) { it / 3 }) togetherWith
            (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 4 }) using null
    }, contentAlignment = alignment, contentKey = key, label = "turning") { content(it) }

/** As [Turning], for a picture: the next one comes up over the one before, which stays until it is covered. */
@Composable
internal fun <T> Covering(value: T, key: (T) -> Any?, content: @Composable (T) -> Unit) =
    AnimatedContent(value, transitionSpec = { fadeIn(tween(260)) togetherWith ExitTransition.KeepUntilTransitionsFinished using null },
        contentKey = key, label = "covering") { content(it) }

/** A button's picture turning into another: play into pause. */
internal fun iconChange() = ContentTransform(
    fadeIn(tween(140, delayMillis = 40)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 700f), initialScale = 0.6f),
    fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.6f), sizeTransform = null)

/** What is on a button gives way under the finger and springs back. */
@Composable
internal fun Modifier.springs(presses: InteractionSource): Modifier {
    val pressed by presses.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.82f else 1f, if (pressed) tween(70) else spring(dampingRatio = 0.45f, stiffness = 650f), label = "press")
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/**
 * [picture] in the size it is drawn, [side] across at its narrowest. Drawn much smaller than it is, a picture is
 * made from a few of its pixels, and its thin lines and small letters come out rough.
 */
@Composable
internal fun sharp(picture: Bitmap, side: Dp): ImageBitmap {
    val px = with(LocalDensity.current) { side.roundToPx() }
    return remember(picture, px) { Shrunk.of(picture, px).asImageBitmap() }
}

/**
 * Pictures made smaller ([shrunk]) once for each size they are drawn in, not each time they come on the screen: the list
 * of apps has dozens, and made them all while it was to fade in.
 */
internal val Shrunk = MadeOnce<Bitmap> { picture, px -> runCatching { shrunk(picture, px) }.getOrDefault(picture) }

/** What [make] makes of a picture for a size, kept as long as that picture is. Any thread. */
internal class MadeOnce<P : Any>(private val make: (P, Int) -> P) {
    private val made = WeakHashMap<P, HashMap<Int, P>>()

    fun of(picture: P, px: Int): P {
        synchronized(made) { made[picture]?.get(px) }?.let { return it }
        val new = make(picture, px)
        // The same one, being large enough, would keep itself for good.
        if (new !== picture) synchronized(made) {
            val sizes = made.getOrPut(picture) { HashMap() }
            if (sizes.size >= MOST_SIZES) sizes.clear()
            sizes[px] = new
        }
        return new
    }

    private companion object {
        /** One picture is drawn in two or three: in the bar, in the list, on a card. */
        const val MOST_SIZES = 4
    }
}

/**
 * A film's cover without the black bars a 4:3 or square picture has above and below it; [picture] itself if it has
 * none. Cut to a square with them, it would lose its sides and keep the bars.
 */
internal fun withoutBars(picture: Bitmap): Bitmap {
    val bar = filmBar(picture.width, picture.height)
    if (bar == 0) return picture
    return runCatching {
        // One in graphics memory can't be read.
        val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
        val rows = bar - BAR_EDGE
        val pixels = IntArray(picture.width * rows)
        val black = listOf(0, picture.height - rows).all { y ->
            readable.getPixels(pixels, 0, picture.width, 0, y, picture.width, rows)
            allBlack(pixels)
        }
        if (black) Bitmap.createBitmap(readable, 0, bar, picture.width, picture.height - 2 * bar) else picture
    }.getOrDefault(picture)
}

/** The rows above a 16:9 film in the middle of a picture of [width] x [height]; 0 if they are too few to be bars. */
internal fun filmBar(width: Int, height: Int): Int = ((height - width * 9 / 16) / 2).takeIf { it >= height / 12 && it > BAR_EDGE } ?: 0

/** Black as a compressed picture has it. */
internal fun allBlack(pixels: IntArray): Boolean = pixels.all { maxOf(it shr 16 and 255, it shr 8 and 255, it and 255) < 28 }

/** The film's edge runs into the bar by so many rows. */
private const val BAR_EDGE = 3

/** [picture] without its details, to lie behind something: shrunk to a few pixels and made larger again by doubling, which leaves no steps. */
internal fun outOfFocus(picture: Bitmap): Bitmap = runCatching {
    var out = shrunk(picture, 12)
    repeat(4) { out = Bitmap.createScaledBitmap(out, out.width * 2, out.height * 2, true) }
    out
}.getOrDefault(picture)

/** [picture] made smaller until its shorter side is [px], by halves, so that every pixel of it counts; itself if it is no larger. */
internal fun shrunk(picture: Bitmap, px: Int): Bitmap {
    if (px <= 0 || minOf(picture.width, picture.height) <= px) return picture
    // One in graphics memory can't be scaled by hand.
    var out = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
    for ((w, h) in shrinkingSizes(picture.width, picture.height, px)) out = Bitmap.createScaledBitmap(out, w, h, true)
    return out
}

/** The sizes on the way from [w] x [h] to one [px] at its narrowest, none less than half the one before. */
internal fun shrinkingSizes(w: Int, h: Int, px: Int): List<Pair<Int, Int>> = buildList {
    val narrow = minOf(w, h)
    var side = narrow
    while (side > px) {
        side = maxOf((side + 1) / 2, px)
        // Each from the picture's own size: rounded again and again it would lose its shape.
        add((w.toLong() * side + narrow / 2).div(narrow).toInt() to (h.toLong() * side + narrow / 2).div(narrow).toInt())
    }
}
