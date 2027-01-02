package net.prototux.aare.ui.theme

import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.cutIntoCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

    /** What had its own switch before the skins, in the themes that stayed as they were. */
    @Test
    fun theOlderThemesLookAsBefore() {
        fun lines(t: CarThemeSpec) = t.skin.card.line
        assertEquals(CarSkin(), AareTheme.skin)
        assertEquals(CarSkin(), MaterialYouTheme.skin)
        assertEquals(CarSkin(card = CardLook(line = 2.dp)), HighContrastTheme.skin)
        for (t in listOf(FrostedGlassTheme, DarkGlassTheme)) assertEquals(t.id, CarSkin(card = CardLook(line = 1.dp)), t.skin)
        assertEquals(CarSkin(icons = IconLook(IconDrawing.TINTED)), NightTheme.skin)
        for (t in CarThemes.all) assertEquals(t.id, t.skin, t.daySkin)
    }

    /** Every layout can be cut into cards, and is there for a tall screen too. */
    @Test
    fun theirLayoutsCanBeDrawn() {
        for (t in CarThemes.all) {
            for (l in t.layouts) assertNotNull("${t.id} ${l.name} ${l.screen}", cutIntoCards(l.cards).root)
            val tall = themeLayoutsFor(t.layouts, LayoutScreen.TALL)
            assertEquals(t.id, themeLayoutsFor(t.layouts, LayoutScreen.ANY).map { it.name }, tall.map { it.name })
        }
    }
}
