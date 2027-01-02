package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.isLightText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverToneTest {
    private fun reads(what: String, text: Color, on: Color, min: Float = READABLE) {
        val c = coverContrast(text, on)
        assertTrue("$what: $c", c >= min)
    }

    /** A colour as the screen gets it. */
    private fun Color.shown() = Color(toArgb())

    private fun cover(first: Color, vararg others: Int): IntArray {
        val colors = intArrayOf(first.toArgb(), *others)
        return IntArray(24 * 24) { colors[it * colors.size / (24 * 24)] }
    }

    private val covers: List<IntArray> = buildList {
        for (hue in 0 until 360 step 8) for (saturation in listOf(0.1f, 0.4f, 0.7f, 1f)) for (lightness in listOf(0.05f, 0.25f, 0.5f, 0.75f, 0.95f)) {
            val c = Color.hsl(hue.toFloat(), saturation, lightness)
            add(cover(c))
            add(cover(c, Color.White.toArgb(), Color.Black.toArgb()))
            add(cover(c, Color.hsl((hue + 150f) % 360f, saturation, lightness).toArgb()))
        }
        add(cover(Color.White)); add(cover(Color.Black)); add(cover(Color.Gray)); add(IntArray(0))
    }

    @Test fun textAndButtonsReadInEveryTone() {
        for (pixels in covers) for (night in listOf(false, true)) {
            val tone = coverTone(pixels)
            val t = toneColors(tone, night)
            val name = "$tone night=$night"
            val card = t.card.shown()
            reads("$name title", t.ink.shown(), card)
            reads("$name artist", t.sub.shown(), card)
            reads("$name button", t.accent.shown(), card)
            reads("$name symbol", t.onAccent.shown(), t.accent.shown())
            assertEquals(name, night, card.luminance() < 0.2f)
            val scheme = CarThemes.all.first().let { if (night) it.night else it.day }.toned(t)
            reads("$name second button", scheme.onSecondaryContainer.shown(), scheme.secondaryContainer.shown())
        }
    }

    @Test fun theToneIsTheCoversOwn() {
        for (hue in 0 until 360 step 15) {
            val found = coverTone(cover(Color.hsl(hue.toFloat(), 0.7f, 0.4f), Color.White.toArgb(), Color.Black.toArgb())).hue
            val apart = kotlin.math.abs(found - hue).let { minOf(it, 360 - it) }
            assertTrue("$hue: $found", apart < 4f)
        }
        // Two colours far apart: the stronger one, not the brown between them.
        val teal = Color.hsl(185f, 0.8f, 0.4f)
        assertEquals(185f, coverTone(cover(teal, teal.toArgb(), Color.hsl(25f, 0.8f, 0.5f).toArgb())).hue, 6f)
    }

    @Test fun aGreyCoverStaysGrey() {
        for (c in listOf(cover(Color.White), cover(Color.Black), cover(Color.White, Color.Gray.toArgb(), Color.Black.toArgb()), IntArray(0))) assertEquals(0f, coverTone(c).strength)
        val card = toneColors(coverTone(cover(Color.Gray)), night = true).card
        assertEquals(card.red, card.green, 0.01f); assertEquals(card.red, card.blue, 0.01f)
    }

    @Test fun whiteTextReadsOnAShadedWhiteCover() {
        for (from in listOf(0.2f, 0.45f, 0.7f, 0.9f)) {
            val shade = coverShade(from)
            assertEquals(shade.map { it.first }.sorted(), shade.map { it.first })
            fun at(y: Float): Color {
                val i = shade.indexOfLast { it.first <= y }.coerceAtMost(shade.size - 2)
                val (a, b) = shade[i] to shade[i + 1]
                return lerpAlpha(a.second, b.second, (y - a.first) / (b.first - a.first)).compositeOver(Color.White)
            }
            var y = from
            while (y <= 1f) {
                reads("title at $y", Color.White, at(y))
                reads("artist at $y", OVER_COVER_SUB, at(y))
                y += 0.05f
            }
        }
    }

    private fun lerpAlpha(a: Color, b: Color, t: Float) = Color.Black.copy(alpha = a.alpha + (b.alpha - a.alpha) * t)

    @Test fun textReadsOnEveryBlurredCover() {
        for (theme in CarThemes.all.filter { it.nightBackdrop.isEmpty() && it.dayBackdrop.isEmpty() }) for (night in listOf(false, true)) {
            val scheme = if (night) theme.night else theme.day
            // A single-colour theme is dark by day too.
            val dark = isLightText(scheme.onSurface)
            val texts = listOf(scheme.onSurface, scheme.onSurfaceVariant)
            val alpha = blurAlpha(scheme.surfaceContainer, texts, dark)
            for (c in listOf(Color.White, Color.Black, Color.Yellow, Color.Blue, Color.Red, Color.Gray)) {
                val blurred = blurredCover(IntArray(64) { c.toArgb() }, 8, dark)
                val behind = Color(blurred[20]).copy(alpha = alpha).compositeOver(scheme.surfaceContainer)
                for (t in texts) reads("${theme.id} night=$night $c", t, behind, minOf(READABLE, coverContrast(t, scheme.surfaceContainer)) - 0.05f)
            }
        }
        // On AARE's own colours there's room for it to be seen.
        assertTrue(blurAlpha(CarThemes.all.first().night.surfaceContainer, listOf(CarThemes.all.first().night.onSurface), night = true) >= 0.4f)
    }

    @Test fun aBlurIsSmoothAndKeepsAPlainCover() {
        val plain = Color(0xFF405060).toArgb()
        assertTrue(blurredCover(IntArray(64) { plain }, 8, night = true).all { it == plain })
        val edge = blurredCover(IntArray(64) { if (it % 8 < 4) Color.Black.toArgb() else Color(0xFF606060).toArgb() }, 8, night = true)
        for (x in 0 until 7) assertTrue(edge[x + 1] and 0xFF >= edge[x] and 0xFF)
        assertTrue(edge[3] and 0xFF in 1 until 0x60)
    }

    @Test fun oneColourGoesFromDarkToLightOnBothSides() {
        for ((surface, ink) in listOf(Color(0xFF0C110F) to Color(0xFF5CFF8F), Color(0xFFC8D1BD) to Color(0xFF10301C), Color(0x330C110F) to Color.White)) {
            val (dark, light) = oneColorEnds(surface, ink)
            assertTrue(dark.luminance() < light.luminance())
            assertEquals(1f, dark.alpha); assertEquals(1f, light.alpha)
            // Black becomes the dark end and white the light one.
            val m = oneColorMatrix(dark, light)
            for ((row, channels) in listOf(dark.red to light.red, dark.green to light.green, dark.blue to light.blue).withIndex()) {
                assertEquals(channels.first * 255f, m[row * 5 + 4], 0.01f)
                assertEquals(channels.second * 255f, (m[row * 5] + m[row * 5 + 1] + m[row * 5 + 2]) * 255f + m[row * 5 + 4], 0.5f)
            }
        }
    }

    @Test fun aReadableColourStaysAsItIs() {
        assertEquals(Color.White, coverReadable(Color.White, Color.Black))
        val grey = coverReadable(Color(0xFF777777), Color(0xFF808080))
        reads("grey", grey.shown(), Color(0xFF808080))
        assertEquals(Color.White, lerp(Color.Black, Color.White, 1f))
    }
}
