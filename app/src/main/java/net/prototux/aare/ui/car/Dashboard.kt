package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.prototux.aare.car.CarData
import net.prototux.aare.host.templates.LocalTripShownElsewhere
import net.prototux.aare.ui.theme.LocalCarDimens

@Composable
internal fun Dashboard(
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    /** The space around the cards by default; a layout's own Border replaces it (see dashSpacing). */
    padding: Dp,
) {
    val gutter = LocalCarDimens.current.gutter
    val hasContent = rememberDashContent(state)
    // The user's cards are known while their file is there: a deleted one's place in a saved layout closes up.
    val known: (String) -> Boolean = { id -> DashCard.byId(id) != null || FaceCard.of(id)?.let { it.faceId in state.faces } == true }
    val ownCards = remember(state.faces) { state.faces.entries.associate { (id, spec) -> FaceCard(id).id to spec.name } }
    // The whole area, not padded by the caller: a layout's Border can be narrower than [padding], and
    // a card laid out past its parent's edge would be cut short and miss touches there.
    BoxWithConstraints(modifier) {
        val pad = padding.value
        val w = maxWidth.value - 2 * pad
        val h = maxHeight.value - 2 * pad
        val key = state.headUnitKey
        RememberContentSize(state, actions, key, w, h)
        val plan = rememberDashPlan(state, actions, state.layoutKey, w, h, pad, gutter, hasContent, known)
        SideEffect { state.automaticDashLayout = plan.automatic }
        val knobFocus = rememberDashKnobFocus(state, plan.previewing)
        val switching = rememberLayoutSwitching(state, plan.previewing, plan.editor)
        val tripCard = plan.geometry.leaves.any { it.leaf.cardId == DashCard.TRIP.id }
        CompositionLocalProvider(LocalTripShownElsewhere provides tripCard) {
            DashGrid(plan, knobFocus, switching, state, actions, navMap, hasContent, ownCards)
        }
        if (plan.editor == null && key != null) {
            // The shelf docks to the screen's edge, like a tab pulled out; the name keeps the dashboard's margin.
            DashLayoutShelf(state, actions, w, h, plan.automatic)
            Box(Modifier.fillMaxSize().padding(padding)) { DashLayoutName(state, actions, w / h) }
        }
    }
}

/** Which dashboard cards have something to show now. */
@Composable
private fun rememberDashContent(state: CarUiState): (String) -> Boolean {
    // Whether the OBD2 adapter is reading (the car card), without redrawing the dashboard on every reading.
    val obdReading by remember { net.prototux.aare.obdapp.ObdApp.snapshot.map { it.readings != null }.distinctUntilChanged() }.collectAsState(false)
    // Whether the car reports these, without redrawing the dashboard on every sample of its sensors.
    val hasSpeed by remember { CarData.state.map { it.speed != null }.distinctUntilChanged() }.collectAsState(CarData.state.value.speed != null)
    val hasVehicleData by remember { CarData.state.map { it.hasVehicleData() }.distinctUntilChanged() }.collectAsState(CarData.state.value.hasVehicleData())
    val hooks = LocalDashCardHooks.current
    // The map and the music always have something to show (a "where to?", "nothing playing").
    val hasContent: (String) -> Boolean = { id ->
        when (id) {
            DashCard.MAP.id, DashCard.MEDIA.id -> true
            DashCard.CALENDAR.id -> state.nextEvents.isNotEmpty()
            DashCard.NOTIFICATION.id -> state.history.isNotEmpty()
            DashCard.WEATHER.id -> state.weather != null
            DashCard.HOME.id -> !state.home.isEmpty
            DashCard.CAR.id -> obdReading
            DashCard.TRIP.id -> state.guiding()
            DashCard.CLOCK.id, DashCard.PHONE.id, DashCard.MONTH.id -> true
            DashCard.SPEED.id -> hasSpeed
            DashCard.VEHICLE.id -> hasVehicleData
            DashCard.QUEUE.id -> state.mediaQueue.isNotEmpty()
            DashCard.VISUALIZER.id -> state.nowPlaying?.playing == true && !state.drivingRestricted
            DashCard.VIDEO.id -> hooks.hasVideo()
            // One of the user's cards: while its file is there.
            else -> FaceCard.of(id)?.let { it.faceId in state.faces } == true
        }
    }
    return hasContent
}

/** Whether the layout shown has just changed, so that its cards move into place. */
@Composable
private fun rememberLayoutSwitching(state: CarUiState, previewing: Boolean, editor: DashEditor?): Boolean {
    // Only another layout moves the cards to their places (see morphFrom). Any other change, the
    // dashboard opening or a card with nothing to show going, is there at once.
    val shownNow = previewing to if (previewing) state.layoutPreviewId else state.activeDashLayoutId()
    val shownBefore = remember { arrayOf(shownNow) }
    val switching = editor == null && shownBefore[0] != shownNow
    SideEffect { shownBefore[0] = shownNow }
    return switching
}
