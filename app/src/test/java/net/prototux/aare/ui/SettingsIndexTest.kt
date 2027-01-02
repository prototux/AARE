package net.prototux.aare.ui

import java.io.File
import net.prototux.aare.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {
    private val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
    private val indexed = SettingsIndex.titles.values.flatten().mapTo(HashSet()) { names.getValue(it) }

    /** Titles that are no place to go to: parts of a dialog, a notice or another setting. */
    private val elsewhere = setOf(
        "setup_old_android_dont_show_again", "setup_car_button_press", "setup_car_button_hold", "obd_simulated_title",
        // The car Fix a problem is about.
        "fix_which_car",
        // The smart home page's dialogs.
        "home_tls_title", "home_http_lan_title", "home_field_kind", "home_field_qos", "home_retain_title", "home_field_method",
        "home_confirm_title", "home_on_card_title", "home_arrival_toggle_title",
        // On the Advanced page only while connected.
        "settings_section_connection_now",
        // In place of the theme page, for a file that can't be used.
        "theme_refused",
    )

    @Test fun `every setting on the pages can be found`() {
        val title = Regex("""\b(?:Toggle|Section|Select|SelectField|Choices|QuirkRow|Check|Folded)\(\s*(?:title = )?stringResource\(R\.string\.(\w+)""")
        val shown = File("src/main/java/net/prototux/aare/ui").listFiles { f -> f.extension == "kt" }!!
            .flatMap { f -> title.findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue("found only ${shown.size}: does the pattern still fit?", shown.size > 100)
        val pages = Page.entries.map { names.getValue(it.titleRes) }.toSet()
        assertEquals("add these to SettingsIndex", emptySet<String>(), shown - indexed - pages - elsewhere)
    }

    @Test fun `every page that holds settings is in the index`() {
        assertEquals(Page.entries.toSet(), SettingsIndex.titles.keys)
    }

    @Test fun `every problem leads to a setting that is on that page`() {
        for (p in PROBLEMS) for (step in p.steps) {
            val (page, setting) = when (step) {
                is OnPage -> step.page to step.title
                is CarFix -> Page.CAR to step.setting
            }
            assertTrue("${names[p.title]}: ${names[setting]} isn't on $page", setting in SettingsIndex.titles.getValue(page))
        }
    }

    @Test fun `what brings a setting up is on the same page`() {
        for ((setting, other) in SettingsIndex.shownBy) {
            val page = SettingsIndex.titles.entries.first { setting in it.value }
            assertTrue("${names[setting]}: ${names[other]} isn't on ${page.key}", other in page.value)
        }
    }

    @Test fun `the light goes to the setting, else to what brings it up`() {
        val there = Spotlight("Software encoder", "Force H.264")
        assertEquals(Spotlight.Role.INSTEAD, there.take("Force H.264"))
        assertEquals(Spotlight.Role.SETTING, there.take("Software encoder"))
        assertEquals(null, there.take("Software encoder"))
        assertEquals(listOf(false, true), listOf(there.on(Spotlight.Role.INSTEAD), there.on(Spotlight.Role.SETTING)))

        val hidden = Spotlight("Software encoder", "Force H.264")
        assertTrue(hidden.lost)
        assertEquals(Spotlight.Role.INSTEAD, hidden.take("Force H.264"))
        assertTrue(hidden.on(Spotlight.Role.INSTEAD))
        assertEquals(false, hidden.lost)
    }

    private val pages = mapOf(Page.CARS to "My cars", Page.SOUND to "Sound", Page.CAR_SCREEN to "Display")
    private val settings = listOf(
        SettingHit(Page.CARS, "Wireless"), SettingHit(Page.CARS, "New Wi-Fi name each time"), SettingHit(Page.CARS, "Your cars"),
        SettingHit(Page.SOUND, "Navigation voice in the car"), SettingHit(Page.SOUND, "Silence the phone while the car plays"),
        SettingHit(Page.CAR_SCREEN, "Écran sombre"), SettingHit(Page.CARS, "Force H.264 video"),
        SettingHit(Page.CARS, "Car buttons"),
    )
    private fun find(q: String) = searchSettings(q, pages, settings).map { it.title ?: pages.getValue(it.page) }

    @Test fun `words in any order, without accents, hyphens or dots`() {
        assertEquals(listOf("New Wi-Fi name each time"), find("wifi"))
        assertEquals(listOf("New Wi-Fi name each time"), find("name WI-FI"))
        assertEquals(listOf("Écran sombre"), find("ecran"))
        assertEquals(listOf("Force H.264 video"), find("h264"))
        assertEquals(listOf("Force H.264 video"), find("H.264 video"))
    }

    @Test fun `a word may be the page's, but not all of them`() {
        assertEquals(listOf("Navigation voice in the car"), find("sound voice"))
        assertEquals(listOf("Sound"), find("sound"))
    }

    @Test fun `titles that start with it come first`() {
        assertEquals("Car buttons", find("car").first())
        assertTrue("Silence the phone while the car plays" in find("car"))
    }

    @Test fun `a car's own page isn't a second My cars`() {
        val hits = searchSettings("my cars", pages + (Page.CAR to "My cars"), settings + SettingHit(Page.CAR, "Video headers only once"))
        assertEquals(listOf(SettingHit(Page.CARS, null), SettingHit(Page.CARS, "Your cars")), hits)
    }

    @Test fun `nothing typed, nothing found`() {
        assertEquals(emptyList<String>(), find("  "))
        assertEquals(emptyList<String>(), find("zebra"))
    }
}
