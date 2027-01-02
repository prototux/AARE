package net.prototux.aare.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.SkinKeys
import net.prototux.aare.ui.theme.SkinPart
import net.prototux.aare.ui.theme.SkinValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeWordsTest {
    private val pages = mapOf(SkinPart.SKIN to ThemeWords.skin, SkinPart.LAYOUT to ThemeWords.layout, SkinPart.OPTIONS to ThemeWords.options)
    private val all = pages.values.flatten().flatMap { it.words }

    @Test
    fun everyChoiceOfAThemeIsOnItsPageOnce() {
        for ((part, groups) in pages) assertEquals(part.id, SkinKeys.all.filter { it.part == part }.toSet(), groups.flatMap { g -> g.words.map { it.key } }.toSet())
        assertEquals(SkinKeys.all.size, all.size)
    }

    @Test
    fun everyValueHasItsWords() {
        for (words in all) {
            val values = words.choices.map { it.value }
            when (val can = words.key.values) {
                is SkinValues.OneOf<*> -> assertEquals("${words.key}", can.all.toSet<Any?>(), values.toSet<Any?>())
                is SkinValues.Flag -> assertTrue("${words.key} is a switch", values.isEmpty())
                is SkinValues.Whole -> assertTrue("${words.key}", values.isNotEmpty() && values.all { it is Int && it in can.range })
                is SkinValues.Size -> assertTrue("${words.key}", values.isNotEmpty() && values.all { it is Dp && it in 0.dp..can.most })
            }
            assertEquals("${words.key}: each in words of its own", values.size, words.choices.map { it.text to it.number }.toSet().size)
        }
    }

    /** What a built-in theme has is shown as it is, not as the closest there is. */
    @Test
    fun builtInThemesHaveOnlyWhatCanBeChosen() {
        for (theme in CarThemes.all) for (words in all) if (words.choices.isNotEmpty())
            assertTrue("${theme.id} ${words.key}", words.choices.any { it.value == words.key.get(theme.skin) })
    }

    @Test
    fun aSizeInBetweenIsShownAsTheClosest() {
        val lines = ThemeWords.options.flatMap { it.words }.first { it.key == SkinKeys.cardLine }
        @Suppress("UNCHECKED_CAST")
        fun near(line: Float) = (lines as SkinWords<Dp>).run { choices[indexOf(line.dp)].value }
        assertEquals(listOf(0.dp, 1.dp, 3.dp), listOf(near(0.2f), near(1.5f), near(4f)))
    }

    @Test
    fun everyTitleIsOnItsPageOnce() {
        for (page in listOf(Page.THEME_SKIN, Page.THEME_LAYOUT, Page.THEME_OPTIONS)) {
            val titles = SettingsIndex.titles.getValue(page)
            assertEquals("$page", titles.size, titles.toSet().size)
        }
        assertTrue(R.string.setup_choice_accent in SettingsIndex.titles.getValue(Page.THEME_SKIN))
    }

    @Test
    fun aThemesNameMakesAFileName() {
        assertEquals("My look 2.aaretheme", fileName("My look 2"))
        assertEquals("a_b_c.aaretheme", fileName("a/b:c"))
        assertEquals("Été.aaretheme", fileName("Été"))
        assertEquals("theme.aaretheme", fileName(" "))
    }
}
