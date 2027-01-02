package net.prototux.aare.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpertPartTest {
    private val titles = listOf("Head unit server", "Network access")

    @Test
    fun `hidden only when it's off, not in use and not what was searched for`() {
        assertFalse(shows(expert = false, inUse = false, ledTo = null, titles))
        assertFalse(shows(expert = false, inUse = false, ledTo = "Root access", titles))
        assertTrue(shows(expert = true, inUse = false, ledTo = null, titles))
        assertTrue(shows(expert = false, inUse = true, ledTo = null, titles))
        assertTrue(shows(expert = false, inUse = false, ledTo = "Network access", titles))
    }

    @Test
    fun `the search knows every expert setting`() {
        val found = (SettingsIndex.titles.getValue(Page.ADVANCED) + SettingsIndex.titles.getValue(Page.CONNECTION)).toSet()
        assertEquals(emptyList<Int>(), ExpertPart.entries.flatMap { it.titles } - found)
    }
}
