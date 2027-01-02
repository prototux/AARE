package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.CarThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarStylesTest {
    @Test
    fun unknownLayoutFallsBackToTheTaskbar() {
        assertEquals(CarLayout.TASKBAR, CarLayout.byId("gone"))
        assertEquals(CarLayout.TASKBAR, CarLayout.byId(null))
        assertEquals(CarLayout.DOCK, CarLayout.byId("dock"))
    }

    @Test
    fun aThemeComesOnTheLayoutItWasDesignedFor() {
        CarStyles.all.forEach { assertEquals(it, CarStyles.of(it.themeId)) }
        assertEquals("a theme that isn't there", "aare", CarStyles.of("gone").themeId)
    }

    @Test
    fun everyThemeIsOnThePageOnce() {
        val shown = CarStyles.shownFirst + CarStyles.shownLast
        assertEquals(CarStyles.available.toSet(), shown.toSet())
        assertEquals(shown.size, shown.toSet().size)
        assertEquals("aare", shown.first().themeId)
        assertTrue("an aid, not an old look", CarStyles.shownFirst.any { it.themeId == "high_contrast" })
    }

    @Test
    fun everyStyleNamesAnExistingTheme() {
        CarStyles.all.forEach { assertEquals(it.themeId, CarThemes.byId(it.themeId).id) }
    }
}
