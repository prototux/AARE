package net.prototux.aare.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.CarLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeFileTest {
    private val fjord = """
        {
          "aareTheme": 1,
          "name": "Fjord", "author": "A", "licence": "CC0-1.0", "version": 3,
          "base": "aare",
          "skin": {
            "font": "round", "numbers": "segments", "icons": "rounded", "corners": 20,
            "night": { "background": "#0A1418", "card": "#15262D", "text": "#E8F1F3", "accent": "#8AD0E6" },
            "day":   { "background": "#E9F1F3", "card": "#FFFFFF", "text": "#0E2229", "accent": "#0B5B75" }
          },
          "layout": { "bar": "pill", "place": "bottom", "map": "card", "home": "pages",
            "layouts": [{ "name": "Commute", "screen": "wide", "cards": { "map": [0, 0, 60, 100], "music": [60, 0, 40, 55], "clock": [60, 55, 40, 45] } }] },
          "options": { "coverWash": "tone", "progress": "blocks", "playButton": "wide", "cardLine": 1.5, "day": { "progress": "wave" } }
        }"""

    private fun refused(json: String): String = assertThrows(ThemeException::class.java) { ReadTheme.parse(json).checked() }.message.orEmpty()
    private fun theme(inside: String) = """{"aareTheme": 1, "name": "X", $inside}"""

    @Test
    fun aFileIsItsBaseWithWhatItNames() {
        val read = ReadTheme.parse(fjord).checked()
        val spec = read.file.spec("own-1")
        assertEquals(emptyList<String>(), read.ignored)
        assertEquals("own-1" to "Fjord", spec.id to spec.name)
        assertEquals(listOf(Color(0xFF0A1418), Color(0xFF15262D), Color(0xFFE8F1F3), Color(0xFF8AD0E6)),
            spec.night.run { listOf(background, surfaceContainer, onSurface, primary) })
        assertEquals(Color(0xFF0B5B75), spec.day.primary)
        assertEquals(CarFont(FontFace.ROUND), spec.font)
        assertEquals(20.dp, spec.dimens.cardRadius)
        assertEquals(IconShape.ROUNDED.shape, spec.appIcon)
        assertEquals(CarLayout.DOCK, read.file.layout)
        assertEquals(BarLook(BarForm.PILL, BarPlace.BOTTOM), spec.skin.bar)
        assertEquals(1.5.dp, spec.skin.card.line)
        assertEquals(ProgressLook.BLOCKS to ProgressLook.WAVE, spec.skin.progress to spec.daySkin.progress)
        assertEquals("what it doesn't name is the base's", AareTheme.skin.turn to AareTheme.typography, spec.skin.turn to spec.typography)
        assertEquals(listOf("map", "media", "clock"), read.file.layouts.single().cards.map { it.id })
    }

    @Test
    fun aFileWithoutAnythingIsAaresTheme() {
        val spec = ReadTheme.parse("""{"aareTheme": 1, "name": "X"}""").file.spec("own-1")
        assertSame(AareTheme.night, spec.night)
        assertEquals(AareTheme.skin to AareTheme.shapes, spec.skin to spec.shapes)
    }

    @Test
    fun writingAndReadingGivesTheSameTheme() {
        var file = ReadTheme.parse(fjord).file
        assertEquals(file, ReadTheme.parse(file.toJson().toString()).file)
        file = ThemeFile("All", "A", "CC0-1.0", 2, "retro", FontFace.MONO, true, IconShape.SQUARE, 0, "#FFB000", true,
            night = ThemeColors(Color(0xFF000000), Color(0xFF101010), Color.White, Color.Yellow, Color.Green, Color.Red, Color.Cyan, Color.Black, Color.White, Color.Magenta, Color.Gray, LayoutIconColors.of(Color.White)),
            day = ThemeColors(layoutIcon = LayoutIconColors(Color.Red, Color.Green, Color.Blue)), home = CarLayout.CLASSIC)
        for (key in SkinKeys.all) file = file.withAnother(key)
        assertEquals(SkinKeys.all.toSet(), file.choices.keys)
        assertEquals(file, ReadTheme.parse(file.toJson().toString(2)).file)
    }

    @Test
    fun picturesAreWrittenWithIt() {
        val png = PictureSizeTest.png(320, 200)
        val json = ThemeFile("X").toJson(ThemePictures(day = png)).toString()
        val read = ReadTheme.parse(json).pictures
        assertNull(read.night)
        assertTrue(png.contentEquals(read.day))
    }

    /** One choice of a skin that no name leads to couldn't be in a file: it would be lost in a copy. */
    @Test
    fun everyChoiceOfASkinHasItsName() {
        assertEquals(leaves(CarSkin::class.java), SkinKeys.all.size)
        assertEquals(SkinKeys.all.size, SkinKeys.all.map { it.toString() }.toSet().size)
        for (key in SkinKeys.all) assertTrue("$key", ThemeFile("X").withAnother(key).spec("").skin != CarSkin())
    }

    private fun leaves(c: Class<*>): Int = c.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        .sumOf { if (it.type.isPrimitive || it.type.isEnum) 1 else leaves(it.type) }

    private fun <T : Any> ThemeFile.withAnother(key: SkinKey<T>): ThemeFile = with(key, another(key, key.get(CarThemes.byId(base).skin)))

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> another(key: SkinKey<T>, now: T): T = when (val v = key.values) {
        is SkinValues.OneOf<*> -> v.all.first { it != now }
        is SkinValues.Flag -> !(now as Boolean)
        is SkinValues.Whole -> v.range.first { it != now }
        is SkinValues.Size -> if (now == v.most) 0.dp else v.most
    } as T

    @Test
    fun aChoiceSetBackToTheBasesIsNoDifference() {
        val changed = ThemeFile("X", base = "retro").with(SkinKeys.numbers, Numbers.TEXT)
        assertEquals(Numbers.TEXT, changed.spec("").daySkin.numbers)
        assertTrue(changed.with(SkinKeys.numbers, Numbers.SEGMENTS).unchanged)
    }

    @Test
    fun anAccentChosenOnThePhoneReplacesTheFilesOwn() {
        val start = ReadTheme.parse(fjord).file
        val red = start.inAccent("red", start)
        assertEquals(listOf("red", null, null), listOf(red.accentId, red.night.accent, red.day.accent))
        assertEquals("the rest of its colors stays", start.night.card, red.night.card)
        assertEquals("and the theme's own comes back", start, red.inAccent(CarAccents.THEME, start))
    }

    @Test
    fun everythingInTheAccentAndBack() {
        val start = ReadTheme.parse(fjord).file
        val one = start.inAccent("amber", start).inOneColor(true, start)
        assertEquals(CarAccents.AMBER.dark.primary to Color.Black, one.spec("").day.run { primary to background })
        assertEquals(start.night, one.inOneColor(false, start).night)
    }

    @Test
    fun changesAreCounted() {
        val start = ThemeFile("X", base = "retro")
        assertEquals(0, start.copy(name = "Y").changesFrom(start))
        assertEquals(3, start.copy(corners = 3, font = FontFace.MONO).with(SkinKeys.map, MapLook.EDGES).changesFrom(start))
        val loaded = ReadTheme.parse(fjord).file
        assertEquals("what the file itself changes is none", 1, loaded.with(SkinKeys.progress, ProgressLook.LINE).changesFrom(loaded))
    }

    @Test
    fun whatItDoesNotKnowIsIgnoredAndListed() {
        val read = ReadTheme.parse(theme(""""colour": 1, "_note": "x", "skin": {"fnt": "round", "night": {"texte": "#fff"}}, "options": {"day": {"prgress": "line"}},
            "layout": {"layouts": [{"name": "L", "cards": {"map": [0, 0, 100, 100], "toaster": [0, 0, 1, 1]}}]}"""))
        assertEquals(setOf("colour", "skin.fnt", "skin.night.texte", "options.day.prgress", "layout.layouts[0].cards.toaster"), read.ignored.toSet())
    }

    @Test
    fun aWrongValueRefusesTheFileAndSaysWhere() {
        for ((inside, place) in listOf(
            """"skin": {"font": "comic"}""" to "skin.font: unknown \"comic\" (system, round, neutral, condensed, mono)",
            """"skin": {"corners": 41}""" to "skin.corners: expected 0 to 40",
            """"skin": {"night": {"card": "blue"}}""" to "skin.night.card: \"blue\" isn't a color",
            """"skin": {"night": {"card": "#80FFFFFF"}}""" to "skin.night.card: ",
            """"skin": {"accent": "pink"}""" to "skin.accent: unknown \"pink\"",
            """"skin": []""" to "skin: expected an object",
            """"options": {"cardLine": 9}""" to "options.cardLine: expected 0 to 4",
            """"options": {"day": {"motion": 3}}""" to "options.day.motion: unknown \"3\"",
            """"options": {"turnLarge": "yes"}""" to "options.turnLarge: expected true or false",
            """"base": "gone"""" to "base: unknown \"gone\"",
            """"layout": {"layouts": [{"name": "L", "cards": {"map": [0, 0, 70, 100], "clock": [60, 0, 40, 100]}}]}""" to "layout.layouts[0].cards: map and clock lie over",
            """"layout": {"layouts": [{"name": "L", "cards": {"map": [50, 0, 70, 100]}}]}""" to "layout.layouts[0].cards.map: reaches over",
            """"skin": {"day": {"picture": "data:image/png;base64,AAAA"}}""" to "skin.day.picture: not a PNG",
        )) assertTrue("${refused(theme(inside))}\nhas no\n$place", refused(theme(inside)).startsWith(place))
    }

    @Test
    fun whatIsNoThemeFileIsRefused() {
        assertTrue(refused("{}").startsWith("\"aareTheme\": 1 is missing"))
        assertEquals("made for a newer AARE (aareTheme 2)", refused("""{"aareTheme": 2, "name": "X"}"""))
        assertEquals("\"name\" is missing", refused("""{"aareTheme": 1, "name": " "}"""))
        assertTrue(refused("hello").startsWith("not valid JSON"))
        assertEquals("the file is larger than 2 MB", refused(" ".repeat(ThemeFile.MAX_BYTES + 1)))
    }

    @Test
    fun aPictureTooLargeToDecodeIsRefused() {
        val json = JSONObject(theme("""
            "skin": {"night": {}}""")).apply { getJSONObject("skin").getJSONObject("night").put("picture", "data:image/png;base64," + encodeBase64(PictureSizeTest.png(20_000, 100))) }
        assertEquals("skin.night.picture: 20000 x 100 pixels, at most 8192 x 8192 fit", refused(json.toString()))
    }

    @Test
    fun colorsThatCannotBeReadAreRefusedWithTheirNames() {
        val message = refused(theme(""""skin": {"day": {"background": "#FFFFFF", "card": "#FFFFFF", "text": "#AAAAAA", "accent": "#000000"}}"""))
        assertEquals("skin.day.text on skin.day.background: contrast 2.32 to 1, it needs 4.5 to 1", message)
        assertTrue(refused(theme(""""skin": {"night": {"accent": "#101818"}}""")).startsWith("skin.night.accent on skin.night.card: "))
        assertTrue(refused(theme(""""skin": {"night": {"display": "#101818"}}""")).startsWith("skin.night.display on skin.night.card: "))
    }

    @Test
    fun aDialCanBeRead() {
        val message = refused(theme(""""skin": {"night": {"dial": "#FFFFFF", "dialInk": "#DDDDDD"}}"""))
        assertTrue(message, message.startsWith("skin.night.dialInk on skin.night.dial: "))
        assertTrue(refused(theme(""""skin": {"night": {"dial": "#FFFFFF"}}""")).startsWith("skin.night.text on skin.night.dial: "))
    }

    @Test
    fun aNameIsFreeOrGetsANumber() {
        assertEquals("My Playful", freeName("My Playful", emptyList()))
        assertEquals("My Playful 3", freeName(" My Playful ", listOf("My Playful", "My Playful 2")))
        assertEquals("x".repeat(36) + " 2", freeName("x".repeat(99), listOf("x".repeat(ThemeFile.MAX_NAME))))
    }

    @Test
    fun cardsThatDontFillTheScreenAreRefused() {
        fun layout(cards: String) = theme(""""layout": {"layouts": [{"name": "L", "cards": {$cards}}]}""")
        assertTrue("room beside", refused(layout(""""map": [0, 0, 60, 100], "music": [60, 0, 40, 50]""")).contains("no card fills"))
        val around = """"map": [0, 0, 70, 30], "music": [70, 0, 30, 70], "clock": [30, 70, 70, 30], "trip": [0, 30, 30, 70], "speed": [30, 30, 40, 40]"""
        assertTrue("around a middle one", refused(layout(around)).contains("no cut from edge to edge"))
    }
}
