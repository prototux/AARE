package net.prototux.aare.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every built-in theme must stay readable at a glance in the car, in day and in night colours, by the rules a theme
 * file has to pass too ([weakContrasts]).
 */
class CarThemeContrastTest {
    private fun failures(theme: CarThemeSpec, label: String = theme.id): List<String> = theme.weakContrasts().map { "$label $it" }

    @Test
    fun everyThemeIsReadableDayAndNight() {
        val all = CarThemes.all.flatMap(::failures)
        assertTrue(all.joinToString("\n"), all.isEmpty())
    }

    /** Single-colour themes take their every colour from the accent, so check them all. */
    @Test
    fun everyThemeIsReadableWithEveryAccent() {
        val all = CarThemes.all.flatMap { theme -> CarAccents.all.flatMap { failures(theme.withAccent(it), "${theme.id}+${it.id}") } }
        assertTrue(all.joinToString("\n"), all.isEmpty())
    }

    @Test
    fun themeIdsAreUnique() {
        val ids = CarThemes.all.map { it.id }
        assertEquals(ids, ids.distinct())
    }

    @Test
    fun unknownIdFallsBackToAare() {
        assertEquals(AareTheme, CarThemes.byId("gone"))
        assertEquals(AareTheme, CarThemes.byId(null))
    }
}
