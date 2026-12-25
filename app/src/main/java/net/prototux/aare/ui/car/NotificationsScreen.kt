package net.prototux.aare.ui.car

import android.text.format.DateUtils
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.BadgedBox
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

/**
 * The user's buttons ([tiles]) and under them the notification centre: the latest messages, newest first,
 * with their actions. A swipe takes one off the list, and no more. [onEdit] chooses the buttons.
 */
@Composable
internal fun NotificationsScreen(ui: CarUiState, actions: CarActions, tiles: List<PanelTile>, modifier: Modifier, onEdit: (() -> Unit)?) {
    LaunchedEffect(Unit) { ui.unseen = 0 }
    // After Clear all or a swipe, what is gone can be brought back for a few seconds instead of asking first.
    // How many times in a row: the seconds begin anew with each.
    var undone by remember { mutableIntStateOf(0) }
    val undo = undone > 0
    LaunchedEffect(undone) { if (undone > 0) { delay(UNDO_MS); undone = 0; ui.discardCleared() } }
    DisposableEffect(Unit) { onDispose { ui.discardCleared() } }
    val restore = { ui.restoreHistory(); undone = 0 }
    // A home action's question.
    val asked = remember { mutableStateOf<HomeButton?>(null) }
    BoxWithConstraints(modifier) {
        val width = maxWidth - SIDES * 2
        History(ui, onHide = { ui.hide(it); undone++ }, onClear = { ui.clearHistory(); undone++ }) {
            PanelTiles(tiles, width, onEdit) { tile -> if (tile.asks != null) asked.value = tile.asks else tile.run() }
        }
        // Not in the list's first line: a message further down may be the one swiped away.
        if (undo) UndoButton(restore, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        ConfirmOverlay(asked, actions, Modifier.matchParentSize())
    }
}

private val SIDES = 24.dp

@Composable
private fun History(ui: CarUiState, onHide: (CarNotice) -> Unit, onClear: () -> Unit, buttons: @Composable () -> Unit) {
    val driving = ui.drivingRestricted
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = SIDES, end = SIDES, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "buttons") { buttons() }
        item(key = "title") {
            Row(Modifier.heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (ui.history.isEmpty()) R.string.notif_empty else R.string.notif_title), modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, color = if (ui.history.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (ui.history.isNotEmpty()) Pill(stringResource(R.string.notif_clear_all), selected = false, single = true, onClick = onClear)
            }
        }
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
                Text(DateUtils.getRelativeTimeSpanString(n.timeMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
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

/** The bell next to the clock, with the number of unseen notifications. */
@Composable
internal fun NotificationBell(ui: CarUiState, size: StatusSize = StatusSize.SMALL, onClick: () -> Unit) {
    Box(Modifier.size(size.bellTouch).clip(CircleShape).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        // The badge inside the bell's circle, not on its edge, where the circle cut it off.
        BadgedBox(badge = {
            if (ui.unseen > 0) Badge { Text(if (ui.unseen > 9) stringResource(R.string.notif_unseen_overflow) else "${ui.unseen}") }
        }) {
            ButtonIcon(Icons.Rounded.Notifications, stringResource(R.string.notif_title), tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size.bell))
        }
    }
}
