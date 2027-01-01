package net.prototux.aare.host.templates

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutsTest {
    private fun languages(vararg used: String) = KeyboardLayout.of(used.toList()).map { it.language }
    private fun layout(language: String) = KeyboardLayout.of(listOf(language)).first()

    @Test
    fun theDriversLanguagesInTheirOrder() {
        assertEquals(listOf("en", "uk"), languages("en", "uk"))
        assertEquals(listOf("uk", "de"), languages("uk", "de", "uk"))
    }

    @Test
    fun aNameInLatinLettersCanAlwaysBeTyped() {
        assertEquals(listOf("uk", "en"), languages("uk"))
        assertEquals(listOf("el", "en"), languages("el"))
        assertEquals(listOf("fr"), languages("fr"))
        // Not typed letter by letter, or not known: English at least.
        assertEquals(listOf("en"), languages("ja"))
        assertEquals(listOf("en"), languages())
    }

    @Test
    fun oldAndNeighbouringCodes() {
        assertEquals(listOf("he", "en"), languages("iw"))
        assertEquals(listOf("nb"), languages("no", "nn"))
    }

    @Test
    fun noLetterIsThereTwiceAndEachLanguageIsKnown() {
        val all = listOf("en", "uk", "de", "fr", "es", "it", "pt", "nl", "sv", "fi", "nb", "da", "pl", "cs", "sk", "hu", "hr", "ro", "tr", "vi", "ru", "be", "bg", "sr", "el", "he", "ar")
        for (language in all) {
            val layout = layout(language)
            assertEquals(language, layout.language)
            val keys = layout.rows.joinToString("")
            assertEquals(language, keys.length, keys.toSet().size)
            assertEquals("$language: rows", 3, layout.rows.size)
            // Twelve in a row at most: more would be too narrow for a finger.
            assertTrue(language, layout.rows.all { it.length <= 12 })
            for (key in keys) assertTrue("$language: behind $key", layout.behind(key).none { it in keys })
        }
    }

    @Test
    fun ownLettersAreBehindALongPress() {
        val ukrainian = layout("uk")
        assertEquals(listOf('ґ'), ukrainian.behind('г'))
        assertEquals('ґ', ukrainian.hint('г'))
        assertEquals("Ґ", ukrainian.upper("ґ"))
        // Not another language's: и has и's only.
        assertEquals(emptyList<Char>(), ukrainian.behind('е'))
        val polish = layout("pl")
        assertEquals('ł', polish.hint('l'))
        assertEquals('ą', polish.behind('a').first())
        // Any accent is there in Latin letters, for a name abroad, but not shown on the key.
        assertTrue('é' in layout("en").behind('e'))
        assertNull(layout("en").hint('e'))
    }

    @Test
    fun capitals() {
        assertEquals("İ", layout("tr").upper("i"))
        assertEquals("I", layout("tr").upper("ı"))
        // Its capital is two letters: the key stays as it is.
        assertEquals("ß", layout("de").upper("ß"))
        assertEquals("א", layout("he").upper("א"))
    }

    @Test
    fun keysGetSmallerWithTheScreen() {
        // The Lightning's screen, an app's part of it: a row of digits, and the keys as high as wanted.
        assertEquals(KeyRoom(digits = true, key = 58.dp, gap = 6.dp), keyRoom(900.dp, 400.dp, 58.dp))
        // Half of a small landscape screen: no digits, and what is left for four rows.
        val small = keyRoom(760.dp, 200.dp, 58.dp)
        assertFalse(small.digits)
        assertTrue("${small.key}", small.key in 38.dp..46.dp)
        // Never lower than a finger can hit, even where that takes more than its share.
        assertEquals(38.dp, keyRoom(760.dp, 120.dp, 58.dp).key)
        assertEquals(3.dp, keyRoom(400.dp, 400.dp, 58.dp).gap)
    }
}
