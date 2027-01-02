package net.prototux.aare.ui.layout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.LocalOwnCards
import net.prototux.aare.ui.car.dashCardIcon

/** Where the dropped card goes: Left / Right / Above / Below the card it landed on ([preset] first), or in its place. */
@Composable
internal fun DropSideDialog(
    cardId: String,
    targetCardId: String?,
    preset: AddSide,
    onSide: (AddSide) -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(dashCardIcon(cardId), null) },
        title = { Text(stringResource(R.string.dash_layout_drop_title, cardLabel(cardId))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                targetCardId?.let {
                    Text(stringResource(R.string.dash_layout_drop_beside, cardLabel(it)), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Above on top, Left and Right side by side, Below at the bottom: like where they'll go.
                @Composable fun SideButton(side: AddSide, modifier: Modifier = Modifier) {
                    val content: @Composable RowScope.() -> Unit = {
                        Icon(side.icon, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(side.label))
                    }
                    if (side == preset) Button(onClick = { onSide(side) }, modifier, content = content)
                    else OutlinedButton(onClick = { onSide(side) }, modifier, content = content)
                }
                SideButton(AddSide.ABOVE, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SideButton(AddSide.LEFT, Modifier.weight(1f))
                    SideButton(AddSide.RIGHT, Modifier.weight(1f))
                }
                SideButton(AddSide.BELOW, Modifier.fillMaxWidth())
                if (targetCardId != null && targetCardId != cardId) {
                    TextButton(onClick = onReplace, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.dash_layout_drop_replace, cardLabel(targetCardId)))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** Which remembered car a layout's copy goes to; [initial] (the layout's own) is picked first. */
@Composable
internal fun CopyLayoutDialog(
    headUnits: List<HeadUnitKey>,
    initial: HeadUnitKey,
    onConfirm: (HeadUnitKey) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_copy_to)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                headUnits.forEach { hu ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { picked = hu }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = picked == hu, onClick = { picked = hu })
                        Column(Modifier.weight(1f)) {
                            Text(hu.headUnitName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(R.string.dash_layout_hu_size, hu.widthDp, hu.heightDp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(picked) }) { Text(stringResource(R.string.dash_layout_copy)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
internal fun RenameLayoutDialog(
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = text.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.dash_layout_rename_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = trimmed.isNotEmpty()) {
                Text(stringResource(R.string.common_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
internal fun CardPickerDialog(
    title: String,
    /** Adding: the side to start with, and the Left / Right / Above / Below choice is shown. Null: changing a card. */
    initialSide: AddSide?,
    onPick: (String, AddSide?) -> Unit,
    onDismiss: () -> Unit,
) {
    var side by remember { mutableStateOf(initialSide) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (side != null) {
                    Text(stringResource(R.string.dash_layout_add_where), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AddSide.entries.forEach { s ->
                            FilterChip(
                                selected = side == s,
                                onClick = { side = s },
                                label = { Text(stringResource(s.label)) },
                                leadingIcon = { Icon(s.icon, null, modifier = Modifier.size(18.dp)) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                }
                (DashCard.entries.map { it.id } + LocalOwnCards.current.keys).forEach { cardId ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(cardId, side) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(dashCardIcon(cardId), null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(cardLabel(cardId), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** What a delete confirmation is for: layout [layoutId] named [name], or (layoutId null) all of [key], named [name] after its car. */
internal data class RemoveTarget(
    val key: HeadUnitKey,
    val layoutId: String?,
    val name: String,
)

/** Asked before a layout, or a car's screen size with its layouts, is deleted. */
@Composable
internal fun RemoveLayoutDialog(target: RemoveTarget, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (target.layoutId != null) stringResource(R.string.dash_layout_delete_title, target.name)
                else stringResource(R.string.dash_layout_remove_hu_title, target.name, target.key.widthDp, target.key.heightDp),
            )
        },
        text = {
            Text(stringResource(if (target.layoutId != null) R.string.dash_layout_delete_body else R.string.dash_layout_remove_hu_body))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.dash_layout_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
