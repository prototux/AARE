package net.prototux.aare.ui.theme

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemeFolderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir get() = File(tmp.root, "themes")
    private val folder by lazy { ThemeFolder(dir) }

    @Test
    fun themesAndTheirPicturesComeBack() {
        assertTrue("nothing yet", folder.read().themes.isEmpty())
        val file = ThemeFile("Fjord", base = "retro", accent = "amber")
        folder.write(OwnTheme("own-b", file))
        folder.write(OwnTheme("own-a", ThemeFile("First")))
        folder.writePictures("own-b", ThemePictures(night = byteArrayOf(1, 2)))
        val read = folder.read()
        assertEquals(listOf("own-a", "own-b"), read.themes.map { it.id })
        assertEquals(file, read.themes[1].file)
        assertEquals(listOf(false, true), read.themes.map { it.hasPicture })
        assertArrayEquals(byteArrayOf(1, 2), folder.pictures("own-b").night)
        folder.delete("own-b")
        assertEquals(listOf("own-a.json"), dir.list()!!.toList())
    }

    @Test
    fun aLoadedThemeKeepsTheFileItWas() {
        val original = ThemeFile("Fjord", author = "A", base = "retro", corners = 20)
        folder.write(OwnTheme("own-a", original.copy(name = "Mine", corners = 0), original = original))
        folder.write(OwnTheme("own-b", ThemeFile("Copy", base = "carplay", accent = "red")))
        val (loaded, copy) = folder.read().themes
        assertEquals(original, loaded.original)
        assertEquals("back to the file, but for the name", original.copy(name = "Mine"), loaded.start)
        assertEquals("back to the theme it was made from", ThemeFile("Copy", base = "carplay"), copy.start)
        val shared = ReadTheme.parse(loaded.file.toJson().toString())
        assertEquals("only the theme itself is shared", listOf<Any?>(null, emptyList<String>()), listOf(shared.original, shared.ignored))
    }

    @Test
    fun oneBrokenFileLeavesTheOthers() {
        folder.write(OwnTheme("own-a", ThemeFile("Good")))
        File(dir, "own-b.json").writeText("""{"aareTheme": 1, "name": "Old", "base": "gone"}""")
        File(dir, "own-c.json").writeText("""{"aareTheme": 1, "na""")
        val read = folder.read()
        assertEquals(listOf("Good"), read.themes.map { it.file.name })
        assertEquals(listOf("own-b" to "Old", "own-c" to ""), read.broken.map { it.id to it.name })
        assertTrue(read.broken[0].reason, read.broken[0].reason.startsWith("base: unknown"))
    }

    @Test
    fun anIdIsSafeAsAFileName() {
        assertTrue(ThemeFolder.isId(ThemeFolder.newId()))
        for (bad in listOf("aare", "own-", "own-../x", "own-a/b", "own-A")) assertFalse(bad, ThemeFolder.isId(bad))
    }
}
