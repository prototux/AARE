package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.ui.theme.LocalCarColors

// How a cover is drawn and what it does to the colours around it (CoverLook). The rules are in CoverTone.kt.

/** True where the applied colours are a night's: light text. */
@Composable
private fun lightText(): Boolean = MaterialTheme.colorScheme.onSurface.luminance() > 0.5f

/**
 * [content] in [scheme], where the cover sets the colours; null: in the theme's. The theme's colours for what runs and for
 * digits are made for its own cards, so they follow too.
 */
@Composable
internal fun CoverColors(scheme: ColorScheme?, content: @Composable () -> Unit) {
    val colors = LocalCarColors.current
    val own = remember(colors, scheme) { if (scheme == null) colors else colors.copy(run = null, display = null) }
    // One branch either way: the cover can come and go without the buttons losing the knob's focus.
    MaterialTheme(colorScheme = scheme ?: MaterialTheme.colorScheme) {
        CompositionLocalProvider(LocalCarColors provides own, LocalContentColor provides (scheme?.onSurface ?: LocalContentColor.current), content = content)
    }
}

/** The theme's colours in the tone of [art]; null without a cover, or until its tone is known the first time. */
@Composable
internal fun rememberTonedScheme(art: Bitmap?): ColorScheme? {
    val tone = rememberFromCover(art, tones, TONE_SIDE) { coverTone(it) } ?: return null
    val scheme = MaterialTheme.colorScheme
    val night = lightText()
    return remember(tone, scheme, night) { scheme.toned(toneColors(tone, night)) }
}

/** [art] blurred, to be drawn large behind a card ([blurredCover]); null without one. */
@Composable
internal fun rememberBlurredCover(art: Bitmap?): ImageBitmap? {
    val night = lightText()
    return rememberFromCover(art, if (night) nightBlurs else dayBlurs, BLUR_SIDE) { pixels ->
        Bitmap.createBitmap(blurredCover(pixels, BLUR_SIDE, night), BLUR_SIDE, BLUR_SIDE, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

private const val TONE_SIDE = 24
private const val BLUR_SIDE = 32

/** What was worked out per cover, as long as the cover itself is in memory: coming back to the dashboard shows it at once. */
private val tones: MutableMap<Bitmap, CoverTone> = Collections.synchronizedMap(WeakHashMap())
private val nightBlurs: MutableMap<Bitmap, ImageBitmap> = Collections.synchronizedMap(WeakHashMap())
private val dayBlurs: MutableMap<Bitmap, ImageBitmap> = Collections.synchronizedMap(WeakHashMap())

/** [make] of a small copy of [art], once per cover and off the main thread. Until a new cover's is there, the last one's stays. */
@Composable
private fun <T : Any> rememberFromCover(art: Bitmap?, known: MutableMap<Bitmap, T>, side: Int, make: (IntArray) -> T): T? {
    var last by remember(known) { mutableStateOf<T?>(null) }
    LaunchedEffect(art, known) {
        last = if (art == null) null else known[art] ?: withContext(Dispatchers.Default) { smallCopy(art, side)?.let(make) }?.also { known[art] = it }
    }
    return if (art == null) null else known[art] ?: last
}

/** [side] x [side] pixels of [art]; null when it can't be read. */
private fun smallCopy(art: Bitmap, side: Int): IntArray? = try {
    val small = Bitmap.createScaledBitmap(art, side, side, true)
    IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
} catch (e: RuntimeException) {
    // Recycled by the player meanwhile, or kept in graphics memory where its pixels can't be read.
    Log.d("AareMedia", "no colours from the cover: $e")
    null
}

/** Draws a cover in shades of the text's colour. */
@Composable
internal fun rememberOneColor(): ColorFilter {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme.surfaceContainer, scheme.onSurface) {
        val (dark, light) = oneColorEnds(scheme.surfaceContainer, scheme.onSurface)
        ColorFilter.colorMatrix(ColorMatrix(oneColorMatrix(dark, light)))
    }
}

/** A cover, or the note where there is none. */
@Composable
internal fun CoverPicture(art: Bitmap?, modifier: Modifier, shape: Shape, filter: ColorFilter?) {
    if (art != null) {
        Image(art.asImageBitmap(), null, modifier.clip(shape), contentScale = ContentScale.Crop, colorFilter = filter)
    } else {
        Box(modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.fillMaxSize(0.5f))
        }
    }
}

/** How much of a cover its reflection shows, as a share of its height. */
internal const val REFLECTION = 0.3f

/** The lower part of a cover [side] large upside down, fading out downwards: what it would throw on a shiny floor below it. */
@Composable
internal fun CoverReflection(art: Bitmap, side: Dp, filter: ColorFilter?) {
    Box(
        Modifier.size(side, side * REFLECTION).clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val fade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent))
            onDrawWithContent {
                drawContent()
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
        },
    ) {
        Image(
            art.asImageBitmap(), null, Modifier.offset(y = 2.dp).size(side, side * REFLECTION).graphicsLayer { scaleY = -1f },
            alignment = Alignment.BottomCenter, contentScale = ContentScale.Crop, colorFilter = filter,
        )
    }
}

/** The blurred cover behind a card, and the card's colour rising from below as with the faint one. */
@Composable
internal fun BlurredBackground(art: Bitmap?, over: Color) {
    val blurred = rememberBlurredCover(art) ?: return
    val scheme = MaterialTheme.colorScheme
    val night = lightText()
    val alpha = remember(over, scheme, night) { blurAlpha(over, listOf(scheme.onSurface, scheme.onSurfaceVariant), night) }
    Image(blurred, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = alpha)
    val fade = remember(over) { Brush.verticalGradient(listOf(Color.Transparent, over)) }
    Box(Modifier.fillMaxSize().background(fade))
}

/** A cover from edge to edge, dark from [textFrom] down for the text on it ([coverShade]). */
@Composable
internal fun FullCover(art: Bitmap, textFrom: Float, filter: ColorFilter?) {
    Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = filter)
    val shade = remember(textFrom) { Brush.verticalGradient(*coverShade(textFrom)) }
    Box(Modifier.fillMaxSize().background(shade))
}
