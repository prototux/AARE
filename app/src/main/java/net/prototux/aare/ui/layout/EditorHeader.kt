package net.prototux.aare.ui.layout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.NamedDashLayout

/** The layout's name and the size it is drawn for, with Undo and Done. */
@Composable
internal fun EditorHeader(
    edit: PhoneLayoutEdit,
    onRequestRename: (layoutId: String, currentName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            LayoutName(edit.activeSaved, onRequestRename)
            Text(
                stringResource(R.string.dash_layout_hu_size, edit.screenW.toInt(), edit.screenH.toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { edit.undo() }, enabled = edit.canUndo) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.dash_layout_undo))
        }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
    }
}

/** A saved layout's name, tapped to rename it; "Automatic" for none. */
@Composable
private fun LayoutName(activeSaved: NamedDashLayout?, onRequestRename: (layoutId: String, currentName: String) -> Unit) {
    if (activeSaved != null) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onRequestRename(activeSaved.id, activeSaved.name) }
                .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                activeSaved.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.dash_layout_rename),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    } else {
        Text(
            stringResource(R.string.dash_layout_automatic),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The hint under the canvas, or [error] in its place. */
@Composable
internal fun CanvasStatus(error: String?) {
    Text(
        error ?: stringResource(R.string.dash_layout_canvas_hint_short),
        style = MaterialTheme.typography.bodySmall,
        color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun TabSelector(state: PhoneEditorState) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PhoneEditorTab.entries.forEachIndexed { idx, item ->
            SegmentedButton(
                selected = state.tab == item,
                onClick = { state.tab = item },
                shape = SegmentedButtonDefaults.itemShape(index = idx, count = PhoneEditorTab.entries.size),
                label = {
                    Text(
                        stringResource(
                            if (item == PhoneEditorTab.CARD) R.string.dash_layout_tab_card
                            else R.string.dash_layout_tab_layout,
                        ),
                    )
                },
            )
        }
    }
}
