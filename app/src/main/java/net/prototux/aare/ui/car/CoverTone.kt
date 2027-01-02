package net.prototux.aare.ui.car

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs

/** One tone taken from a cover: its [hue] (0 until 360) and how colourful the cover is ([strength], 0: grey, 1: strongly). */
@Immutable
internal data class CoverTone(val hue: Float, val strength: Float)

/**
 * The tone of a cover from a small copy's [pixels] (ARGB). Hues are collected in steps and the strongest one wins:
 * the average of a whole cover with two colours is a brown that is in neither.
 */
internal fun coverTone(pixels: IntArray): CoverTone {
    val weights = FloatArray(HUE_STEPS)
    var total = 0f
    for (p in pixels) {
        val c = chroma(p)
        if (c <= 0f) continue
        weights[hueStep(p)] += c
        total += c
    }
    val mean = if (pixels.isEmpty()) 0f else total / pixels.size
    if (mean < GREY) return CoverTone(0f, 0f)
    fun near(i: Int) = weights[i] + 0.5f * (weights[(i + 1) % HUE_STEPS] + weights[(i + HUE_STEPS - 1) % HUE_STEPS])
    val best = weights.indices.maxBy(::near)
    // The average of the pixels of that hue and the ones next to it, the colourful ones counting more.
    var r = 0f
    var g = 0f
    var b = 0f
    for (p in pixels) {
        val c = chroma(p)
        if (c <= 0f) continue
        val apart = abs(hueStep(p) - best)
        if (minOf(apart, HUE_STEPS - apart) > 1) continue
        r += red(p) * c; g += green(p) * c; b += blue(p) * c
    }
    return CoverTone(hue(r, g, b), (mean / STRONG).coerceIn(0.35f, 1f))
}

private const val HUE_STEPS = 12
/** Below this mean colourfulness a cover counts as black and white. */
private const val GREY = 0.03f
/** From this one on its tone is as strong as it gets. */
private const val STRONG = 0.25f

private fun red(p: Int) = (p shr 16 and 0xFF) / 255f
private fun green(p: Int) = (p shr 8 and 0xFF) / 255f
private fun blue(p: Int) = (p and 0xFF) / 255f
private fun chroma(p: Int): Float = maxOf(red(p), green(p), blue(p)) - minOf(red(p), green(p), blue(p))
private fun hueStep(p: Int): Int = (hue(red(p), green(p), blue(p)) / 360f * HUE_STEPS).toInt().coerceIn(0, HUE_STEPS - 1)

/** The hue of a colour, 0 until 360; 0 for a grey. The channels can have any common scale. */
private fun hue(r: Float, g: Float, b: Float): Float {
    val max = maxOf(r, g, b)
    val d = max - minOf(r, g, b)
    if (d <= 0f) return 0f
    val h = when (max) {
        r -> (g - b) / d
        g -> (b - r) / d + 2
        else -> (r - g) / d + 4
    } * 60f
    return if (h < 0f) h + 360f else if (h >= 360f) h - 360f else h
}

/** The colours of a card in a cover's tone. Text and buttons read on it at [READABLE] or more, whatever the cover. */
@Immutable
internal data class ToneColors(val card: Color, val ink: Color, val sub: Color, val accent: Color, val onAccent: Color)

internal fun toneColors(tone: CoverTone, night: Boolean): ToneColors {
    fun c(saturation: Float, lightness: Float) = Color.hsl(tone.hue.coerceIn(0f, 360f), (saturation * tone.strength).coerceIn(0f, 1f), lightness)
    val card = if (night) c(0.44f, 0.16f) else c(0.34f, 0.89f)
    val accent = coverReadable(if (night) c(0.75f, 0.70f) else c(0.80f, 0.25f), card)
    return ToneColors(
        card = card,
        ink = coverReadable(if (night) c(0.50f, 0.94f) else c(0.42f, 0.12f), card),
        sub = coverReadable(if (night) c(0.29f, 0.78f) else c(0.25f, 0.28f), card),
        accent = accent,
        onAccent = coverReadable(if (night) c(0.78f, 0.09f) else Color.White, accent),
    )
}

/** The theme's colours with a card, its text and its buttons in one tone. */
internal fun ColorScheme.toned(t: ToneColors): ColorScheme {
    val raised = lerp(t.card, t.accent, 0.16f)
    val onRaised = coverReadable(t.ink, raised)
    return copy(
        primary = t.accent, onPrimary = t.onAccent,
        background = t.card, onBackground = t.ink,
        surface = t.card, onSurface = t.ink, onSurfaceVariant = t.sub,
        surfaceContainer = t.card, surfaceContainerHigh = raised, surfaceContainerHighest = raised,
        secondaryContainer = raised, onSecondaryContainer = onRaised,
        outline = lerp(t.card, t.sub, 0.6f), outlineVariant = lerp(t.card, t.sub, 0.3f),
    )
}

/** The theme's colours for what is drawn on a shaded cover ([coverShade]): light, by day too. */
internal fun ColorScheme.overCover(): ColorScheme = copy(
    primary = Color.White, onPrimary = Color(0xFF202124),
    onSurface = Color.White, onSurfaceVariant = OVER_COVER_SUB,
    surfaceContainer = Color(0xFF202124), surfaceContainerHigh = Color(0xFF303134), surfaceContainerHighest = Color(0xFF303134),
    secondaryContainer = Color.White.copy(alpha = 0.25f), onSecondaryContainer = Color.White,
    outline = Color.White.copy(alpha = 0.6f), outlineVariant = Color.White.copy(alpha = 0.3f),
)

