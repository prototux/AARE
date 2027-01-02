package net.prototux.aare.ui.layout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.LocalOwnCards
import net.prototux.aare.ui.car.dashCardIcon

@Composable
internal fun CardTray(
    dragging: String?,
    onTap: (String) -> Unit,
    onDragStart: (String, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_tray_title), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.dash_layout_tray_hint_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            (DashCard.entries.map { it.id } + LocalOwnCards.current.keys).forEach { cardId ->
                var origin by remember { mutableStateOf(Offset.Zero) }
                val onDragStartLatest by rememberUpdatedState(onDragStart)
                val onDragLatest by rememberUpdatedState(onDrag)
                val onDragEndLatest by rememberUpdatedState(onDragEnd)
                val onDragCancelLatest by rememberUpdatedState(onDragCancel)
                TrayChip(
                    cardId,
                    Modifier
                        .onGloballyPositioned { origin = it.positionInRoot() }
                        .alpha(if (dragging == cardId) 0.4f else 1f)
                        .pointerInput(cardId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at -> onDragStartLatest(cardId, origin + at) },
                                onDrag = { change, amount -> change.consume(); onDragLatest(amount) },
                                onDragEnd = { onDragEndLatest() },
                                onDragCancel = { onDragCancelLatest() },
                            )
                        }
                        .clickable { onTap(cardId) },
                )
            }
        }
    }
}

@Composable
internal fun TrayChip(cardId: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(dashCardIcon(cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(cardLabel(cardId), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
