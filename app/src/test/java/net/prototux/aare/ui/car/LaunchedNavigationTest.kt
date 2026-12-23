package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which launched navigation apps go on running, and where their map shows. */
class LaunchedNavigationTest {
    private fun entry(pkg: String, kind: CarAppKind = CarAppKind.STANDALONE, navigation: Boolean = true) =
        CarAppEntry("$kind:$pkg", pkg, pkg, null, kind, isNavigation = navigation)

    private val waze = entry("com.waze")
    private val maps = entry("com.google.android.apps.maps")
    private val hosted = entry("app.organicmaps", CarAppKind.NAVIGATION)
    private val video = entry("org.example.video", navigation = false)

    private fun state() = CarUiState().apply { apps.addAll(listOf(waze, maps, hosted, video)) }

    @Test
    fun theCarsNavigationAppGoesOnUnderEveryScreen() {
        val state = state().apply { activeNavAppId = waze.id }
        for (screen in listOf(CarScreen.Dashboard, CarScreen.Launcher, CarScreen.App(waze.id), CarScreen.App(video.id))) {
            state.screen = screen
            assertEquals("$screen", setOf("com.waze"), state.launchedNavigation)
        }
    }

    @Test
    fun anotherOneLastsWhileItIsOnScreen() {
        val state = state().apply { activeNavAppId = hosted.id; screen = CarScreen.App(maps.id) }
        assertEquals(setOf("com.google.android.apps.maps"), state.launchedNavigation)
        state.screen = CarScreen.Dashboard
        assertEquals(emptySet<String>(), state.launchedNavigation)
    }

    /** Its rule changed or it was taken off the car screen on the phone. */
    @Test
    fun oneThatIsNoNavigationAppAnyMoreEnds() {
        val state = state().apply { activeNavAppId = waze.id }
        state.apps[0] = entry("com.waze", navigation = false)
        assertEquals(emptySet<String>(), state.launchedNavigation)
        state.apps.removeAt(0)
        assertEquals(emptySet<String>(), state.launchedNavigation)
    }

    @Test
    fun aPhoneAppsMapNeedsACardOfAPhonesSize() {
        assertEquals(true, launchedMapFits(538.dp, 813.dp))
        assertEquals(false, launchedMapFits(538.dp, 120.dp))
        assertEquals(false, launchedMapFits(240.dp, 813.dp))
    }
}