internal val OVER_COVER_SUB = Color(0xFFE3E5E8)

/**
 * The shade over a cover that fills a card: the picture stays clear above [textFrom] (a fraction of the height), and from
 * there down it's dark enough for white text on a white cover.
 */
internal fun coverShade(textFrom: Float): Array<Pair<Float, Color>> {
    val from = textFrom.coerceIn(0.1f, 0.98f)
    return arrayOf(
        0f to Color.Black.copy(alpha = 0.05f),
        from * 0.55f to Color.Black.copy(alpha = 0.20f),
        from to Color.Black.copy(alpha = SHADE_AT_TEXT),
        1f to Color.Black.copy(alpha = 0.86f),
    )
}

internal const val SHADE_AT_TEXT = 0.64f

/** What text needs to read on its background (WCAG AA). */
internal const val READABLE = 4.5f

internal fun coverContrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/**
 * Whether [text] is a light one, for a dark ground, however dim it is: what reads on black is above this, what reads on
 * white below it.
 */
internal fun isLightText(text: Color): Boolean = text.luminance() > 0.18f

/** [color], lightened or darkened (whichever way leads away from [on]) until it reads on it. */
internal fun coverReadable(color: Color, on: Color, min: Float = READABLE): Color {
    // A little more than asked for: colours are rounded to 8 bits on their way to the screen.
    val need = min + 0.1f
    if (coverContrast(color, on) >= need) return color
    val end = if (coverContrast(Color.White, on) >= coverContrast(Color.Black, on)) Color.White else Color.Black
    for (i in 1..20) {
        val c = lerp(color, end, i / 20f)
        if (coverContrast(c, on) >= need) return c
    }
    return end
}

/**
 * The dark and the light end of a cover drawn in one colour: the card's [surface] and the text's colour [ink], whichever
 * way round the theme has them, the card's end a little beyond it so the picture stands out from the card.
 */
internal fun oneColorEnds(surface: Color, ink: Color): Pair<Color, Color> {
    val card = surface.compositeOver(if (isLightText(ink)) Color.Black else Color.White).copy(alpha = 1f)
    val solid = ink.copy(alpha = 1f)
    return if (solid.luminance() > card.luminance()) lerp(card, Color.Black, 0.5f) to solid else solid to lerp(card, Color.White, 0.3f)
}

/** The matrix (4 rows of 5) that draws a picture in shades from [dark] to [light] by its brightness. */
internal fun oneColorMatrix(dark: Color, light: Color): FloatArray {
    fun row(from: Float, to: Float): FloatArray {
        val e = to - from
        return floatArrayOf(0.30f * e, 0.59f * e, 0.11f * e, 0f, from * 255f)
    }
    return row(dark.red, light.red) + row(dark.green, light.green) + row(dark.blue, light.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
}

/**
 * A small copy of a cover ([side] x [side] [pixels]) blurred, and kept dark at night and light by day, so text reads on
 * it. Drawn large it's the blur behind a card: made once, and the same on every Android version.
 */
internal fun blurredCover(pixels: IntArray, side: Int, night: Boolean): IntArray {
    var now = pixels
    repeat(2) { now = boxBlur(now, side) }
    return IntArray(now.size) { i ->
        val p = now[i]
        val top = maxOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
        val low = minOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
        fun fit(v: Int): Int = when {
            // Scaled down as a whole, so the hue stays.
            night && top > NIGHT_MOST -> v * NIGHT_MOST / top
            !night && low < DAY_LEAST -> 255 - (255 - v) * (255 - DAY_LEAST) / (255 - low)
            else -> v
        }
        (0xFF shl 24) or (fit(p shr 16 and 0xFF) shl 16) or (fit(p shr 8 and 0xFF) shl 8) or fit(p and 0xFF)
    }
}

private const val NIGHT_MOST = 120
private const val DAY_LEAST = 150

private const val BLUR_MOST = 0.6f

/**
 * How strongly a [blurredCover] shows over the [card]'s own colour: as much as leaves all [texts] readable whatever the
 * cover is, or as readable as they are on the card alone.
 */
internal fun blurAlpha(card: Color, texts: List<Color>, night: Boolean): Float {
    val under = card.compositeOver(if (night) Color.Black else Color.White)
    val end = if (night) NIGHT_MOST else DAY_LEAST
    val worst = Color(end, end, end)
    for (i in 12 downTo 1) {
        val alpha = BLUR_MOST * i / 12
        val behind = worst.copy(alpha = alpha).compositeOver(under)
        if (texts.all { coverContrast(it, behind) >= minOf(READABLE, coverContrast(it, under)) }) return alpha
    }
    return 0f
}

/** Each pixel the mean of the 5 x 5 around it (fewer at the edges). */
private fun boxBlur(src: IntArray, side: Int): IntArray = IntArray(src.size) { i ->
    val x = i % side
    val y = i / side
    var r = 0
    var g = 0
    var b = 0
    var n = 0
    for (yy in maxOf(0, y - 2)..minOf(side - 1, y + 2)) for (xx in maxOf(0, x - 2)..minOf(side - 1, x + 2)) {
        val p = src[yy * side + xx]
        r += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF
        n++
    }
    (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
}
