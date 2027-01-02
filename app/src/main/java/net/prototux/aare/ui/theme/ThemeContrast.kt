package net.prototux.aare.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import java.util.Locale
import kotlin.math.floor

/** Text has to be read at a glance in a car: WCAG AA. */
internal const val TEXT_CONTRAST = 4.5

/** For icons, large labels and the colours apps use for status. */
internal const val ICON_CONTRAST = 3.0

/**
 * Whether [text] is a light one, for a dark ground, however dim it is: what reads on black is above this, what reads on
 * white below it.
 */
internal fun isLightText(text: Color): Boolean = text.luminance() > 0.18f

/** How much lighter the lighter of two solid colours is, 1 to 21 (WCAG). */
internal fun contrast(a: Color, b: Color): Double {
    val (hi, lo) = listOf(a.luminance().toDouble(), b.luminance().toDouble()).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
}

/**
 * Two colours of a theme too close to each other. [what] names them as the code does, [front] and [ground] as a theme
 * file does (null: a file can't name them).
 */
internal class WeakContrast(val night: Boolean, val what: String, val front: String?, val ground: String?, val found: Double, val needed: Double) {
    /** Rounded down: 4.499 isn't the 4.5 it needs. */
    val foundText: String get() = String.format(Locale.ROOT, "%.2f", floor(found * 100) / 100)

    override fun toString() = "${if (night) "night" else "day"}: $what $foundText < $needed"
}

/**
 * What can't be read well enough in this theme, by day and by night: text needs [TEXT_CONTRAST], icons and the colours
 * apps use for status [ICON_CONTRAST]. So does what stands on the accent colour: it fills icon buttons and big labels
 * (WCAG's rule for large text). Every theme passes this, the built-in ones in a test, a file before it is stored.
 */
internal fun CarThemeSpec.weakContrasts(): List<WeakContrast> =
    weakIn(night = false, day, dayColors, dayBackdrop) + weakIn(night = true, night, nightColors, nightBackdrop)

private fun weakIn(night: Boolean, s: ColorScheme, x: CarColors, backdrop: List<Color>): List<WeakContrast> = buildList {
    // A translucent (glass) colour is seen over the backdrop: over each of its colours.
    val behind = backdrop.ifEmpty { listOf(Color.Black) }
    fun check(what: String, front: Color, ground: Color, needed: Double, names: Pair<String, String>? = null) {
        val found = behind.minOf { b -> ground.compositeOver(b).let { contrast(front.compositeOver(it), it) } }
        if (found < needed) add(WeakContrast(night, what, names?.first, names?.second, found, needed))
    }
    for ((name, ground, role) in listOf(
        Triple("background", s.background, "background"), Triple("surfaceContainer", s.surfaceContainer, "card"),
        Triple("surfaceContainerHighest", s.surfaceContainerHighest, "card"),
    )) {
        check("onSurface on $name", s.onSurface, ground, TEXT_CONTRAST, "text" to role)
        check("onSurfaceVariant on $name", s.onSurfaceVariant, ground, TEXT_CONTRAST, "text" to role)
    }
    check("onPrimary on primary", s.onPrimary, s.primary, ICON_CONTRAST)
    check("onPrimaryContainer on primaryContainer", s.onPrimaryContainer, s.primaryContainer, TEXT_CONTRAST)
    check("onSecondaryContainer on secondaryContainer", s.onSecondaryContainer, s.secondaryContainer, TEXT_CONTRAST)
    check("primary on surfaceContainer", s.primary, s.surfaceContainer, ICON_CONTRAST, "accent" to "card")
    check("onCall on accept", x.onCall, x.accept, TEXT_CONTRAST)
    check("onCall on decline", x.onCall, x.decline, TEXT_CONTRAST)
    for ((name, c) in listOf("red" to x.red, "green" to x.green, "blue" to x.blue, "yellow" to x.yellow)) {
        check("$name on background", c, s.background, ICON_CONTRAST)
    }
    for ((name, c) in listOf("run" to x.run, "warn" to x.warn, "display" to x.display, "icon" to x.icon)) {
        if (c != null) check("$name on surfaceContainer", c, s.surfaceContainer, ICON_CONTRAST, name to "card")
    }
    if (x.dial != null || x.dialInk != null) check("dialInk on dial", x.dialInk ?: s.onSurface, x.dial ?: s.surfaceContainerLowest, TEXT_CONTRAST,
        (if (x.dialInk != null) "dialInk" else "text") to (if (x.dial != null) "dial" else "background"))
}
