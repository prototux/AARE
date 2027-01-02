package net.prototux.aare.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.layout.PhoneEditorTab
import net.prototux.aare.ui.layout.PhoneLayoutEditorContent
import net.prototux.aare.ui.theme.PhoneTheme
import org.junit.Rule
import org.junit.Test

/**
 * Phone dashboard layout editor mockups on a 411 x 900 dp portrait phone (Card tab and Layout tab).
 * Run `./gradlew :app:recordPaparazziDebug -Pmockups --no-configuration-cache --tests '*PhoneLayoutEditorMockups*'`.
 */
class PhoneLayoutEditorMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 411 * 2,
            screenHeight = 900 * 2,
            xdpi = 320,
            ydpi = 320,
            density = Density.XHIGH,
            orientation = ScreenOrientation.PORTRAIT,
            softButtons = false,
        ),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val car = HeadUnitKey("Google Desktop Head Unit", 1280, 480)

    /** Round top-row pills over square bottom cards. */
    private val ddTree = DashNode.Split(
        SplitAxis.VERTICAL,
        listOf(
            DashNode.Split(
                SplitAxis.HORIZONTAL,
                listOf(
                    DashNode.Leaf("trip", DashCard.TRIP.id, hideWhenEmpty = true, cornerDp = DASH_CORNER_ROUND),
                    DashNode.Leaf("speed", DashCard.SPEED.id, cornerDp = DASH_CORNER_ROUND),
                    DashNode.Leaf("phone", DashCard.PHONE.id, hideWhenEmpty = true, cornerDp = DASH_CORNER_ROUND),
                    DashNode.Leaf("clock", DashCard.CLOCK.id, cornerDp = DASH_CORNER_ROUND),
                    DashNode.Leaf("weather", DashCard.WEATHER.id, cornerDp = DASH_CORNER_ROUND),
                ),
                listOf(0.18f, 0.09f, 0.49f, 0.14f, 0.10f),
            ),
            DashNode.Split(
                SplitAxis.HORIZONTAL,
                listOf(
                    DashNode.Leaf("map", DashCard.MAP.id),
                    DashNode.Split(
                        SplitAxis.VERTICAL,
                        listOf(DashNode.Leaf("media", DashCard.MEDIA.id), DashNode.Leaf("visualizer", DashCard.VISUALIZER.id)),
                        listOf(0.62f, 0.38f),
                    ),
                    DashNode.Leaf("queue", DashCard.QUEUE.id),
                    DashNode.Leaf("calendar", DashCard.CALENDAR.id),
                ),
                listOf(0.28f, 0.28f, 0.22f, 0.22f),
            ),
        ),
        listOf(0.18f, 0.82f),
    )

    private val store = DashLayoutStore()
        .rememberContentSize(car, widthDp = 1260, heightDp = 472)
        .saveLayout(
            car,
            NamedDashLayout(
                id = "dd",
                name = "DD",
                root = ddTree,
                favorite = true,
                cornerDp = 0,
                hideRail = true,
            ),
            activate = true,
        )

    @Test fun cardTab() = shot(PhoneEditorTab.CARD)
    @Test fun layoutTab() = shot(PhoneEditorTab.LAYOUT)

    private fun shot(tab: PhoneEditorTab) {
        paparazzi.snapshot {
            PhoneTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 20.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        tonalElevation = 6.dp,
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        PhoneLayoutEditorContent(
                            store = store,
                            key = car,
                            initialLayoutId = "dd",
                            cardOrder = DashCard.DEFAULT.map { it.id },
                            mapBig = false,
                            formatName = { "Layout $it" },
                            onStoreChange = {},
                            onRequestRename = { _, _ -> },
                            onDismiss = {},
                            initialTab = tab,
                        )
                    }
                }
            }
        }
    }
}
