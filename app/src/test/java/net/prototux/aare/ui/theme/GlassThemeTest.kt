package net.prototux.aare.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.Sky
import net.prototux.aare.ui.car.styleSwatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassThemeTest {
    /** Alerts, calls and the assistant bar can sit over a live map: the map mustn't show through. */
    @Test fun cardsOverTheMapAreOpaque() {
        for (theme in listOf(FrostedGlassTheme, DarkGlassTheme) + clear) for (scheme in listOf(theme.day, theme.night)) {
            assertEquals(theme.id, 1f, scheme.surfaceContainerHighest.alpha)
        }
    }

    /** Over a map (OverMap), every translucent surface and container is solid; the floating rail stays transparent. */
    @Test fun overAMapEveryContainerIsSolid() {
        for (theme in listOf(FrostedGlassTheme, DarkGlassTheme) + clear) for ((scheme, backdrop) in listOf(theme.day to theme.dayBackdrop, theme.night to theme.nightBackdrop)) {
            val s = scheme.opaqueOver(backdrop.first())
            for (c in listOf(s.primaryContainer, s.secondaryContainer, s.surface, s.surfaceVariant, s.surfaceContainerLow,
                s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest)) assertEquals(theme.id, 1f, c.alpha)
            assertEquals(Color.Transparent, s.surfaceContainerLowest)
        }
    }

    /** The style list's dot shows a glass theme's backdrop, not its transparent background. */
    @Test fun aGlassThemesDotHasItsBackdropColor() {
        assertEquals(1f, styleSwatch(FrostedGlassTheme.id).first().alpha)
        assertEquals(1f, styleSwatch(DarkGlassTheme.id).first().alpha)
    }

    private val maps = listOf(Color.White, Color.Black, Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Cyan, Color.Magenta) +
        (1..9).map { Color(it / 10f, it / 10f, it / 10f) }

    /** The clear themes with each base. */
    private val clear = listOf(ClearFrostTheme, ClearGradientTheme, ColorFlowTheme).flatMap { theme -> listOf(theme) + theme.bases.values }

    /** Each one's glass by day and at night, with the text on it. */
    private val looks = clear.flatMap { listOf(Triple("${it.id} ${it.nightBackdrop.first()} night", it.nightGlass!!, it.night), Triple("${it.id} ${it.dayBackdrop.first()} day", it.dayGlass!!, it.day)) }

    /**
     * Its glass can lie over any map, a white one by day or a black one by night, painted or clear: the
     * text on it stays readable, also where a gradient or a flowing color is strongest, whatever the sky or the
     * cover, and where the pane sets in little by little (`Melt.slowly`).
     */
    @Test fun textOnGlassIsReadableOverAnyMap() {
        val cards = Sky.entries.flatMap { listOf(it.glow(day = true), it.glow(day = false)) } + maps + null
        val failed = buildSet {
            for ((name, look, scheme) in looks) for (map in maps) for (pane in listOf(look.tint.compositeOver(map), look.clear!!.through(map)) + if (look.clear!!.dims) listOf(ClearGlass.settingIn(map)) else emptyList()) {
                val corners = look.gradient?.let { g ->
                    // The pane's own light, or its dark lower end, and a card's light on that.
                    val lit = listOf(pane, g.of(null).copy(alpha = g.strength).compositeOver(pane), Color.Black.copy(alpha = g.shade).compositeOver(pane))
                    lit + if (g.own == 0f) emptyList() else lit.flatMap { under -> cards.map { g.of(it).copy(alpha = g.strength).compositeOver(under) } }
                }.orEmpty() + pane + look.flow?.let { f -> listOf(f.one, f.two, f.rim).flatMap { c -> listOf(0.3f, 0.6f, 1f).map { c.copy(alpha = it).compositeOver(pane) } } }.orEmpty()
                for (seen in corners) for ((what, text) in listOf("text" to scheme.onSurface, "small text" to scheme.onSurfaceVariant, "accent" to scheme.primary)) {
                    val (low, high) = listOf(text.luminance() + 0.05f, seen.luminance() + 0.05f).sorted()
                    if (high / low < 4.5f) add("$name: $what %.1f over $map".format(high / low))
                }
            }
        }
        assertTrue(failed.joinToString("\n"), failed.isEmpty())
    }

    /** White is no color: gray at night, and light by day; the others are dark both ways. */
    @Test fun theBaseColorsTheGlass() {
        val white = ClearFrostTheme.withAccent(CarAccents.WHITE)
        val day = white.dayGlass!!.clear!!.through(Color.Gray)
        val night = white.nightGlass!!.clear!!.through(Color.Gray)
        assertTrue("$day", day.luminance() > 0.5f)
        assertTrue("$night", night.luminance() < 0.1f && kotlin.math.abs(night.red - night.blue) < 0.05f)
        assertEquals(ClearFrostTheme.night.primary, ClearFrostTheme.withAccent(CarAccents.BLUE).night.primary)
        val purple = ClearGradientTheme.withAccent(CarAccents.PURPLE)
        assertEquals(purple.night, purple.day)
        assertTrue(purple.nightGlass!!.gradient != null)
        // An accent without a base changes the accent alone.
        assertEquals(ClearFrostTheme.nightGlass, ClearFrostTheme.withAccent(CarAccents.AMBER).nightGlass)
    }

    /** Any theme can have its cards on one pane or apart; asked for what it has, it stays the very same. */
    @Test fun onePaneOrApart() {
        for (theme in CarThemes.all + clear) {
            assertEquals(theme.id, theme.id.startsWith("clear_") || theme.id == ColorFlowTheme.id, theme.onePane)
            assertTrue(theme.id, theme.withOnePane(null) === theme && theme.withOnePane(theme.onePane) === theme)
            val joined = theme.withOnePane(true)
            assertTrue(theme.id, joined.onePane && joined.dimens.cardRadius == 0.dp && joined.cardBorder == 0.dp)
            val apart = theme.withOnePane(false)
            assertTrue(theme.id, !apart.onePane && apart.dimens.cardRadius > 0.dp && apart.dimens.gutter >= 8.dp)
        }
    }

    /** Every accent is a mix of its own there, all of them dark, and none is the same as another. */
    @Test fun everyAccentHasItsOwnFlow() {
        val flows = (CarAccents.all + null).map { ColorFlowTheme.withAccent(it).nightGlass!!.flow!! }
        assertEquals(flows.size, flows.toSet().size)
        for (accent in CarAccents.all) assertTrue(accent.id, ColorFlowTheme.withAccent(accent).let { it.day == it.night && it.night.onSurface.luminance() > 0.8f })
    }

    /** What is written on a button of its own is readable, on it and, on a bare one, on the glass; and white is the scheme's strong color too. */
    @Test fun lettersOnItsButtonsAreReadable() {
        for (theme in listOf(ColorFlowTheme) + ColorFlowTheme.bases.values) {
            val look = theme.buttons!!
            val ratio = (look.fill.luminance() + 0.05f) / (look.ink.luminance() + 0.05f)
            assertTrue("${theme.nightBackdrop.first()} $ratio", ratio >= 7f)
            assertEquals(look.fill to look.ink, theme.night.primary to theme.night.onPrimary)
        }
        assertEquals(listOf(ColorFlowTheme.id), CarThemes.all.filter { it.buttons != null }.map { it.id })
    }

    /** Every thin icon can be drawn, once, and turns around where the one it stands in for does; one without keeps its own. */
    @Test fun thinIcons() {
        for ((name, path) in THIN_PATHS) assertTrue(name, addPathNodes(path).size > 3)
        val back = Icons.AutoMirrored.Rounded.ArrowBack.thin()
        assertTrue(back !== Icons.AutoMirrored.Rounded.ArrowBack && back.autoMirror && back === Icons.AutoMirrored.Rounded.ArrowBack.thin())
        assertTrue(Icons.Rounded.Pause.thin() !== Icons.Rounded.Pause)
        assertTrue(Icons.Rounded.Umbrella.thin() === Icons.Rounded.Umbrella)
        // A like that is on is filled, one that isn't an outline, in thin lines too.
        assertTrue(THIN_PATHS.getValue("ThumbUp") != THIN_PATHS.getValue("Outlined.ThumbUp") && THIN_PATHS.getValue("ThumbDown") != THIN_PATHS.getValue("Outlined.ThumbDown"))
        assertTrue(Icons.Rounded.ThumbUp.thin() !== Icons.Outlined.ThumbUp.thin())
    }

    /** The strong color of a mostly gray cover is the one it gives; what is see-through doesn't count. */
    @Test fun aCoverGivesItsStrongColor() {
        val gray = 0xFF808080.toInt()
        val red = 0xFFE02020.toInt()
        val cover = pictureColor(IntArray(100) { if (it < 70) gray else red })!!
        assertTrue("$cover", cover.red > cover.green * 2.5f)
        assertEquals(null, pictureColor(IntArray(4)))
    }

    /** What makes it clear: a road stands out from the ground through it, on a day map and on a night one, more than under the plain tint. */
    @Test fun clearGlassShowsMoreOfTheMap() {
        fun gray(v: Float) = Color(v, v, v)
        for ((name, look) in looks) for ((ground, road) in listOf(gray(0.98f) to gray(0.80f), gray(0.14f) to gray(0.30f))) {
            fun light(c: Color) = c.red + c.green + c.blue
            fun seen(pane: (Color) -> Color) = kotlin.math.abs(light(pane(ground)) - light(pane(road)))
            val through = seen { look.clear!!.through(it) }
            val tinted = seen { look.tint.compositeOver(it) }
            assertTrue("$name, $ground and $road: $through, tinted $tinted", through > tinted * 1.4f)
        }
    }
}
