package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonIcon

/**
 * The dashboard's cards, for the car's and the phone's settings: each can be shown or hidden, and
 * the shown ones moved up or down (the first gets the most room). [own]: the user's own cards, by
 * card id with their names, listed like the others. With [mapBig] the map is the big card, on the
 * left, wherever it is in the order, so it is listed first and doesn't move: the others move below
 * it. With [scrolls] none is big. Else lines part the big card, the small one above and those below, which take turns in the last
 * place with [takeTurns]: as on the usual screen, three places. [rowHeight] is the touch target: the car's is bigger than the
 * phone's.
 */
@Composable
internal fun DashboardCardsEditor(
    order: List<DashItem>,
    rowHeight: Dp,
    available: List<DashCard> = DashCard.entries,
    own: Map<String, String> = emptyMap(),
    mapBig: Boolean = false,
    takeTurns: Boolean = false,
    /** Over the map, where all of them are, one after the other. */
    scrolls: Boolean = false,
    onChange: (List<DashItem>) -> Unit,
) {
    val all: List<DashItem> = available + own.keys.mapNotNull(FaceCard::of)
    // A card saved in the order may not be listed now (its file is gone, the adapter's card): it keeps its place.
    val listed = order.filter { it in all }
    Column {
        Text(stringResource(R.string.dash_cards_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (scrolls) R.string.dash_cards_hint_scrolls else if (takeTurns) R.string.dash_cards_hint_turns else R.string.dash_cards_hint),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pinned = mapBig && DashCard.MAP in listed
        // The cards the arrows move: all the shown ones, or with the map pinned, the others.
        val movable = if (pinned) listed - DashCard.MAP else listed
        val shownRows = if (pinned) listOf(DashCard.MAP) + movable else listed
        // The shown cards in their order, then the hidden ones.
        (shownRows + all.filter { it !in order }).forEach { card ->
            val k = shownRows.indexOf(card)
            val shown = k >= 0
            val i = movable.indexOf(card)
            if (!scrolls && (k == 1 || k == 2)) HorizontalDivider(Modifier.padding(vertical = 10.dp))
            // The last shown card can't be hidden: an empty dashboard is no use.
            val canToggle = !(shown && listed.size == 1)
            Row(Modifier.fillMaxWidth().heightIn(min = rowHeight), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = rowHeight)
                        .carClickable(RectangleShape, enabled = canToggle) { onChange(order.withCard(card, !shown)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Decorative only (onCheckedChange = null): the row above carries the click and
                    // the knob focus highlight, see the allowlist in CarScreenReachabilityCheckTest.
                    Checkbox(checked = shown, onCheckedChange = null, enabled = canToggle)
                    Spacer(Modifier.width(12.dp))
                    Text(own[card.id] ?: (card as? DashCard)?.let { stringResource(it.label) }.orEmpty(), style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (shown && i >= 0) {
                    IconButton(onClick = { onChange(order.movedAmong(movable, i, -1)) }, enabled = i > 0, modifier = Modifier.size(rowHeight)) {
                        ButtonIcon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up), tint = LocalContentColor.current)
                    }
                    IconButton(onClick = { onChange(order.movedAmong(movable, i, 1)) }, enabled = i < movable.lastIndex, modifier = Modifier.size(rowHeight)) {
                        ButtonIcon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down), tint = LocalContentColor.current)
                    }
                }
            }
        }
    }
}

/** The seconds between changes the settings offer, 0 (never) first. */
internal val ROTATE_SECONDS = listOf(0, 5, 10, 15, 30, 60)

/** [ROTATE_SECONDS] named, with the [current] one if it's another (a restored backup's), for a choice in the car's and the phone's settings. */
@Composable
internal fun rotateOptions(current: Int): List<Pair<String, String>> = (ROTATE_SECONDS + current).distinct().sorted().map {
    it.toString() to if (it == 0) stringResource(R.string.dash_rotate_never) else stringResource(R.string.dash_rotate_seconds, it)
}

internal val DashCard.label: Int
    get() = when (this) {
        DashCard.MAP -> R.string.dash_card_map
        DashCard.MEDIA -> R.string.dash_card_media
        DashCard.CALENDAR -> R.string.dash_card_calendar
        DashCard.NOTIFICATION -> R.string.dash_card_notification
        DashCard.WEATHER -> R.string.dash_card_weather
        DashCard.HOME -> R.string.dash_card_home
        DashCard.CAR -> R.string.obd_dash_card
        DashCard.TRIP -> R.string.dash_card_trip
        DashCard.CLOCK -> R.string.dash_card_clock
        DashCard.PHONE -> R.string.dash_card_phone
        DashCard.SPEED -> R.string.dash_card_speed
        DashCard.VEHICLE -> R.string.dash_card_vehicle
        DashCard.QUEUE -> R.string.dash_card_queue
        DashCard.VISUALIZER -> R.string.dash_card_visualizer
    }
