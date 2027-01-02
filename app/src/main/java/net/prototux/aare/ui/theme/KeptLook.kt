package net.prototux.aare.ui.theme

import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyles

/**
 * The theme, layout and accent of the settings as one own theme called [name], when they were separate choices; null
 * for a theme as it comes. Nothing may look different in it.
 */
internal fun keptLook(name: String, themeId: String, layout: CarLayout, accentId: String): ThemeFile? {
    val designed = CarStyles.of(themeId)
    val accent = accentId.takeIf { it == CarAccents.PHONE || CarAccents.byId(it) != null }
    if (accent == null && layout == designed.layout) return null
    return ThemeFile(name, base = designed.themeId, accent = accent, home = layout.takeIf { it != designed.layout })
}
