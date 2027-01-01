package net.prototux.aare.ui.theme

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The glass of a theme's cards over a live map (`Modifier.glass`), by day or at night. */
@Immutable
data class GlassLook(
    /** Over the map, translucent: text has to read on it over a white map as over a black one. */
    val tint: Color,
    /** Glass that shows more of the map than [tint] can. Where it can't be drawn (before Android 13, over a hosted app's map), [tint] is. */
    val clear: ClearGlass? = null,
    /** Light in the glass, and a card's own color behind it; null: it is the same all over. */
    val gradient: CardGradient? = null,
    /** Strong colors on the move in the glass; null: none. */
    val flow: ColorFlow? = null,
)

/**
 * The light in a pane of glass, from its upper corner, and how much darker it gets towards its lower
 * edge ([shade]). A card on it can have a light of its own behind it: whatever color that is, the sky's
 * or a white cover's, it is taken no lighter than [lightest], for the text on it.
 */
@Immutable
data class CardGradient(
    /** The theme's, for every pane. */
    val base: Color,
    /** How much of a card's own color goes into its light, from 0 to 1. */
    val own: Float,
    val strength: Float = 0.80f,
    /** As a luminance; the default is about that of dark glass over a white map. */
    val lightest: Float = 0.08f,
    val shade: Float = 0.22f,
) {
    /** The light of a card of [color]; null: the pane's. */
    fun of(color: Color?): Color {
        val mixed = if (color == null) base else lerp(base, color, own)
        val k = (lightest / mixed.luminance().coerceAtLeast(0.0001f)).coerceAtMost(1f)
        if (k == 1f) return mixed
        val linear = mixed.convert(ColorSpaces.LinearSrgb)
        return Color(linear.red * k, linear.green * k, linear.blue * k, 1f, ColorSpaces.LinearSrgb).convert(ColorSpaces.Srgb)
    }

    /** That light, gone at [radius] from its [center]: a card's is the weaker one, in the pane's, and has no edge one could see. */
    fun brush(color: Color?, center: Offset, radius: Float): Brush = of(color).let {
        val most = if (color == null) strength else strength * 0.6f
        Brush.radialGradient(0f to it.copy(alpha = most), 0.35f to it.copy(alpha = most * 0.66f), 0.7f to it.copy(alpha = most * 0.18f), 1f to it.copy(alpha = 0f), center = center, radius = radius)
    }
}

/** The color a picture is remembered by: its average, the strong colors counting for more than the gray. */
internal fun pictureColor(pixels: IntArray): Color? {
    var r = 0.0; var g = 0.0; var b = 0.0; var sum = 0.0
    for (p in pixels) {
        if (p ushr 24 < 128) continue
        val (pr, pg, pb) = Triple(p shr 16 and 255, p shr 8 and 255, p and 255)
        val weight = 1.0 + (maxOf(pr, pg, pb) - minOf(pr, pg, pb))
        r += pr * weight; g += pg * weight; b += pb * weight; sum += weight
    }
    return if (sum == 0.0) null else Color((r / sum / 255).toFloat(), (g / sum / 255).toFloat(), (b / sum / 255).toFloat())
}

/** [pictureColor] of a cover; null if it can't be read. */
internal fun pictureColor(cover: Bitmap): Color? = runCatching {
    // One in graphics memory can't be read.
    val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && cover.config == Bitmap.Config.HARDWARE) cover.copy(Bitmap.Config.ARGB_8888, false) else cover
    val small = Bitmap.createScaledBitmap(readable, SIDE, SIDE, true)
    pictureColor(IntArray(SIDE * SIDE).also { small.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) })
}.getOrNull()

private const val SIDE = 16
