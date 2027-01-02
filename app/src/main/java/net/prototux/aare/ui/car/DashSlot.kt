package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.R
import net.prototux.aare.car.CarData

/** One dashboard card in its slot ([modifier] sizes it); [compact] for a thin strip. */
@Composable
internal fun DashSlot(
    cardId: String,
    /** The first map card: it shows the navigation app (there is one map surface); another shows a plain tile. */
    primaryMap: Boolean,
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    compact: Boolean,
) {
    when (DashCard.byId(cardId)) {
        // One of the user's cards (nothing for an id from a later version).
        null -> FaceCard.of(cardId)?.let { state.faces[it.faceId] }?.let { spec ->
            val background = !slotHasBackground()
            Card(modifier) { FaceView(spec, state, Modifier.fillMaxSize(), background) }
        }
        DashCard.MAP -> if (primaryMap) NavCard(state, actions, navMap, modifier) else Card(modifier, onClick = { state.app(state.activeNavAppId)?.let(actions::openApp) }) {
            Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.dash_layout_map_elsewhere), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DashCard.MEDIA -> MediaCard(state, actions, compact = compact, modifier = modifier)
        DashCard.CALENDAR -> state.nextEvents.takeIf { it.isNotEmpty() }?.let { events ->
            Card(modifier) { CalendarAgendaCard(events, actions::navigateTo, actions::dismissEvent, Modifier.fillMaxSize()) }
        }
        DashCard.NOTIFICATION -> state.history.firstOrNull()?.let { latest ->
            Card(modifier, onClick = { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }) {
                LatestNotification(latest, state.drivingRestricted)
            }
        }
        DashCard.WEATHER -> state.weather?.let { weather -> Card(modifier, title = cardName(cardId)) { WeatherCard(weather) } }
        DashCard.HOME -> if (!state.home.isEmpty) Card(modifier, title = cardName(cardId)) {
            HomeCard(state.home, actions, compact, onOpen = { state.apps.firstOrNull { it.kind == CarAppKind.HOME }?.let(actions::openApp) })
        }
        DashCard.CAR -> {
            val obd by net.prototux.aare.obdapp.ObdApp.snapshot.collectAsState()
            if (obd.readings != null) Card(modifier, onClick = { state.apps.firstOrNull { it.kind == CarAppKind.OBD }?.let(actions::openApp) }, title = cardName(cardId)) {
                net.prototux.aare.ui.car.obd.ObdDashCard(obd, compact)
            }
        }
        DashCard.TRIP -> TripCard(state, actions, compact, modifier)
        DashCard.CLOCK -> ClockCard(state, modifier)
        DashCard.PHONE -> PhoneCard(state, actions, modifier)
        DashCard.SPEED -> SpeedCard(CarData.state.collectAsState().value, modifier)
        DashCard.VEHICLE -> VehicleCard(CarData.state.collectAsState().value, modifier)
        DashCard.QUEUE -> QueueCard(state, actions, modifier)
        DashCard.VISUALIZER -> VisualizerCard(state, actions, modifier)
        DashCard.MONTH -> MonthCard(modifier)
        DashCard.VIDEO -> Card(modifier) { LocalDashCardHooks.current.video(Modifier.fillMaxSize()) }
    }
}

/**
 * A card with nothing to show now (no event, no notification): in the layout editor, so it can be
 * moved; and on a saved layout where every card is empty, so the dashboard isn't blank.
 */
@Composable
internal fun EmptyCard(cardId: String, modifier: Modifier) = Card(modifier) {
    // Some cards say why they're empty; the rest say there's nothing now.
    val message = when (cardId) {
        DashCard.VEHICLE.id -> R.string.dash_vehicle_none
        DashCard.TRIP.id -> R.string.dash_trip_none
        DashCard.QUEUE.id -> R.string.dash_queue_empty
        DashCard.CAR.id -> R.string.dash_car_none
        DashCard.VIDEO.id -> R.string.dash_video_none
        DashCard.CALENDAR.id -> R.string.dash_no_events
        else -> R.string.common_nothing_to_show
    }
    Column(Modifier.fillMaxSize().padding(cardPadding(12.dp)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        FitText(cardName(cardId), MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, minSize = 12.sp)
        FitText(stringResource(message), MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, minSize = 11.sp, maxLines = 3)
    }
}
