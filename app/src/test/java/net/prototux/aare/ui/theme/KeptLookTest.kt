package net.prototux.aare.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.CarStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What people had mixed from a theme, a layout and an accent looks the same once it is one theme. */
class KeptLookTest {
    /** Stands for the phone's own colours, which tests don't have. */
    private val phone = CarAccent(CarAccents.PHONE, 0,
        dark = AccentTones(Color(0xFFD0BCFF), Color(0xFF381E72), Color(0xFF4F378B), Color(0xFFEADDFF)),
        light = AccentTones(Color(0xFF6750A4), Color.White, Color(0xFFEADDFF), Color(0xFF21005D)))
    private val accents = listOf(CarAccents.THEME, CarAccents.PHONE) + CarAccents.all.map { it.id }

    /** Every colour of a scheme by its name: two schemes are never equal by themselves. */
    private fun colors(s: ColorScheme): Map<String, Any?> = ColorScheme::class.java.methods
        .filter { it.parameterCount == 0 && it.name.startsWith("get") && it.returnType == Long::class.javaPrimitiveType }
        .associate { it.name to it.invoke(s) }

    /** All of a theme that is drawn. Its ids and names, and how its colours came about, are not. */
    private fun drawn(t: CarThemeSpec): List<Any?> = listOf(
        colors(t.day), colors(t.night), t.dayColors, t.nightColors, t.dayBackdrop, t.nightBackdrop,
        t.typography.inFont(t.font), t.shapes, t.appIcon, t.dimens, t.glow, t.skin, t.daySkin,
    )

    @Test
    fun everyMixLooksAsBefore() {
        assertEquals(true, colors(AareTheme.night).size > 30)
        var mixes = 0
        for (theme in CarThemes.all) for (layout in CarLayout.entries) for (accent in accents) {
            val what = "${theme.id}, ${layout.id}, $accent"
            val tones = if (accent == CarAccents.PHONE) phone else CarAccents.byId(accent)
            // Retro has two colours by now: who had chosen its one colour keeps everything in that.
            val before = if (theme.id == "retro" && tones != null) theme.tinted(tones) else theme.withAccent(tones)
            val kept = keptLook("My look", theme.id, layout, accent)
            mixes++
            if (kept == null) {
                assertEquals(what, CarStyle(theme.id, layout) to CarAccents.THEME, CarStyles.of(theme.id) to accent)
                continue
            }
            // As it comes back from its file at the next start.
            val file = ReadTheme.parse(kept.toJson().toString(2)).file
            assertEquals(what, kept, file)
            assertEquals(what, layout, file.layout)
            assertEquals(what, drawn(before), drawn(file.spec("own-1", phoneAccent = phone)))
        }
        assertEquals(CarThemes.all.size * 3 * 8, mixes)
    }

    @Test
    fun theFileHasOnlyWhatWasChanged() {
        val kept = keptLook("My look", "carplay", CarLayout.TASKBAR, "red")!!
        assertEquals(ThemeFile("My look", base = "carplay", accent = "red", home = CarLayout.TASKBAR), kept)
        assertEquals(null, keptLook("My look", "carplay", CarLayout.DOCK, "red")!!.home)
    }

    /** When such a theme gets more colours, who had chosen its one colour keeps that. */
    @Test
    fun aThemeInOneColorStaysInIt() {
        for (id in listOf("retro", "night")) {
            val before = CarThemes.byId(id)
            val kept = keptLook("My look", id, CarStyles.of(id).layout, "amber")!!
            val later = before.copy(singleColor = null, night = AareTheme.night, day = AareTheme.day)
            val spec = kept.spec("own-1", base = later)
            val amber = before.tinted(CarAccents.AMBER)
            assertEquals(id, colors(amber.night), colors(spec.night))
            assertEquals(id, colors(amber.day), colors(spec.day))
            assertNull("without an accent it gets the new look", keptLook("My look", id, CarStyles.of(id).layout, CarAccents.THEME))
        }
    }

    @Test
    fun whatIsNotThereAnyMoreIsNoChange() {
        assertNull("an accent of a later version", keptLook("My look", "aare", CarLayout.TASKBAR, "octarine"))
        assertEquals("a theme that is gone was drawn as AARE's", "aare", keptLook("My look", "gone", CarLayout.DOCK, "theme")!!.base)
    }

    @Test
    fun theSameLookIsKeptOnce() {
        val kept = keptLook("My look", "carplay", CarLayout.TASKBAR, CarAccents.THEME)!!
        val own = listOf(OwnTheme("own-1", kept, false, null))
        assertEquals("own-1", own.alike(keptLook("My look 2", "carplay", CarLayout.TASKBAR, CarAccents.THEME)!!)?.id)
        assertNull("another layout", own.alike(keptLook("My look 2", "carplay", CarLayout.CLASSIC, CarAccents.THEME)!!))
        assertNull("another accent", own.alike(keptLook("My look 2", "carplay", CarLayout.TASKBAR, "amber")!!))
        assertNull("changed since", listOf(OwnTheme("own-1", kept.copy(corners = 4), false, null)).alike(kept))
        assertNull("from a file", listOf(OwnTheme("own-1", kept, false, kept)).alike(kept))
    }
}
