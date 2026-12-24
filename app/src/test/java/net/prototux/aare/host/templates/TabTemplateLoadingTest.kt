package net.prototux.aare.host.templates

import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** An app starting cold sends a loading tab template first: reading it must not throw (#592). */
class TabTemplateLoadingTest {
    private val callback = object : TabTemplate.TabCallback {}

    @Test
    fun aLoadingTemplateHasNoActiveTabAndNoContents() {
        val t = TabTemplate.Builder(callback).setLoading(true).setHeaderAction(Action.APP_ICON).build()
        assertNull(t.activeTabOrNull)
        assertNull(t.tabContentsOrNull)
    }

    @Test
    fun aLoadedTemplateGivesItsActiveTab() {
        fun tab(id: String) = Tab.Builder().setTitle(id).setIcon(CarIcon.APP_ICON).setContentId(id).build()
        val list = ListTemplate.Builder().setSingleList(ItemList.Builder().build()).build()
        val t = TabTemplate.Builder(callback)
            .setHeaderAction(Action.APP_ICON)
            .addTab(tab("home"))
            .addTab(tab("library"))
            .setTabContents(TabContents.Builder(list).build())
            .setActiveTabContentId("home")
            .build()
        assertEquals("home", t.activeTabOrNull)
        assertNotNull(t.tabContentsOrNull)
    }
}
