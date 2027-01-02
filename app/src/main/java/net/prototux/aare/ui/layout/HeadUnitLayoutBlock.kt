package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HeadUnitLayouts
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.offeredStarters
import net.prototux.aare.ui.car.starterDashLayouts

@Composable
internal fun HeadUnitLayoutBlock(
    entry: HeadUnitLayouts,
    connected: Boolean,
    onSelect: (String?) -> Unit,
    onEdit: (String?) -> Unit,
    onNew: () -> Unit,
    onAddStarter: (NamedDashLayout) -> Unit,
    onCopy: (NamedDashLayout) -> Unit,
    onRename: (NamedDashLayout) -> Unit,
    onDelete: (NamedDashLayout) -> Unit,
    onStar: (NamedDashLayout) -> Unit,
    onRemoveHeadUnit: () -> Unit,
    /** Moves a layout up (-1) or down (+1) in the list, which is the car's order too. */
    onMove: (NamedDashLayout, Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        HeadUnitRow(entry.key, connected, onRemoveHeadUnit)
        AutomaticRow(entry.activeLayoutId == null, onSelect, onEdit)
        // Saved named layouts: radio selects; tapping the row opens the editor; ☆ stars; ⋮ holds Move up / Move down / Rename / Delete.
        entry.layouts.forEachIndexed { index, layout ->
            SavedLayoutRow(
                layout = layout,
                selected = entry.activeLayoutId == layout.id,
                first = index == 0,
                last = index == entry.layouts.lastIndex,
                onSelect = { onSelect(layout.id) },
                onEdit = { onEdit(layout.id) },
                onStar = { onStar(layout) },
                onCopy = { onCopy(layout) },
                onRename = { onRename(layout) },
                onDelete = { onDelete(layout) },
                onMove = { by -> onMove(layout, by) },
            )
        }
        AddLayoutRow(entry, onNew, onAddStarter)
    }
}

/** A car's screen: its name and size, whether it is connected, and its remove button. */
@Composable
private fun HeadUnitRow(key: HeadUnitKey, connected: Boolean, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(key.headUnitName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (connected) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(CONNECTED_GREEN))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.dash_layout_hu_connected), style = MaterialTheme.typography.labelMedium, color = CONNECTED_GREEN, maxLines = 1)
                }
            }
            Text(
                stringResource(R.string.dash_layout_hu_size, key.widthDp, key.heightDp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // This screen size and its layouts (a car keeps one per size it connected at).
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.Delete, stringResource(R.string.dash_layout_remove_hu))
        }
    }
}

/** Automatic: the radio selects it; tapping the row opens the editor. */
@Composable
private fun AutomaticRow(selected: Boolean, onSelect: (String?) -> Unit, onEdit: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(null) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = { onSelect(null) })
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.dash_layout_automatic),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.dash_layout_summary_automatic),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One saved layout: selected, opened, starred, copied, and the rest in its menu. */
@Composable
private fun SavedLayoutRow(
    layout: NamedDashLayout,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onStar: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: (by: Int) -> Unit,
) {
    var menuOpen by remember(layout.id) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onEdit).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(
                layout.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                layoutSummary(layout),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Starred: offered by the car's layout switch (all of them while none is).
        IconButton(onClick = onStar) {
            Icon(
                if (layout.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                stringResource(if (layout.favorite) R.string.dash_layout_unfavorite else R.string.dash_layout_favorite),
                tint = if (layout.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.dash_layout_copy), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.dash_layout_more_actions))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!first) DropdownMenuItem(
                    text = { Text(stringResource(R.string.dash_layout_move_up)) },
                    leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) },
                    onClick = { menuOpen = false; onMove(-1) },
                )
                if (!last) DropdownMenuItem(
                    text = { Text(stringResource(R.string.dash_layout_move_down)) },
                    leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) },
                    onClick = { menuOpen = false; onMove(1) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.dash_layout_rename)) },
                    leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                    onClick = { menuOpen = false; onRename() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.dash_layout_delete)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    onClick = { menuOpen = false; onDelete() },
                )
            }
        }
    }
}

/** A new layout, and the ready-made ones this car doesn't have yet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddLayoutRow(entry: HeadUnitLayouts, onNew: () -> Unit, onAddStarter: (NamedDashLayout) -> Unit) {
    val (cw, ch) = phoneEditorContentSize(entry)
    val starters = offeredStarters(starterDashLayouts(stringResource(R.string.dash_layout_starter_commute), stringResource(R.string.dash_layout_starter_music)),
        entry.layouts, cw, ch)
    FlowRow {
        AddLayoutButton(stringResource(R.string.dash_layout_new), onNew)
        starters.forEach { AddLayoutButton(it.name) { onAddStarter(it) } }
    }
}

@Composable
private fun AddLayoutButton(label: String, onClick: () -> Unit) = TextButton(onClick = onClick) {
    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(label)
}

@Composable
private fun layoutSummary(layout: NamedDashLayout): String {
    val ctx = LocalContext.current
    return formatLayoutSummary(
        cornerDp = layout.cornerDp,
        hideRail = layout.hideRail,
        cardCount = layout.root.leaves().sumOf { it.cards.size },
        cornerLabel = { dp ->
            when {
                dp == 0 -> ctx.getString(R.string.dash_layout_corners_square)
                dp >= DASH_CORNER_ROUND -> ctx.getString(R.string.dash_layout_corners_round)
                else -> ctx.getString(R.string.dash_layout_corners_value, dp)
            }
        },
        railHiddenLabel = stringResource(R.string.dash_layout_summary_rail_hidden),
        cardCountLabel = { n ->
            if (n == 1) ctx.getString(R.string.dash_layout_summary_one_card)
            else ctx.getString(R.string.dash_layout_summary_cards, n)
        },
    )
}

/** The "connected now" light on a head unit: green, readable on light and dark backgrounds. */
private val CONNECTED_GREEN = androidx.compose.ui.graphics.Color(0xFF2EA043)
