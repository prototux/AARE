package net.prototux.aare.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.LocalOwnCards

/** A slot's card, or all those sharing it. */
@Composable
internal fun slotLabel(leaf: DashNode.Leaf): String = leaf.cards.map { cardLabel(it) }.joinToString(" · ")

@Composable
internal fun cardLabel(cardId: String): String = when (cardId) {
    DashCard.MAP.id -> stringResource(R.string.dash_card_map)
    DashCard.MEDIA.id -> stringResource(R.string.dash_card_media)
    DashCard.CALENDAR.id -> stringResource(R.string.dash_card_calendar)
    DashCard.NOTIFICATION.id -> stringResource(R.string.dash_card_notification)
    DashCard.WEATHER.id -> stringResource(R.string.dash_card_weather)
    DashCard.HOME.id -> stringResource(R.string.dash_card_home)
    DashCard.CAR.id -> stringResource(R.string.obd_dash_card)
    DashCard.TRIP.id -> stringResource(R.string.dash_card_trip)
    DashCard.CLOCK.id -> stringResource(R.string.dash_card_clock)
    DashCard.PHONE.id -> stringResource(R.string.dash_card_phone)
    DashCard.SPEED.id -> stringResource(R.string.dash_card_speed)
    DashCard.VISUALIZER.id -> stringResource(R.string.dash_card_visualizer)
    DashCard.MONTH.id -> stringResource(R.string.dash_card_month)
    DashCard.VEHICLE.id -> stringResource(R.string.dash_card_vehicle)
    DashCard.QUEUE.id -> stringResource(R.string.dash_card_queue)
    DashCard.VIDEO.id -> stringResource(R.string.dash_card_video)
    // One of the user's cards, by its own name.
    else -> LocalOwnCards.current[cardId] ?: cardId
}
