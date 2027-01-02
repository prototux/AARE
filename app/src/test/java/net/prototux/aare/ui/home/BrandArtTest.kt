package net.prototux.aare.ui.home

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandArtTest {
    /** The home screen draws the launcher icon itself, for old Android: a new icon has to reach both. */
    @Test fun `the logo is the launcher icon's`() {
        val icon = File("src/main/res/drawable-v26/ic_launcher_foreground.xml").readText()
        val paths = Regex("android:pathData=\"([^\"]+)\"").findAll(icon).map { it.groupValues[1] }.toList()
        assertEquals(paths, listOf(LOGO_ROAD, LOGO_DASHES))
    }
}
