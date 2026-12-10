package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DashCardColorsTest {
    private val car = HeadUnitKey("Mazda Connect", 1700, 640)
    private val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(
        DashNode.Leaf("viz", DashCard.VISUALIZER.id),
        DashNode.Leaf("clock", DashCard.CLOCK.id),
    ), listOf(1f, 1f))

    @Test
    fun coloursAndArtAreSavedPerLayoutAndPerCard() {
        val red = withOpacity(0xFFB71C1C.toInt(), 60)
        val root = setLeafShowArt(setLeafColor(tree, "clock", red), "viz", true)
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", root), activate = true)
            .setLayoutCardColor(car, "a", 0xFF000000.toInt())
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        val layout = back.forHeadUnit(car).layouts.single()
        assertEquals(0xFF000000.toInt(), layout.cardColorArgb)
        assertEquals(red, layout.root.findLeaf("clock")!!.colorArgb)
        assertTrue(layout.root.findLeaf("viz")!!.showArt)
        assertFalse(layout.root.findLeaf("clock")!!.showArt)
        // Unset again; unchanged returns the same tree.
        assertNull(setLeafColor(root, "clock", null).findLeaf("clock")!!.colorArgb)
        assertSame(root, setLeafColor(root, "clock", red))
        assertSame(root, setLeafShowArt(root, "viz", true))
    }

    @Test
    fun artStrengthIsSavedAndKeptInRange() {
        val root = setLeafArtOpacity(setLeafShowArt(tree, "viz", true), "viz", 80)
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", root), activate = true)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        assertEquals(80, back.forHeadUnit(car).layouts.single().root.findLeaf("viz")!!.artOpacity)
        // The default isn't written, so older layouts read back unchanged.
        assertFalse(DashLayoutStore().saveLayout(car, NamedDashLayout("b", "B", tree), activate = true).toJson().contains("artA"))
        assertEquals(DEFAULT_ART_OPACITY, tree.findLeaf("viz")!!.artOpacity)
        assertEquals(ART_OPACITY_STEP, setLeafArtOpacity(tree, "viz", 0).findLeaf("viz")!!.artOpacity)
        assertEquals(100, setLeafArtOpacity(tree, "viz", 250).findLeaf("viz")!!.artOpacity)
        assertSame(root, setLeafArtOpacity(root, "viz", 80))
        // A hand-edited value is clamped on read too.
        for ((raw, want) in listOf(0 to ART_OPACITY_STEP, 999 to 100)) {
            val json = store.toJson().replace("\"artA\":80", "\"artA\":$raw")
            assertEquals(want, DashLayoutStore.fromJson(json).forHeadUnit(car).layouts.single().root.findLeaf("viz")!!.artOpacity)
        }
    }

    @Test
    fun aBorderIsSavedAndKeptInRange() {
        val root = setLeafBorder(tree, "viz", 0xFF2196F3.toInt(), 3)
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", root), activate = true)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        val leaf = back.forHeadUnit(car).layouts.single().root.findLeaf("viz")!!
        assertEquals(0xFF2196F3.toInt(), leaf.borderArgb)
        assertEquals(3, leaf.borderDp)
        // None: no colour, or no width; neither is written.
        assertEquals(0, setLeafBorder(root, "viz", null, 3).findLeaf("viz")!!.borderDp)
        assertNull(setLeafBorder(root, "viz", 0xFF2196F3.toInt(), 0).findLeaf("viz")!!.borderArgb)
        assertFalse(DashLayoutStore().saveLayout(car, NamedDashLayout("b", "B", tree), activate = true).toJson().contains("\"bd\""))
        assertEquals(MAX_CARD_BORDER, setLeafBorder(tree, "viz", 0xFF2196F3.toInt(), 99).findLeaf("viz")!!.borderDp)
        assertSame(root, setLeafBorder(root, "viz", 0xFF2196F3.toInt(), 3))
        // A hand-edited width is clamped on read.
        val json = store.toJson().replace("\"bdW\":3", "\"bdW\":50")
        assertEquals(MAX_CARD_BORDER, DashLayoutStore.fromJson(json).forHeadUnit(car).layouts.single().root.findLeaf("viz")!!.borderDp)
    }

    @Test
    fun aCardsOwnColourWinsOverItsLayouts() {
        assertEquals(1, resolveCardColor(1, 2))
        assertEquals(2, resolveCardColor(null, 2))
        assertNull(resolveCardColor(null, null))
        assertFalse(cardTakesColor(DashCard.MAP.id))
        assertFalse(cardTakesColor(DashCard.VIDEO.id))
        assertTrue(cardTakesColor(DashCard.CLOCK.id))
        assertTrue(cardTakesArt(DashCard.VISUALIZER.id))
        assertFalse(cardTakesArt(DashCard.CLOCK.id))
    }

    @Test
    fun opacityLivesInTheAlpha() {
        val c = withOpacity(0xFF123456.toInt(), 50)
        assertEquals(0x123456, c and 0xFFFFFF)
        assertEquals(50, opacityOf(c))
        assertEquals(100, opacityOf(0xFF000000.toInt()))
        assertEquals(0, opacityOf(withOpacity(c, -5)))
    }

    @Test
    fun savedColoursReadBack() {
        assertEquals(0x80FF0000.toInt(), decodeColor("#80FF0000"))
        assertEquals(0xFF00FF00.toInt(), decodeColor("#00FF00"))
        assertEquals("#80FF0000", encodeColor(0x80FF0000.toInt()))
        assertNull(decodeColor("red"))
        assertNull(decodeColor("#-12345"))
        assertNull(decodeColor("#+12345"))
        assertNull(decodeColor(12))
        assertNull(decodeColor(null))
    }

    @Test
    fun textReadsOnTheBackground() {
        assertEquals(Color(0xFF1B1B1F), readableOn(Color.White))
        assertEquals(Color(0xFFF1F0F4), readableOn(Color.Black))
        assertNull(readableOn(Color.White.copy(alpha = 0.3f)))
    }

    @Test
    fun aCardsThemeFollowsItsBackground() {
        val dark = androidx.compose.material3.darkColorScheme()
        // A white card on a dark theme: dark text, panels from the card's colour, the inverse accent.
        val white = cardScheme(dark, Color.White)
        assertEquals(Color.White, white.surfaceContainer)
        assertEquals(Color(0xFF1B1B1F), white.onSurface)
        assertTrue(white.surfaceContainerHigh.luminance() > 0.8f)
        // The accent keeps the theme's hue, shaded toward the text: darker than the theme's, readable on white.
        assertTrue(white.primary.luminance() < dark.primary.luminance())
        assertTrue(white.primary.luminance() < 0.45f)
        assertEquals(readableOn(white.primary), white.onPrimary)
        // A black card on a dark theme: the accent stays.
        assertEquals(dark.primary, cardScheme(dark, Color.Black).primary)
        // Mostly see-through: only the surface follows, so fades blend into the card, not the theme.
        val glass = cardScheme(dark, Color.Black.copy(alpha = 0.3f))
        assertEquals(Color.Black.copy(alpha = 0.3f), glass.surfaceContainer)
        assertEquals(dark.onSurface, glass.onSurface)
    }

    @Test
    fun picturesAreSavedPerLayoutAndPerCardAndOnlyByOwnIds() {
        val id = "0f8fad5b-d9cb-469f-a165-70867728950e"
        val other = "7c9e6679-7425-40de-944b-e07fc1f90ae7"
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", setLeafImage(tree, "clock", id)), activate = true)
            .setLayoutCardImage(car, "a", other)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        assertEquals(setOf(id, other), back.imageIds())
        assertEquals(id, resolveCardImage(id, other))
        assertEquals(other, resolveCardImage(null, other))
        // A name that isn't one of ours (a path, say) is dropped when read back.
        val tampered = store.toJson().replace(id, "../../shared_prefs/x")
        assertNull(DashLayoutStore.fromJson(tampered).forHeadUnit(car).layouts.single().root.findLeaf("clock")!!.imageId)
        assertTrue(validCardImageId(id))
        assertFalse(validCardImageId("../x"))
        // Setters refuse a name that isn't one of ours.
        assertSame(tree, setLeafImage(tree, "clock", "../x"))
        assertSame(store, store.setLayoutCardImage(car, "a", "../x"))
    }

    @Test
    fun aVisualizerCardKeepsItsChannel() {
        val pair = setLeafChannel(setLeafChannel(
            DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("l", DashCard.VISUALIZER.id), DashNode.Leaf("r", DashCard.VISUALIZER.id)), listOf(1f, 1f)),
            "l", net.prototux.aare.audio.Mix.LEFT), "r", net.prototux.aare.audio.Mix.RIGHT)
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", pair), activate = true)
        val root = DashLayoutStore.fromJson(store.toJson()).forHeadUnit(car).layouts.single().root
        assertEquals(net.prototux.aare.audio.Mix.LEFT, root.findLeaf("l")!!.channel)
        assertEquals(net.prototux.aare.audio.Mix.RIGHT, root.findLeaf("r")!!.channel)
        // Mono is the default and isn't written.
        assertFalse(DashLayoutStore().saveLayout(car, NamedDashLayout("b", "B", tree), activate = true).toJson().contains("\"ch\""))
        assertSame(pair, setLeafChannel(pair, "l", net.prototux.aare.audio.Mix.LEFT))
        // Bar colours: spectrum, theme or a colour; anything else is refused.
        val coloured = setLeafBarColors(setLeafBarColors(pair, "l", BARS_THEME), "r", "#FF00FF00")
        val back = DashLayoutStore.fromJson(DashLayoutStore().saveLayout(car, NamedDashLayout("c", "C", coloured), activate = true).toJson())
            .forHeadUnit(car).layouts.single().root
        assertEquals(BARS_THEME, back.findLeaf("l")!!.barColors)
        assertEquals("#FF00FF00", back.findLeaf("r")!!.barColors)
        assertSame(coloured, setLeafBarColors(coloured, "l", "purple"))
        assertNull(setLeafBarColors(coloured, "l", null).findLeaf("l")!!.barColors)
    }

    @Test
    fun aCardsOwnPictureIgnoresTheLayoutsColour() {
        val white = 0xFFFFFFFF.toInt()
        val red = 0x80FF0000.toInt()
        // The bug: the layout's opaque white covered a card's own picture.
        assertEquals(CARD_IMAGE_SHADE, resolveCardTint(null, white, ownImage = true, hasImage = true))
        assertEquals(Color(red), resolveCardTint(red, white, ownImage = true, hasImage = true))
        // The layout's picture takes the layout's colour, or the shade.
        assertEquals(Color(white), resolveCardTint(null, white, ownImage = false, hasImage = true))
        assertEquals(CARD_IMAGE_SHADE, resolveCardTint(null, null, ownImage = false, hasImage = true))
        assertEquals(null, resolveCardTint(null, null, ownImage = false, hasImage = false))
        // Its own picture is missing (a restored layout): no shade over nothing, the layout's colour as its neighbours.
        assertEquals(Color(white), resolveCardTint(null, white, ownImage = true, hasImage = false))
        assertEquals(null, resolveCardTint(null, null, ownImage = true, hasImage = false))
    }

    @Test
    fun aCardKeepsItsPadding() {
        val padded = setLeafPad(tree, "clock", 12)
        val back = DashLayoutStore.fromJson(DashLayoutStore().saveLayout(car, NamedDashLayout("p", "P", padded), activate = true).toJson())
            .forHeadUnit(car).layouts.single().root
        assertEquals(12, back.findLeaf("clock")!!.padDp)
        assertEquals(MAX_CARD_PAD, setLeafPad(tree, "clock", 500).findLeaf("clock")!!.padDp)
        assertEquals(0, setLeafPad(tree, "clock", -3).findLeaf("clock")!!.padDp)
        assertSame(padded, setLeafPad(padded, "clock", 12))
        // None isn't written.
        assertFalse(DashLayoutStore().saveLayout(car, NamedDashLayout("q", "Q", tree), activate = true).toJson().contains("\"pad\""))
    }

    @Test
    fun paddingShrinksTheCardInItsSlot() {
        assertEquals(DashRect(110f, 60f, 180f, 80f), DashRect(100f, 50f, 200f, 100f).padded(10))
        // A small slot keeps at least half its shorter side for the card.
        assertEquals(DashRect(15f, 15f, 70f, 30f), DashRect(0f, 0f, 100f, 60f).padded(40))
        assertEquals(DashRect(0f, 0f, 100f, 60f), DashRect(0f, 0f, 100f, 60f).padded(0))
    }
}
