package net.prototux.aare.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.MemoryPrefs
import net.prototux.aare.Settings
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
    fun `none is in use on a new install`() {
        val prefs = MemoryPrefs()
        val settings = Settings(object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        })
        assertEquals(emptyList<ExpertPart>(), ExpertPart.entries.filter { it.inUse(settings) })
        settings.link.builtInCarFixes = true
        assertEquals(listOf(ExpertPart.VEHICLES), ExpertPart.entries.filter { it.inUse(settings) })
    }

    @Test
    fun `the search knows every expert setting`() {
        val found = (SettingsIndex.titles.getValue(Page.ADVANCED) + SettingsIndex.titles.getValue(Page.CONNECTION)).toSet()
        assertEquals(emptyList<Int>(), ExpertPart.entries.flatMap { it.titles } - found)
    }
}
