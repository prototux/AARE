package net.prototux.aare.ui.car

import android.content.pm.ApplicationInfo
import net.prototux.aare.host.CarAppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppSymbolTest {
    private fun app(kind: CarAppKind, pkg: String = "com.example.app", nav: Boolean = kind == CarAppKind.NAVIGATION, car: String? = null, category: Int = ApplicationInfo.CATEGORY_UNDEFINED) =
        appSymbol(kind, nav, pkg, setOfNotNull(car?.let { CarAppInfo.CATEGORY_PREFIX + it }), category)

    /** Each of the app's own screens says what it is. */
    @Test
    fun builtInScreensHaveASymbolOfTheirOwn() {
        val apps = setOf(CarAppKind.MEDIA, CarAppKind.TEMPLATED, CarAppKind.STANDALONE)
        for (kind in CarAppKind.entries - apps) assertNotEquals("$kind", AppSymbol.OTHER, app(kind))
    }

    @Test
    fun aNavigationAppIsOneHoweverItRuns() {
        assertEquals(AppSymbol.NAVIGATION, app(CarAppKind.NAVIGATION))
        assertEquals(AppSymbol.NAVIGATION, app(CarAppKind.STANDALONE, nav = true))
        assertEquals(AppSymbol.NAVIGATION, app(CarAppKind.STANDALONE, category = ApplicationInfo.CATEGORY_MAPS))
    }

    @Test
    fun musicUnlessTheNameSaysMore() {
        assertEquals(AppSymbol.MUSIC, app(CarAppKind.MEDIA))
        assertEquals(AppSymbol.RADIO, app(CarAppKind.MEDIA, "org.example.podcasts"))
        assertEquals(AppSymbol.RADIO, app(CarAppKind.MEDIA, "org.example.Radio"))
        assertEquals(AppSymbol.BOOKS, app(CarAppKind.MEDIA, "org.example.audiobookplayer"))
    }

    @Test
    fun whatAnAppToldTheCarThenWhatItToldAndroid() {
        assertEquals(AppSymbol.CHARGING, app(CarAppKind.TEMPLATED, car = "CHARGING"))
        assertEquals(AppSymbol.WEATHER, app(CarAppKind.TEMPLATED, car = "WEATHER"))
        assertEquals(AppSymbol.PLACE, app(CarAppKind.TEMPLATED, car = "POI"))
        assertEquals(AppSymbol.PLACE, app(CarAppKind.TEMPLATED, car = "POI", category = ApplicationInfo.CATEGORY_SOCIAL))
        assertEquals(AppSymbol.VIDEO, app(CarAppKind.STANDALONE, category = ApplicationInfo.CATEGORY_VIDEO))
        assertEquals(AppSymbol.OTHER, app(CarAppKind.STANDALONE))
    }

    @Test
    fun everySymbolCanBeDrawn() {
        for (symbol in AppSymbol.entries) assertEquals(24f, symbol.icon.viewportWidth)
    }
}
