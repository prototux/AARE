package net.prototux.aare.ui.car

import android.text.format.DateUtils
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.media.Pill
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.buttonColors

/** The notifications as a page of their own, from the app grid or their card: their name and Clear all over them. */
@Composable
internal fun NotificationsPage(ui: CarUiState, modifier: Modifier) {
    val removed = rememberRemoved(ui)
    Column(modifier) {
        Row(Modifier.heightIn(min = 88.dp).padding(horizontal = SIDES), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.notif_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            if (ui.history.isNotEmpty()) Pill(stringResource(R.string.notif_clear_all), selected = false, single = true, onClick = removed::all)
        }
        Notifications(ui, removed, Modifier.fillMaxWidth().weight(1f))
    }
}

/** What was taken off the list, all of it or one by one, for as long as it can be brought back. */
@Stable
internal class Removed(private val ui: CarUiState) {
    /** How many times in a row: the seconds begin anew with each. */
    var times by mutableIntStateOf(0)
        private set
    fun all() { ui.clearHistory(); times++ }
    fun one(notice: CarNotice) { ui.hide(notice); times++ }
    fun bringBack() { ui.restoreHistory(); times = 0 }
    fun letGo() { ui.discardCleared(); times = 0 }
}

/** After Clear all or a swipe, what is gone can be brought back for a few seconds instead of asking first. */
@Composable
internal fun rememberRemoved(ui: CarUiState): Removed {
    val removed = remember(ui) { Removed(ui) }
    LaunchedEffect(removed.times) { if (removed.times > 0) { delay(UNDO_MS); removed.letGo() } }
    DisposableEffect(removed) { onDispose { removed.letGo() } }
    return removed
}

/**
 * The notification centre: the latest messages, newest first, with their actions. They count as seen
 * once they are here. A swipe takes one off the list, and no more.
 */
@Composable
internal fun Notifications(ui: CarUiState, removed: Removed, modifier: Modifier) {
    LaunchedEffect(Unit) { ui.unseen = 0 }
    Box(modifier) {
        if (ui.history.isEmpty()) Text(stringResource(R.string.notif_empty), Modifier.align(Alignment.Center).padding(SIDES),
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        History(ui, removed::one)
        // Not in the list's first line: a message further down may be the one swiped away.
        if (removed.times > 0) UndoButton(removed::bringBack, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
    }
}

/** On both sides of what is in the panel and on the page. */
internal val SIDES = 24.dp

@Composable
private fun History(ui: CarUiState, onHide: (CarNotice) -> Unit) {
    val driving = ui.drivingRestricted
    val now = minuteNow()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = SIDES, end = SIDES, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(ui.history, key = { it.key }) { n ->
            Row(Modifier.animateItem().fillMaxWidth().swipesOff { onHide(n) }.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                .carClickable(MaterialTheme.shapes.medium, onClick = n.open?.let { open -> { ui.panelOpen = false; open() } }).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val icon = n.icon
                if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(44.dp).clip(CircleShape))
                else Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // While driving the text stays hidden: it can be read aloud.
                    Text(if (driving) stringResource(R.string.notif_new_message_placeholder) else n.text, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(DateUtils.getRelativeTimeSpanString(n.timeMs, now, DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE).toString(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
                NoticeActions(n.actions)
            }
        }
    }
}

/** How long Clear all and a swipe can be undone. */
private const val UNDO_MS = 5_000L

/** Brings back what Clear all or a swipe removed: a full touch target, since it is only there for a moment. */
@Composable
private fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.large
    val (bg, fg) = buttonColors(solid = true, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    Row(
        modifier.height(LocalCarDimens.current.touchTarget).clip(shape).background(bg)
            .carClickable(shape, onClick = onClick).padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ButtonText(stringResource(R.string.notif_undo), MaterialTheme.typography.titleMedium, fg)
    }
}

/** The bell next to the clock, with the number of unseen notifications. [onClick] is null in the bar's status area, which is the button then. */
@Composable
internal fun NotificationBell(ui: CarUiState, size: StatusSize = StatusSize.SMALL, onClick: (() -> Unit)?) {
    Box(Modifier.size(size.bellTouch)) {
        Box(Modifier.matchParentSize().clip(CircleShape).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
            ButtonIcon(Icons.Rounded.Notifications, stringResource(R.string.notif_title), tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size.bell))
        }
        // Over the bell's shoulder, and not in the circle of its press light, which cuts off a number.
        if (ui.unseen > 0) UnseenBadge(ui.unseen, Modifier.offset(x = (size.bellTouch + size.bell) / 2 - size.bell * BADGE_ON_BELL, y = (size.bellTouch - size.bell) / 2 - 4.dp))
    }
}

/** So much of the bell's width is under its badge: enough of it stays to be seen as a bell. */
private const val BADGE_ON_BELL = 0.36f

/** How many notifications are new; past nine it doesn't say. */
@Composable
internal fun UnseenBadge(unseen: Int, modifier: Modifier = Modifier) =
    Badge(modifier) { Text(if (unseen > 9) stringResource(R.string.notif_unseen_overflow) else "$unseen", maxLines = 1) }
