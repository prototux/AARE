package net.prototux.aare.ui.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.LocalOwnCards
import net.prototux.aare.ui.car.rotateOptions

/** The switch for several cards in the selected slot and, while it's on, the button to choose them. */
@Composable
internal fun SharedSlotRow(on: Boolean, onToggle: (Boolean) -> Unit, onChoose: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).toggleable(value = on, role = Role.Switch, onValueChange = onToggle).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.ViewCarousel, null,
                tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dash_layout_shared_title), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.dash_layout_shared_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = on, onCheckedChange = null)
        }
        if (on) FilledTonalButton(onClick = onChoose, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.dash_layout_shared_choose))
        }
    }
}

/**
 * The cards sharing a slot: those in it first, in the order they take turns, then the others; and
 * how often they change by themselves. Every change is saved at once, like the editor's others.
 */
@Composable
internal fun SlotCardsDialog(leaf: DashNode.Leaf, onChange: (List<String>, Int) -> Unit, onDismiss: () -> Unit) {
    val chosen = leaf.cards
    val all = DashCard.entries.map { it.id } + LocalOwnCards.current.keys
    fun moved(from: Int, to: Int) = chosen.toMutableList().apply { add(to, removeAt(from)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_shared_title)) },
        text = {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).padding(end = 8.dp)) {
                if (chosen.size > 1) {
                    Text(stringResource(R.string.dash_rotate_title), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rotateOptions(leaf.rotateSeconds).forEach { (value, label) ->
                            FilterChip(selected = value.toInt() == leaf.rotateSeconds, onClick = { onChange(chosen, value.toInt()) }, label = { Text(label) })
                        }
                    }
                    // Else a slot with, say, a calendar without events and an empty queue seems not to change.
                    Text(stringResource(R.string.dash_layout_shared_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                // The map never shares its slot.
                (chosen + all.filter { it !in chosen && it != DashCard.MAP.id }).forEach { id ->
                    val i = chosen.indexOf(id)
                    // The last one stays: a slot has to have a card.
                    val canToggle = i < 0 || chosen.size > 1
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                                .toggleable(value = i >= 0, enabled = canToggle, role = Role.Checkbox) { on -> onChange(if (on) chosen + id else chosen - id, leaf.rotateSeconds) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = i >= 0, onCheckedChange = null, enabled = canToggle)
                            Spacer(Modifier.width(10.dp))
                            Text(cardLabel(id), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (i >= 0 && chosen.size > 1) {
                            IconButton(onClick = { onChange(moved(i, i - 1), leaf.rotateSeconds) }, enabled = i > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up))
                            }
                            IconButton(onClick = { onChange(moved(i, i + 1), leaf.rotateSeconds) }, enabled = i < chosen.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) } },
    )
}
