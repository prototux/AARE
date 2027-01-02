package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.AareTheme
import net.prototux.aare.ui.theme.CardPlace
import net.prototux.aare.ui.theme.LayoutScreen
import net.prototux.aare.ui.theme.ThemeLayout
import net.prototux.aare.ui.theme.themeLayoutsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeLayoutTest {
    private val full = ThemeLayout("Full", mapOf("map" to CardPlace(0f, 0f, 100f, 100f)))
    private val half = ThemeLayout("Half", mapOf(
        "map" to CardPlace(0f, 0f, 56f, 100f),
        "media" to CardPlace(62f, 0f, 38f, 45f),
        "notification" to CardPlace(62f, 55f, 38f, 45f),
    ))
    private val music = ThemeLayout("Music", mapOf("media" to CardPlace(0f, 0f, 60f, 100f), "map" to CardPlace(60f, 0f, 40f, 100f)))
    private val car = HeadUnitKey("Car", 1280, 720)

    private fun problem(vararg cards: Pair<String, CardPlace>) = cutIntoCards(mapOf(*cards)).problem

    /** Does what the car's own actions do about layouts. */
    private class Switch(val state: CarUiState) {
        var home = 0
        val actions: CarActions = java.lang.reflect.Proxy.newProxyInstance(CarActions::class.java.classLoader, arrayOf(CarActions::class.java)) { _, m, args ->
            when (m.name) {
                "switchDashLayout" -> {
                    val key = state.layoutKey!!
                    state.dashLayouts = DashLayoutStore.fromJson(state.dashLayouts.selectLayout(key, args?.get(0) as String?).toJson())
                    if (args?.get(0) != null) state.dashboardCustom = true
                }
                "goHome" -> { home++; state.screen = CarScreen.Dashboard }
            }
            null
        } as CarActions
    }

    private fun state(vararg layouts: ThemeLayout) = CarUiState().apply {
        headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp
        theme = AareTheme.copy(layouts = layouts.toList())
    }

    @Test
    fun placesBecomeCutsInTheMiddleOfTheirGaps() {
        val root = cutIntoCards(half.cards).root as DashNode.Split
        assertEquals(SplitAxis.HORIZONTAL, root.axis)
        assertEquals("map", (root.children[0] as DashNode.Leaf).cardId)
        assertEquals(0.59f, root.weights[0], 0.001f)
        val column = root.children[1] as DashNode.Split
        assertEquals(SplitAxis.VERTICAL, column.axis)
        assertEquals(listOf("media", "notification"), column.leaves().map { it.cardId })
        assertEquals(0.5f, column.weights[0], 0.001f)
        assertEquals(DashNode.Leaf("map", "map"), cutIntoCards(full.cards).root)
    }

    @Test
    fun theOrderOfThePlacesDoesNotMatter() {
        assertEquals(cutIntoCards(half.cards).root, cutIntoCards(half.cards.entries.reversed().associate { it.key to it.value }).root)
    }

    @Test
    fun whatCannotBeCutIsRefusedWithAReason() {
        assertEquals(LayoutProblem.Kind.EMPTY, problem()?.kind)
        assertEquals(LayoutProblem.Kind.EMPTY, problem(" " to CardPlace(0f, 0f, 100f, 100f))?.kind)
        assertEquals(LayoutProblem(LayoutProblem.Kind.OUTSIDE, listOf("map")), problem("map" to CardPlace(20f, 0f, 100f, 100f)))
        assertEquals(LayoutProblem.Kind.OUTSIDE, problem("map" to CardPlace(Float.NaN, 0f, 100f, 100f))?.kind)
        assertEquals(LayoutProblem(LayoutProblem.Kind.TOO_SMALL, listOf("media")),
            problem("map" to CardPlace(0f, 0f, 95f, 100f), "media" to CardPlace(95f, 0f, 5f, 100f)))
        assertEquals(LayoutProblem(LayoutProblem.Kind.OVERLAP, listOf("map", "media")),
            problem("map" to CardPlace(0f, 0f, 70f, 100f), "media" to CardPlace(50f, 0f, 50f, 100f)))
        assertEquals(LayoutProblem(LayoutProblem.Kind.HOLE, listOf("media")),
            problem("map" to CardPlace(0f, 0f, 50f, 100f), "media" to CardPlace(50f, 0f, 50f, 60f)))
    }

    @Test
    fun cardsAroundAMiddleOneInterlock() {
        val turning = problem(
            "map" to CardPlace(0f, 0f, 60f, 40f), "media" to CardPlace(60f, 0f, 40f, 60f), "clock" to CardPlace(40f, 60f, 60f, 40f),
            "weather" to CardPlace(0f, 40f, 40f, 60f), "phone" to CardPlace(40f, 40f, 20f, 20f),
        )
        assertEquals(LayoutProblem.Kind.NO_CUT, turning?.kind)
    }

    @Test
    fun aScreenGetsTheLayoutsMadeForItInPlaceOfTheGeneralOnes() {
        val tallFull = full.copy(screen = LayoutScreen.TALL)
        val wide = music.copy(screen = LayoutScreen.WIDE)
        val all = listOf(full, half, tallFull, wide)
        assertEquals(listOf(full, half), themeLayoutsFor(all, LayoutScreen.ANY))
        assertEquals(listOf(half, tallFull), themeLayoutsFor(all, LayoutScreen.TALL))
        assertEquals(listOf(full, half, wide), themeLayoutsFor(all, LayoutScreen.WIDE))
        assertEquals(LayoutScreen.SMALL, LayoutScreen.of(800f, 480f))
        assertEquals(LayoutScreen.ANY, LayoutScreen.of(1280f, 720f))
        assertEquals(LayoutScreen.WIDE, LayoutScreen.of(1920f, 720f))
        assertEquals(LayoutScreen.TALL, LayoutScreen.of(720f, 1280f))
    }

    @Test
    fun aThemeWithoutLayoutsChangesNothing() {
        val s = state()
        assertNull(s.dashLayoutInUse())
        assertFalse(s.canPickDashLayout())
        assertEquals(listOf<String?>(null), s.dashLayoutChoices())
    }

    @Test
    fun theFirstLayoutShowsUntilAnotherIsPickedAndOneAloneHasNoSwitch() {
        val one = state(full)
        assertEquals("theme:Full", one.activeDashLayoutId())
        assertFalse(one.canPickDashLayout())
        // One that can't be cut is as if it weren't there.
        assertEquals(listOf("theme:Full"), state(full, ThemeLayout("Bad", mapOf("map" to CardPlace(0f, 0f, 40f, 100f)))).dashLayoutChoices())
    }

    @Test
    fun withTwoAPressChangesToTheOtherAndItIsRemembered() {
        val s = state(full, half)
        val a = Switch(s).actions
        assertTrue(s.canPickDashLayout())
        s.layoutSwitchPressed(a, now = 0)
        assertFalse(s.layoutPickerOpen)
        assertEquals("theme:Half", s.activeDashLayoutId())
        // Remembered by its name only: nothing is added to the user's layouts.
        assertTrue(s.savedDashLayouts().isEmpty())
        assertEquals("theme:Half", DashLayoutStore.fromJson(s.dashLayouts.toJson()).forHeadUnit(HeadUnitKey.SHARED).activeLayoutId)
        s.layoutSwitchPressed(a, now = 0)
        assertEquals("theme:Full", s.activeDashLayoutId())
        // A theme that brings none: the automatic one again.
        s.theme = AareTheme
        assertNull(s.activeDashLayoutId())
    }

    @Test
    fun theUsersOwnComeFirstAndFromThreeOnTheShelfOpens() {
        val s = state(full, half)
        s.dashLayouts = DashLayoutStore().saveLayout(HeadUnitKey.SHARED, NamedDashLayout("l1", "Mine", DashNode.Leaf("media", "media")), activate = false)
        assertEquals(listOf("l1", "theme:Full", "theme:Half"), s.dashLayoutChoices())
        val a = Switch(s).actions
        s.layoutSwitchPressed(a, now = 0)
        assertTrue(s.layoutPickerOpen)
        assertEquals("theme:Full", s.layoutPreviewId)
        s.layoutPreviewId = "l1"
        s.keepDashLayoutPreview(a)
        assertEquals("l1", s.activeDashLayoutId())
        assertEquals(DashNode.Leaf("media", "media"), s.dashLayoutOnScreen())
    }

    @Test
    fun theClassicLayoutSwitchesBesideTheOpenAppAndStaysInIt() {
        val s = state(full, half).apply { layout = CarLayout.CLASSIC }
        val switch = Switch(s)
        // The app list is home there: nothing beside it to switch.
        assertFalse(s.canPickDashLayout())
        s.screen = CarScreen.App("nav")
        assertTrue(s.canPickDashLayout())
        s.layoutSwitchPressed(switch.actions, now = 0)
        assertEquals("theme:Half", s.activeDashLayoutId())
        assertEquals(CarScreen.App("nav"), s.screen)
        assertEquals(0, switch.home)
        // The user's own are for a dashboard, which it doesn't have.
        s.dashLayouts = s.dashLayouts.saveLayout(HeadUnitKey.SHARED, NamedDashLayout("l1", "Mine", DashNode.Leaf("media", "media")))
        assertEquals(listOf("theme:Full", "theme:Half"), s.dashLayoutChoices())
        assertEquals("theme:Full", s.activeDashLayoutId())
    }

    @Test
    fun anAareThatKnowsNoThemeLayoutsStillReadsTheUsersLayouts() {
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("l1", "Mine", DashNode.Leaf("map", "map"))).selectLayout(car, themeLayoutId("Half"))
        val back = DashLayoutStore.fromJson(store.toJson()).forHeadUnit(car)
        assertEquals("theme:Half", back.activeLayoutId)
        assertNull(back.activeLayout)
        assertEquals(listOf("l1"), back.layouts.map { it.id })
        // Nothing else that isn't a saved layout can be picked.
        assertEquals(store, store.selectLayout(car, "gone"))
    }
}
