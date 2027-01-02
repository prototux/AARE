package net.prototux.aare.tts

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleFitTest {
    /** As the framework asks: ISO 3 codes in the language's and the country's place. */
    private val brazil = Locale("por", "BRA", "")

    @Test
    fun theRegionAskedForFitsBest() {
        assertEquals(3, localeFit(Locale("pt", "BR"), brazil))
        assertEquals(1, localeFit(Locale("pt", "PT"), brazil))
        assertEquals(0, localeFit(Locale("es", "MX"), brazil))
        assertEquals(3, localeFit(Locale("zh", "TW"), Locale("zho", "TWN")))
        assertEquals(1, localeFit(Locale("zh", "CN"), Locale("zho", "TWN")))
    }

    @Test
    fun anEngineThatNamesItsVoicesWithIso3CodesFitsToo() = assertEquals(3, localeFit(Locale("por", "BRA"), brazil))

    @Test
    fun aVoiceVariantStillCountsAsTheSameRegion() = assertEquals(2, localeFit(Locale("pt", "BR", "x"), brazil))

    @Test
    fun aLanguageWithoutACountryIsFoundInAnyRegion() {
        assertEquals(3, localeFit(Locale("pt"), Locale("por")))
        assertEquals(1, localeFit(Locale("pt", "BR"), Locale("por")))
    }
}
