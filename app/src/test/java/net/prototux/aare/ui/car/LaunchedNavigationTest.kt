package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which launched apps go on running, and where a map of theirs shows. */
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
            assertEquals("$screen", setOf("com.waze"), state.launchedToKeep)
        }
    }

    @Test
    fun anotherOneLastsWhileItIsOnScreen() {
        val state = state().apply { activeNavAppId = hosted.id; screen = CarScreen.App(maps.id) }
        assertEquals(setOf("com.google.android.apps.maps"), state.launchedToKeep)
        state.screen = CarScreen.Dashboard
        assertEquals(emptySet<String>(), state.launchedToKeep)
    }

    /** Google Maps' Android Auto screen is a map under the cards like Waze's, never a card itself. */
    @Test
    fun anAndroidAutoScreenIsTheCarsNavigationToo() {
        val screen = CarAppEntry("s:maps", "com.google.android.apps.maps", "Maps", null, CarAppKind.STANDALONE, isNavigation = true, projected = true)
        val state = CarUiState().apply { apps.add(screen); layout = CarLayout.FLOATING; activeNavAppId = screen.id }
        assertEquals(true, state.keeps(screen))
        assertEquals(false, state.canShare(screen))
        assertEquals(setOf("com.google.android.apps.maps"), state.launchedToKeep)
    }

    /** Its rule changed or it was taken off the car screen on the phone. */
    @Test
    fun oneThatIsNoNavigationAppAnyMoreEnds() {
        val state = state().apply { activeNavAppId = waze.id }
        state.apps[0] = entry("com.waze", navigation = false)
        assertEquals(emptySet<String>(), state.launchedToKeep)
        state.apps.removeAt(0)
        assertEquals(emptySet<String>(), state.launchedToKeep)
    }

    /** With the screen to itself a video app lasts as long as it is on it; sharing it, until it's closed or another one takes its place. */
    @Test
    fun anAppThatSharesTheScreenGoesOnOnItsCard() {
        val state = state().apply { layout = CarLayout.FLOATING; activeNavAppId = waze.id; screen = CarScreen.App(video.id); sharingAppId = video.id }
        val both = setOf("com.waze", "org.example.video")
        assertEquals(both, state.launchedToKeep)
        state.screen = CarScreen.Dashboard
        assertEquals("not a setting that is off", setOf("com.waze"), state.launchedToKeep)
        state.sharesScreen = true
        for (screen in listOf(CarScreen.Dashboard, CarScreen.Launcher, CarScreen.App(waze.id), CarScreen.App(video.id))) {
            state.screen = screen
            assertEquals("$screen", both, state.launchedToKeep)
        }
        state.screen = CarScreen.Dashboard
        state.sharingAppId = null
        assertEquals(setOf("com.waze"), state.launchedToKeep)
    }

    /** Only a phone app has a picture to put on a card, only where cards lie over the map, and the map's own app is behind them. */
    @Test
    fun aPhoneAppSharesTheScreenWithTheMap() {
        val state = state()
        assertEquals(false, state.canShare(video))
        for (layout in listOf(CarLayout.FLOATING, CarLayout.FLOATING_ROW)) {
            state.layout = layout
            assertEquals(listOf(false, false, false, true), listOf(waze, maps, hosted, video).map(state::canShare))
        }
    }

    @Test
    fun aPhoneAppsMapNeedsACardOfAPhonesSize() {
        assertEquals(true, launchedMapFits(538.dp, 813.dp))
        assertEquals(false, launchedMapFits(538.dp, 120.dp))
        assertEquals(false, launchedMapFits(240.dp, 813.dp))
    }
}
