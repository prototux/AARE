package net.prototux.aare.host

import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.model.TemplateInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stacks are top first, as the app sends them. */
class TemplateRefreshTest {
    private fun screen(id: String, type: Class<out Template> = ListTemplate::class.java) = TemplateInfo(type, id)

    @Test
    fun `the same screen with a new template id is refreshed`() {
        assertTrue(isRefresh(listOf(screen("2"), screen("1")), listOf(screen("3"), screen("1"))))
    }

    @Test
    fun `a screen opened or closed is a new one`() {
        assertFalse(isRefresh(listOf(screen("1")), listOf(screen("2"), screen("1"))))
        assertFalse(isRefresh(listOf(screen("2"), screen("1")), listOf(screen("1"))))
    }

    @Test
    fun `another template on top or another screen below is a new one`() {
        assertFalse(isRefresh(listOf(screen("1")), listOf(screen("1", MessageTemplate::class.java))))
        assertFalse(isRefresh(listOf(screen("3"), screen("1")), listOf(screen("3"), screen("2"))))
    }

    @Test
    fun `without a stack nothing is refreshed`() {
        assertFalse(isRefresh(emptyList(), emptyList()))
        assertFalse(isRefresh(emptyList(), listOf(screen("1"))))
    }
}
