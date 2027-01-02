package net.prototux.aare.ui.theme

import net.prototux.aare.MemoryPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.ownStyleOf
import net.prototux.aare.ui.car.setStyleOf
import net.prototux.aare.ui.car.style
import net.prototux.aare.ui.car.styleIn
import net.prototux.aare.ui.car.useIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTrialTest {
    private val look = LookPrefs(MemoryPrefs())
    private val trial = ThemeTrial(look)
    private val playful = CarStyle("carplay", CarLayout.DOCK)

    private fun use(id: String) { trial.choosing(id); look.carThemeId = id }

    @Test
    fun theThemeBeforeComesBackWhenAareStopsInTheFirstMinute() {
        look.style = playful
        use("own-a")
        assertTrue(trial.shown("own-a", inCar = true, now = 1000))
        assertFalse("its minute runs already", trial.shown("own-a", inCar = true, now = 2000))
        var asked = 0L
        ThemeTrial(look).started { since, inCar -> asked = since; inCar }
        assertEquals(1000L, asked)
        assertEquals("with its layout", playful, look.style)
        assertTrue(ThemeNotice.of(look.themeNotice) is ThemeNotice.Stopped)
        assertNull("once only", look.themeTrying)
    }

    @Test
    fun anEndThatWasNoFailureChangesNothing() {
        use("own-a")
        trial.shown("own-a", inCar = true, now = 1)
        trial.started { _, _ -> false }
        assertEquals("own-a" to null, look.carThemeId to look.themeNotice)
        assertTrue("it is tried again", trial.shown("own-a", inCar = true, now = 2))
    }

    @Test
    fun aCrashIsAlwaysAFailure() {
        look.style = playful
        use("own-a")
        trial.shown("own-a", inCar = false, now = 1)
        trial.crashed()
        trial.started { _, _ -> false }
        assertEquals(playful, look.style)
        trial.crashed()
        assertNull("no theme's first minute", look.themeTrying)
    }

    @Test
    fun onlyTheCarsScreenIsToldApart() {
        for (inCar in listOf(true, false)) {
            use("own-a")
            trial.shown("own-a", inCar, now = 7)
            var told: Pair<Long, Boolean>? = null
            trial.started { since, car -> told = since to car; false }
            assertEquals(7L to inCar, told)
        }
    }

    @Test
    fun aThemeThatLastedIsNotTriedAgain() {
        use("own-a")
        trial.shown("own-a", inCar = false, now = 1)
        trial.lasted("own-a", inCar = false)
        assertFalse(trial.shown("own-a", inCar = false, now = 2))
        assertTrue("the car's screen shows more than a picture of it", trial.shown("own-a", inCar = true, now = 3))
        trial.lasted("own-a", inCar = true)
        assertFalse(trial.shown("own-a", inCar = true, now = 4))
        trial.started { _, _ -> true }
        assertEquals("own-a", look.carThemeId)
        trial.forget("own-a")
        assertTrue(trial.shown("own-a", inCar = true, now = 5))
    }

    @Test
    fun onlyAThemeThatWorkedIsGoneBackTo() {
        look.style = playful
        use("own-a")
        use("own-b") // own-a never had its minute
        assertEquals("carplay", look.themeBefore)
        trial.shown("own-b", inCar = true, now = 1)
        trial.lasted("own-b", inCar = true)
        use("own-c")
        assertEquals("own-b", look.themeBefore)
        trial.shown("own-c", inCar = true, now = 2)
        trial.started { _, _ -> true }
        assertEquals("a theme that is gone: AARE's", "aare", look.carThemeId)
    }

    @Test
    fun anotherThemeEndsTheMinute() {
        use("own-a")
        trial.shown("own-a", inCar = true, now = 1)
        look.style = playful
        trial.lasted("own-a", inCar = true)
        assertEquals(emptySet<String>(), look.themesTried)
        trial.started { _, _ -> true }
        assertEquals(playful, look.style)
    }

    @Test
    fun builtInThemesAreNotTried() {
        assertFalse(trial.shown("retro", inCar = true, now = 1))
    }

    @Test
    fun aCarWithAThemeOfItsOwnGoesBackToTheOneOfEveryCar() {
        look.carThemes = mapOf("Mazda" to "own-a", "Kia" to "retro")
        trial.shown("own-a", inCar = true, now = 1)
        trial.started { _, _ -> true }
        assertEquals(mapOf("Kia" to "retro"), look.carThemes)
        assertEquals("aare", look.carThemeId)
        assertTrue(look.themeNotice != null)
    }

    @Test
    fun oneCarCanHaveAnotherTheme() {
        look.style = playful
        look.setStyleOf("Mazda ", "retro")
        assertEquals("retro" to playful, look.styleIn("Mazda").themeId to look.styleIn("Kia"))
        look.carThemes += "Kia" to "own-gone"
        assertEquals("a theme that is gone", playful, look.styleIn("Kia"))
        look.useIn("Mazda", CarStyle("aare", CarLayout.TASKBAR))
        assertEquals("only there", "aare" to playful, look.styleIn("Mazda").themeId to look.style)
        look.setStyleOf("Mazda", null)
        look.useIn("Mazda", CarStyle("retro", CarLayout.TASKBAR))
        assertEquals("everywhere", "retro", look.style.themeId)
        assertNull(look.ownStyleOf("Mazda"))
    }

    @Test
    fun aNoticeIsReadAsItWasStored() {
        for (n in listOf(ThemeNotice.Kept("My look"), ThemeNotice.Stopped("X"), ThemeNotice.Unreadable("X", "a\nb"))) assertEquals(n, ThemeNotice.of(n.stored))
        assertNull(ThemeNotice.of(null)); assertNull(ThemeNotice.of("later\nX"))
    }
}
