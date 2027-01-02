package net.prototux.aare.ui.theme

import java.io.File
import net.prototux.aare.ui.car.DashCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/themes.md says what AARE reads. */
class ThemeDocTest {
    private val doc = listOf("docs/themes.md", "../docs/themes.md").map(::File).first { it.isFile }.readText()

    @Test fun itsExampleCanBeUsed() {
        val read = ReadTheme.parse(doc.substringAfter("```json").substringBefore("```")).checked()
        assertEquals(emptyList<String>(), read.ignored)
        assertEquals("Fjord" to 2, read.file.name to read.file.layouts.size)
    }

    @Test fun itHasEveryChoiceWithItsValues() {
        for (key in SkinKeys.all) {
            val row = doc.lines().firstOrNull { it.startsWith("| ") && "`${key.name}`" in it.substringBefore(" | ").plus(" | ") }
            assertTrue("$key", row != null)
            val can = key.values
            if (can is SkinValues.OneOf<*>) for (v in can.all) assertTrue("$key: ${(v as SkinChoice).id}", "`${v.id}`" in row!!)
            if (can is SkinValues.Whole) assertTrue("$key: ${can.range}", "${can.range.first} to ${can.range.last}" in row!!)
        }
    }

    @Test fun itHasEveryThemeToStartFromAndEveryCard() {
        for (theme in CarThemes.all) assertTrue(theme.id, "`${theme.id}`" in doc)
        for (card in DashCard.entries) assertTrue(card.id, "`${if (card == DashCard.MEDIA) "music" else card.id}`" in doc)
    }
}
