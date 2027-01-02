package net.prototux.aare.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorsTest {
    private val night = Painted(AareTheme.night, AareTheme.nightColors, emptyList())

    /** On dark, middle and light cards, for every base: if the named colours can be read, so can all that follows from them. */
    @Test
    fun whatFollowsFromReadableColorsIsReadable() {
        val grounds = listOf(0xFF000000, 0xFF0A1418, 0xFF2B2B2B, 0xFFE9F1F3, 0xFFFFFFFF, 0xFF3A0A0A, 0xFFF2E8CF).map { Color(it) }
        val texts = listOf(0xFFFFFFFF, 0xFFD8C8A0, 0xFF111111, 0xFF0E2229, 0xFF9AA0A6).map { Color(it) }
        val accents = listOf(0xFFFFB000, 0xFF0B5B75, 0xFF8AD0E6, 0xFFB3261E, 0xFF808080).map { Color(it) }
        var tried = 0
        for (base in CarThemes.all) for (ground in grounds) for (card in grounds) for (text in texts) for (accent in accents) {
            if (contrast(text, ground) < TEXT_CONTRAST || contrast(text, card) < TEXT_CONTRAST || contrast(accent, card) < ICON_CONTRAST) continue
            val colors = ThemeColors(ground, card, text, accent)
            val weak = ThemeFile("X", base = base.id, night = colors, day = colors).spec("").weakContrasts()
            tried++
            assertTrue("${base.id} $ground $card $text $accent: $weak", weak.isEmpty())
        }
        assertTrue("$tried", tried > 500)
    }

    /** Only what a file names can be at fault: the rest gives way. */
    @Test
    fun whatNobodyNamedIsReadableOnNamedSurfaces() {
        for (base in CarThemes.all) for (surface in listOf(Color.White, Color(0xFF101418), Color(0xFFB3261E), Color(0xFFFFB000))) {
            val named = ThemeColors(background = surface, card = surface)
            for (accent in listOf(null, "red", "#FFB000")) {
                val weak = ThemeFile("X", base = base.id, accent = accent, night = named, day = named).spec("").weakContrasts()
                assertTrue("${base.id} $surface $accent: $weak", weak.isEmpty())
            }
        }
    }

    @Test
    fun namedColorsAreUsedAsTheyAre() {
        val named = ThemeColors(Color(0xFF0A1418), Color(0xFF15262D), Color(0xFFE8F1F3), Color(0xFF8AD0E6), Color.Green, Color.Yellow, Color.Cyan, Color.Black, Color.White, Color.Magenta, Color.Gray, LayoutIconColors.of(Color.White))
        val p = night.with(named)
        assertEquals(named, ThemeColors(p.scheme.background, p.scheme.surfaceContainer, p.scheme.onSurface, p.scheme.primary,
            p.colors.run, p.colors.warn, p.colors.display, p.colors.dial, p.colors.dialInk, p.colors.icon, p.scheme.outline, p.colors.layoutIcon))
    }

    @Test
    fun anAccentAloneLeavesTheSurfaces() {
        val p = night.with(ThemeColors(accent = Color(0xFFFFB000)))
        assertEquals(AareTheme.night.surfaceContainerHigh to AareTheme.night.onSurfaceVariant, p.scheme.surfaceContainerHigh to p.scheme.onSurfaceVariant)
        assertEquals(AareTheme.nightColors, p.colors)
        assertSame("nothing named, nothing changed", night, night.with(ThemeColors()))
    }

    @Test
    fun theOpenAppIsSeenOnTheBar() {
        val green = Color(0xFF1B7F3B)
        fun bar(named: ThemeColors) = night.with(named).scheme.surfaceContainerLowest
        val onWhite = ThemeColors(background = Color(0xFF0B3A1C), card = Color.White, text = Color.Black, accent = Color.Black)
        assertEquals("the accent isn't seen on the background", Color.White, bar(onWhite))
        assertEquals("nor is what runs", Color.White, bar(ThemeColors(background = green, card = Color.White, text = Color.Black, accent = Color.Black, run = green)))
        assertEquals(Color(0xFF0A1418), bar(ThemeColors(background = Color(0xFF0A1418), card = Color(0xFF15262D), accent = Color(0xFF8AD0E6))))
    }

    /** A card over a map must not let it through. */
    @Test
    fun ownSurfacesOfAGlassThemeAreSolid() {
        val p = Painted(FrostedGlassTheme.night, FrostedGlassTheme.nightColors, FrostedGlassTheme.nightBackdrop).with(ThemeColors(text = Color.White))
        assertTrue(p.backdrop.isEmpty())
        assertEquals(1f to 1f, p.scheme.surfaceContainer.alpha to p.scheme.background.alpha)
    }

    @Test
    fun everythingInOneColorWorksOnAnyTheme() {
        for (base in CarThemes.all) for (accent in CarAccents.all) {
            val spec = ThemeFile("X", base = base.id, accent = accent.id, oneColor = true).spec("")
            assertEquals("${base.id} ${accent.id}", emptyList<String>(), spec.weakContrasts().map { it.toString() })
            assertEquals(accent.dark.primary to Color.Black, spec.day.primary to spec.day.background)
        }
    }

    @Test
    fun aColorIsReadAndWrittenTheSameWay() {
        assertEquals(Color(0xFFAABBCC), colorOf("#abc"))
        for (wrong in listOf("", "#", "abc", "#abcd", "#80AABBCC", "#ggg")) assertEquals(wrong, null, colorOf(wrong))
        for (c in listOf(Color(0xFF0A1418), Color(0x73FFFFFF), Color.Transparent)) assertEquals(c, colorOf(c.toHex(), seeThrough = true))
    }
}
