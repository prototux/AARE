package net.prototux.aare.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarSkinTest {
    private val choices: List<List<SkinChoice>> = listOf(
        Numbers.entries, ProgressLook.entries, PlayShape.entries, ButtonFill.entries, CoverPlace.entries, CoverWash.entries, Surface.entries,
        Pattern.entries, IconDrawing.entries, OpenMark.entries, BarForm.entries, BarPlace.entries, BarField.entries, MapLook.entries,
        TurnColor.entries, ArrivalLook.entries, GaugeLook.entries, AppsForm.entries, MessageLook.entries, Motion.entries,
        FontFace.entries, VoiceFill.entries, IconShape.entries, FileScreen.entries, HomeKind.entries,
    )

    @Test
    fun aThemeFileCanNameEveryChoice() {
        for (c in choices) {
            assertEquals(c.size, c.map { it.id }.toSet().size)
            assertTrue(c.toString(), c.all { it.id.matches(Regex("[a-z]+")) })
        }
    }

    /** What had its own switch before the skins. */
    @Test
    fun theOlderThemesLookAsBefore() {
        fun lines(t: CarThemeSpec) = t.skin.card.line
        assertEquals(CarSkin(), AareTheme.skin)
        assertEquals(2.dp, lines(HighContrastTheme)); assertEquals(2.dp, lines(RetroTheme))
        assertEquals(1.dp, lines(FrostedGlassTheme)); assertEquals(1.dp, lines(DarkGlassTheme))
        assertEquals(listOf("night", "retro"), CarThemes.all.filter { it.skin.icons.drawing == IconDrawing.TINTED }.map { it.id })
        assertEquals(listOf("retro"), CarThemes.all.filter { it.skin.numbers == Numbers.SEGMENTS }.map { it.id })
        for (t in CarThemes.all) assertEquals(t.id, t.skin, t.daySkin)
    }
}
