package net.prototux.aare.ui.car

import net.prototux.aare.MemoryPrefs
import net.prototux.aare.settings.DashboardPrefs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which layouts a car shows: its own, or the ones every car shares. And what was saved before there was a choice. */
class DashOwnLayoutsTest {
    private val golf = HeadUnitKey("Golf", 800, 480)
    private val golfWide = HeadUnitKey("Golf", 1280, 480)
    private val yaris = HeadUnitKey("Yaris", 1280, 720)
    private val shared = HeadUnitKey.SHARED
    private fun layout(id: String) = NamedDashLayout(id, id.uppercase(), DashNode.Leaf("map", DashCard.MAP.id))

    private val both = DashLayoutStore().rememberHeadUnit(golf).rememberHeadUnit(yaris)

    private fun state(car: HeadUnitKey, store: DashLayoutStore, custom: Boolean) = CarUiState().apply {
        headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp
        dashLayouts = store
        dashboardCustom = custom
    }

    @Test fun `a car follows the shared layouts until it has its own`() {
        val store = both.saveLayout(shared, layout("s")).saveLayout(yaris, layout("y"))
        assertEquals(shared, store.layoutKey(golf))
        assertEquals(yaris, store.layoutKey(yaris))
        assertEquals("s", state(golf, store, custom = true).shownDashLayout?.id)
        assertEquals("y", state(yaris, store, custom = true).shownDashLayout?.id)
    }

    @Test fun `the shared switch is nothing to a car with its own`() {
        val store = both.saveLayout(shared, layout("s")).saveLayout(yaris, layout("y"))
        assertNull(state(golf, store, custom = false).shownDashLayout)
        assertEquals("y", state(yaris, store, custom = false).shownDashLayout?.id)
    }

    @Test fun `a car's own can be the automatic one`() {
        val store = both.saveLayout(shared, layout("s")).setOwn("Golf", true)
        assertEquals(golf, store.layoutKey(golf))
        assertNull(state(golf, store, custom = true).shownDashLayout)
    }

    @Test fun `own counts for every screen size of the car`() {
        val store = both.saveLayout(golf, layout("g"))
        assertTrue(store.hasOwn("Golf"))
        assertEquals(golfWide, store.rememberHeadUnit(golfWide).layoutKey(golfWide))
        assertFalse(store.setOwn("Golf", false).hasOwn("Golf"))
    }

    @Test fun `following the shared one keeps the car's layouts for later`() {
        val store = both.saveLayout(golf, layout("g")).setOwn("Golf", false)
        assertEquals(shared, store.layoutKey(golf))
        assertEquals("g", store.setOwn("Golf", true).forHeadUnit(golf).activeLayout?.id)
    }

    @Test fun `the shared layouts are no car`() {
        val store = both.saveLayout(shared, layout("s"))
        assertEquals(listOf(golf, yaris), store.knownHeadUnits())
        assertEquals(store, store.setOwn("", true))
        assertEquals("s", store.forgetCar("Golf").forHeadUnit(shared).activeLayout?.id)
    }

    @Test fun `who has what survives being saved`() {
        val store = both.saveLayout(shared, layout("s")).saveLayout(shared, layout("t"), activate = false).saveLayout(yaris, layout("y")).setOwn("Golf", true)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store.entries, back.entries)
        assertEquals("s", back.forHeadUnit(shared).activeLayoutId)
    }

    @Test fun `a copy for another car becomes that car's own`() {
        val (store, id) = both.saveLayout(shared, layout("s")).copyLayout(layout("s"), shared, yaris, "S")!!
        assertEquals(yaris, store.layoutKey(yaris))
        assertEquals(id, store.forHeadUnit(yaris).activeLayoutId)
        assertEquals(shared, store.layoutKey(golf))
    }

    @Test fun `the phone draws the shared layouts for a car that shows them`() {
        assertNull(DashLayoutStore().sharedScreen())
        assertEquals(golf, both.saveLayout(yaris, layout("y")).sharedScreen()?.key)
        assertEquals(yaris, both.setOwn("Golf", true).setOwn("Yaris", true).sharedScreen()?.key)
    }

    @Test fun `layouts of a car without a page stay within reach`() {
        val store = both.saveLayout(golf, layout("g"))
        assertEquals(listOf(golf), store.withoutPage(setOf("Yaris")))
        assertEquals(emptyList<HeadUnitKey>(), store.withoutPage(setOf("Golf")))
    }

    // ------------------------------------------------ saved before there was a choice

    /** As AARE saved it then: no "shared", nobody's "own". */
    private fun before(store: DashLayoutStore): String {
        val json = JSONObject(store.toJson())
        json.remove("shared")
        json.getJSONArray("hus").let { hus -> for (i in 0 until hus.length()) hus.getJSONObject(i).remove("own") }
        return json.toString()
    }
    private val old = before(both.saveLayout(golf, layout("g")).saveLayout(golf, layout("h"), activate = false))

    private fun settled(raw: String?, custom: Boolean?): DashboardPrefs {
        val prefs = MemoryPrefs()
        raw?.let { prefs.edit().putString("dashboard_layouts", it).apply() }
        custom?.let { prefs.edit().putBoolean("dashboard_custom", it).apply() }
        return DashboardPrefs(prefs).apply { settleOwnDashboards() }
    }

    @Test fun `each car shows after the update what it showed before`() {
        for (custom in listOf(true, null)) {
            val prefs = settled(old, custom)
            val store = DashLayoutStore.fromJson(prefs.dashboardLayouts)
            assertEquals("g", state(golf, store, prefs.dashboardCustom).shownDashLayout?.id)
            assertNull(state(yaris, store, prefs.dashboardCustom).shownDashLayout)
            assertFalse(store.hasOwn("Yaris"))
        }
    }

    @Test fun `with the dashboard on Automatic it stays that, and the layouts stay saved`() {
        val prefs = settled(old, custom = false)
        val store = DashLayoutStore.fromJson(prefs.dashboardLayouts)
        assertNull(state(golf, store, prefs.dashboardCustom).shownDashLayout)
        assertEquals(listOf("g", "h"), store.forHeadUnit(golf).layouts.map { it.id })
        assertTrue(store.hasOwn("Golf"))
    }

    @Test fun `it is settled only once`() {
        val prefs = settled(old, custom = true)
        prefs.dashboardLayouts = DashLayoutStore.fromJson(prefs.dashboardLayouts).setOwn("Golf", false).toJson()
        prefs.dashboardCustom = true
        prefs.settleOwnDashboards()
        assertFalse(DashLayoutStore.fromJson(prefs.dashboardLayouts).hasOwn("Golf"))
        assertTrue(prefs.dashboardCustom)
    }

    @Test fun `what can't be read, or isn't there, is left alone`() {
        assertNull(settled(null, custom = true).dashboardLayouts)
        assertTrue(settled(null, custom = true).dashboardCustom)
        assertEquals("not json", settled("not json", null).dashboardLayouts)
        val newer = """{"v":2,"hus":[{"hu":"Golf","w":800,"h":480,"layouts":[]}]}"""
        assertEquals(newer, settled(newer, null).dashboardLayouts)
    }
}
