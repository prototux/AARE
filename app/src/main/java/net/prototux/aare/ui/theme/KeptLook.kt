package net.prototux.aare.ui.theme

import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyles

/**
 * The theme, layout and accent of the settings as one own theme called [name], when they were separate choices; null
 * for a theme as it comes. Nothing may look different in it: who chose the one color of an [ONE_COLOR] theme keeps it,
 * also when the theme itself has more of them by now.
 */
internal fun keptLook(name: String, themeId: String, layout: CarLayout, accentId: String): ThemeFile? {
    val designed = CarStyles.of(themeId)
    val accent = accentId.takeIf { it == CarAccents.PHONE || CarAccents.byId(it) != null }
    if (accent == null && layout == designed.layout) return null
    return ThemeFile(name, base = designed.themeId, accent = accent, oneColor = accent != null && designed.themeId in ONE_COLOR,
        home = layout.takeIf { it != designed.layout })
}

/** The themes that were drawn in one color, the accent, when that was a choice of its own. */
private val ONE_COLOR = setOf("retro", "night")

/**
 * The one of these themes that looks like [file], whatever its name. Settings from before themes can come back with a
 * backup, and the same look isn't kept twice.
 */
internal fun List<OwnTheme>.alike(file: ThemeFile): OwnTheme? =
    firstOrNull { it.original == null && !it.hasPicture && it.file.copy(name = file.name) == file }
