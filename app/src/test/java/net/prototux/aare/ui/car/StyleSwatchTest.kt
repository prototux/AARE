package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarThemes
import org.junit.Assert.assertEquals
import org.junit.Test

class StyleSwatchTest {
    @Test
    fun everyStyleAndThemeHasItsColorsAndEveryAccentIts() {
        CarStyles.all.forEach {
            val theme = CarThemes.byId(it.themeId)
            val night = theme.night
            // A glass theme's background is transparent: the dot shows its backdrop instead.
            val background = if (night.background.alpha == 1f) night.background else theme.nightBackdrop.first()
            // Colors that flow are what that style is about.
            val colors = theme.nightGlass?.flow?.let { flow -> listOf(flow.one, flow.two, flow.rim) } ?: listOf(background, night.primary)
            assertEquals(colors, styleSwatch("${it.themeId}/${it.layout.id}"))
            assertEquals(colors, styleSwatch(it.themeId))
        }
        CarAccents.all.forEach { assertEquals(listOf(it.dark.primary), styleSwatch(it.id)) }
    }

    @Test
    fun aMixAndAnAccentFromElsewhereHaveNone() {
        assertEquals(emptyList<Any>(), styleSwatch("custom"))
        assertEquals(emptyList<Any>(), styleSwatch(CarAccents.THEME))
        assertEquals(emptyList<Any>(), styleSwatch(CarAccents.PHONE))
    }
}
