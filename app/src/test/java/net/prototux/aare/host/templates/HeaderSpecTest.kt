package net.prototux.aare.host.templates

import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ListTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The header of a car app's template, from whichever of its fields the app filled in. */
@Suppress("DEPRECATION") // the fields apps for older car API levels still set
class HeaderSpecTest {
    private val strip = ActionStrip.Builder().addAction(Action.PAN).build()

    private fun spec(t: ListTemplate) = headerSpec(headerOrNull { t.header }, t.title, t.headerAction, t.actionStrip)

    @Test
    fun buttonsWithoutATitleOrHeaderActionAreShown() {
        val spec = spec(ListTemplate.Builder().setLoading(true).setActionStrip(strip).build())
        assertNull(spec.start)
        assertEquals(listOf(Action.PAN), spec.end)
    }

    @Test
    fun theStripsButtonsAreShownOnce() {
        val spec = spec(ListTemplate.Builder().setLoading(true).setHeaderAction(Action.BACK).setActionStrip(strip).build())
        assertEquals(Action.BACK, spec.start)
        assertEquals(listOf(Action.PAN), spec.end)
    }

    @Test
    fun aTemplateWithNoneOfThemHasNoHeader() {
        assertTrue(spec(ListTemplate.Builder().setLoading(true).build()).isEmpty)
    }
}
