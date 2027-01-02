package net.prototux.aare.ui.car

import android.text.format.DateUtils
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.media.Pill
import net.prototux.aare.media.Placeholder
import net.prototux.aare.ui.theme.LocalCarDimens

/** The notification centre: the latest messages, newest first, with their actions. */
@Composable
internal fun NotificationsScreen(ui: CarUiState, modifier: Modifier) {
    LaunchedEffect(Unit) { ui.unseen = 0 }
    val driving = ui.drivingRestricted
    val capitals = LocalCarSkin.current.capitals
    // After Clear all, the list can be brought back for a few seconds instead of asking first.
    var undo by remember { mutableStateOf(false) }
    LaunchedEffect(undo) { if (undo) { delay(UNDO_MS); undo = false; ui.discardCleared() } }
    DisposableEffect(Unit) { onDispose { ui.discardCleared() } }
    val restore = { ui.restoreHistory(); undo = false }
    if (ui.history.isEmpty()) {
        Box(modifier.background(MaterialTheme.colorScheme.background)) {
            Placeholder(stringResource(R.string.notif_empty), loading = false, icon = Icons.Rounded.Notifications)
            if (undo) UndoButton(restore, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
        }
        return
    }
    LazyColumn(
        modifier.background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titleText(stringResource(R.string.notif_title), capitals), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (undo) UndoButton(restore)
                else Pill(stringResource(R.string.notif_clear_all), selected = false, onClick = { ui.clearHistory(); undo = true })
            }
        }
        items(ui.history, key = { it.key }) { n ->
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                .carClickable(MaterialTheme.shapes.medium, onClick = n.open).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = n.icon
                    if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(44.dp).clip(CircleShape))
                    else Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(titleText(n.title, capitals), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // While driving a message's text stays hidden: it can be read aloud.
                        Text(if (driving && n.message) stringResource(R.string.notif_new_message_placeholder) else n.text, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(DateUtils.getRelativeTimeSpanString(n.timeMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                        DateUtils.FORMAT_ABBREV_RELATIVE).toString(), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (n.actions.isNotEmpty()) {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        n.actions.forEach { (label, act) -> Pill(label, selected = false, onClick = act) }
                    }
                }
            }
        }
    }
}

/** How long Clear all can be undone. */
private const val UNDO_MS = 5_000L

/** Brings back what Clear all removed: a full touch target, since it is only there for a moment. */
@Composable
private fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.large
    Row(
        modifier.height(LocalCarDimens.current.touchTarget).clip(shape).background(MaterialTheme.colorScheme.primaryContainer)
            .carClickable(shape, onClick = onClick).padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.notif_undo), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** The bell as a button of its own, where the clock isn't next to it. */
@Composable
internal fun NotificationBell(ui: CarUiState, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    Box(Modifier.size(d.touchTarget).clip(CircleShape).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) { Bell(ui, d.iconSize) }
}

/** The bell with the number of unseen notifications. */
@Composable
internal fun Bell(ui: CarUiState, size: Dp) {
    BadgedBox(badge = {
        if (ui.unseen > 0) Badge { Text(if (ui.unseen > 9) stringResource(R.string.notif_unseen_overflow) else "${ui.unseen}") }
    }) {
        Icon(Icons.Rounded.Notifications, stringResource(R.string.notif_title), tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size))
    }
}
