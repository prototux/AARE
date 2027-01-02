package net.prototux.aare.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

/** The colours a theme file names, for one of day or night; null: the base's, or what follows from the others. */
@Immutable
internal data class ThemeColors(
    val background: Color? = null,
    val card: Color? = null,
    val text: Color? = null,
    val accent: Color? = null,
    /** See the same names in [CarColors]. */
    val run: Color? = null,
    val warn: Color? = null,
    val display: Color? = null,
    val dial: Color? = null,
    val dialInk: Color? = null,
    val icon: Color? = null,
    /** Lines around and between cards. */
    val line: Color? = null,
    val layoutIcon: LayoutIconColors? = null,
) {
    /** Whether it changes what things stand on: then every surface is made from it. */
    val surfaces: Boolean get() = background != null || card != null || text != null
}

/** One of a theme's two sets of colours: by day or by night. */
internal class Painted(val scheme: ColorScheme, val colors: CarColors, val backdrop: List<Color>)

/**
 * These with the few colours of [named] in them, and everything that follows from those. What is derived is always as
 * readable as the named colours let it be, so only they can be at fault in [weakContrasts].
 */
internal fun Painted.with(named: ThemeColors): Painted {
    if (named == ThemeColors()) return this
    val ground = named.background ?: scheme.background.takeIf { it.alpha == 1f } ?: (backdrop.firstOrNull() ?: Color.Black)
    val card = named.card ?: scheme.surfaceContainer.compositeOver(ground)
    val text = named.text ?: scheme.onSurface.compositeOver(card).readOn(ground, card)
    var s = if (named.surfaces) scheme.onSurfaces(ground, card, text) else scheme
    if (named.surfaces || named.accent != null) s = s.withPrimary(named.accent ?: s.primary.compositeOver(card).seenOn(card, text), card, text)
    named.line?.let { s = s.copy(outline = it, outlineVariant = lerp(card, it, 0.4f)) }
    // The base's own colours for a state were chosen for its surfaces.
    fun seen(c: Color) = if (named.surfaces) c.seenOn(ground, text).seenOn(card, text) else c
    val x = colors.copy(
        red = seen(colors.red), green = seen(colors.green), blue = seen(colors.blue), yellow = seen(colors.yellow),
        run = named.run ?: colors.run?.let(::seen), warn = named.warn ?: colors.warn?.let(::seen), display = named.display ?: colors.display?.let(::seen),
        // A dial of the base was drawn for the base's text.
        dial = named.dial ?: colors.dial?.takeUnless { named.surfaces }, dialInk = named.dialInk ?: colors.dialInk?.takeUnless { named.surfaces || named.dial != null },
        icon = named.icon ?: colors.icon?.let(::seen), layoutIcon = named.layoutIcon ?: colors.layoutIcon,
    )
    // The bar stands on the lowest surface and marks the open app in the accent or as running: those are seen on a card.
    if (named.surfaces && listOfNotNull(s.primary, x.run).any { contrast(it, ground) < ICON_CONTRAST }) s = s.copy(surfaceContainerLowest = card)
    return Painted(s, x, if (named.surfaces) emptyList() else backdrop)
}

/** Every surface made from the screen's [ground], a [card] and the [text] on them. */
private fun ColorScheme.onSurfaces(ground: Color, card: Color, text: Color): ColorScheme {
    fun readable(c: Color) = contrast(text, c) >= TEXT_CONTRAST
    fun raised(share: Float) = card.towards(text, share, ::readable)
    val highest = raised(0.10f)
    val quiet = text.towards(card, 0.3f) { q -> listOf(ground, card, highest).all { contrast(q, it) >= TEXT_CONTRAST } }
    val line = lerp(card, text, 0.38f)
    val third = tertiary.seenOn(card, text)
    return copy(
        background = ground, onBackground = text, surface = ground, onSurface = text,
        surfaceVariant = raised(0.06f), onSurfaceVariant = quiet,
        surfaceDim = ground, surfaceBright = highest,
        surfaceContainerLowest = ground, surfaceContainerLow = lerp(ground, card, 0.5f), surfaceContainer = card,
        surfaceContainerHigh = raised(0.05f), surfaceContainerHighest = highest,
        inverseSurface = text, inverseOnSurface = ground,
        secondary = quiet, onSecondary = ground, secondaryContainer = raised(0.12f), onSecondaryContainer = text,
        tertiary = third, onTertiary = inkOn(third),
        tertiaryContainer = card.towards(third, 0.25f, ::readable), onTertiaryContainer = text,
        outline = line, outlineVariant = lerp(card, line, 0.4f),
        error = error.seenOn(card, text),
    )
}

private fun ColorScheme.withPrimary(accent: Color, card: Color, text: Color): ColorScheme {
    val container = card.towards(accent, 0.28f) { contrast(text, it) >= TEXT_CONTRAST }
    return copy(
        primary = accent, onPrimary = inkOn(accent), surfaceTint = accent,
        primaryContainer = container, onPrimaryContainer = text.towards(accent, 0.25f) { contrast(it, container) >= TEXT_CONTRAST },
    )
}

/** An accent in one color of the user's or a file's own: [CarAccents] has the tones of the named ones by hand. */
internal fun accentOf(color: Color): CarAccent {
    fun tones(ground: Color, text: Color): AccentTones {
        val seen = color.seenOn(ground, text)
        val container = ground.towards(seen, 0.3f) { contrast(text, it) >= TEXT_CONTRAST }
        return AccentTones(seen, inkOn(seen), container, text.towards(seen, 0.2f) { contrast(it, container) >= TEXT_CONTRAST })
    }
    return CarAccent(OWN_ACCENT, 0, dark = tones(Color(0xFF161616), Color.White), light = tones(Color(0xFFF2F2F2), Color(0xFF111111)))
}

private const val OWN_ACCENT = "own"

/** This mixed with [other] as far as [share], or less far until it is [fine]; itself if nothing else is. */
private inline fun Color.towards(other: Color, share: Float, fine: (Color) -> Boolean): Color {
    for (part in PARTS) lerp(this, other, share * part).let { if (fine(it)) return it }
    return this
}

private val PARTS = floatArrayOf(1f, 0.75f, 0.5f, 0.25f)

/** This as text on both of them, or else black or white. */
private fun Color.readOn(ground: Color, card: Color): Color {
    fun least(c: Color) = minOf(contrast(c, ground), contrast(c, card))
    return if (least(this) >= TEXT_CONTRAST) this else listOf(Color.White, Color.Black).maxBy(::least)
}

/** This colour, moved towards [text] as far as it takes to be seen on [ground] as an icon is. */
private fun Color.seenOn(ground: Color, text: Color): Color {
    for (step in 0..9) lerp(this, text, step / 10f).let { if (contrast(it, ground) >= ICON_CONTRAST) return it }
    return text
}

/** What is read best on [color]: nearly black in its tone, or white. */
private fun inkOn(color: Color): Color {
    val dark = lerp(color, Color.Black, 0.85f)
    return if (contrast(dark, color) >= contrast(Color.White, color)) dark else Color.White
}
