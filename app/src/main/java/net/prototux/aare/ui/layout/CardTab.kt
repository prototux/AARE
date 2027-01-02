package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.CARD_IMAGE_SHADE
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.canRemoveLeaf
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.setHideWhenEmpty
import net.prototux.aare.ui.car.setLeafCards
import net.prototux.aare.ui.car.shrinksWhenEmpty

/** The Card tab: what can be done to the selected card, and the tray of cards to add. */
@Composable
internal fun CardTab(edit: PhoneLayoutEdit) {
    val selectedLeaf = edit.selectedId?.let { edit.tree.findLeaf(it) }
    if (selectedLeaf != null) {
        SelectedCard(edit, selectedLeaf)
    } else {
        Text(
            stringResource(R.string.dash_layout_tap_card_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    HorizontalDivider()

    EditorTray(edit)
}

@Composable
private fun SelectedCard(edit: PhoneLayoutEdit, leaf: DashNode.Leaf) {
    val ui = edit.ui
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(dashCardIcon(leaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(slotLabel(leaf), style = MaterialTheme.typography.titleSmall)
    }
    CardActions(edit, leaf)
    HideWhenEmptyRow(edit, leaf)
    // Several cards in this slot, one at a time. Not the map's: it never shares its slot (see withCards).
    if (leaf.cardId != DashCard.MAP.id) SharedSlotRow(
        on = ui.sharing == leaf.id || leaf.more.isNotEmpty(),
        onToggle = { on ->
            if (on) { ui.sharing = leaf.id; ui.slotCardsOpen = true } else {
                ui.sharing = null
                edit.applyTree(setLeafCards(edit.tree, leaf.id, listOf(leaf.cardId), 0), selectLeaf = leaf.id)
            }
        },
        onChoose = { ui.slotCardsOpen = true },
    )
    CardStyleRow(leaf) { ui.cardStyleOpen = true }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardActions(edit: PhoneLayoutEdit, leaf: DashNode.Leaf) {
    val tree = edit.tree
    val canRemove = canRemoveLeaf(tree, leaf.id)
    val actionPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(onClick = { edit.ui.cardPickerMode = CardPickerMode.CHANGE }, contentPadding = actionPadding) {
            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dash_layout_change))
        }
        FilledTonalButton(onClick = { edit.ui.cardPickerMode = CardPickerMode.ADD }, contentPadding = actionPadding) {
            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dash_layout_add))
        }
        OutlinedButton(
            onClick = {
                val next = removeLeaf(tree, leaf.id)
                edit.applyTree(next, selectLeaf = next.leaves().firstOrNull()?.id)
            },
            enabled = canRemove,
            contentPadding = actionPadding,
        ) {
            Icon(Icons.Rounded.Remove, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dash_layout_remove))
        }
    }
}

@Composable
private fun HideWhenEmptyRow(edit: PhoneLayoutEdit, leaf: DashNode.Leaf) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                edit.applyTree(setHideWhenEmpty(edit.tree, leaf.id, !leaf.hideWhenEmpty), selectLeaf = leaf.id)
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.VisibilityOff,
            null,
            tint = if (leaf.hideWhenEmpty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(if (leaf.shrinksWhenEmpty) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = leaf.hideWhenEmpty,
            onCheckedChange = { checked ->
                edit.applyTree(setHideWhenEmpty(edit.tree, leaf.id, checked), selectLeaf = leaf.id)
            },
        )
    }
}

/** Opens the Card style panel (background colour, opacity, corners, visualizer art), showing the card's own background. */
@Composable
private fun CardStyleRow(leaf: DashNode.Leaf, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Palette,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.dash_layout_card_style),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        val takesColor = cardTakesColor(leaf.cardId)
        val ownBg = leaf.colorArgb?.takeIf { takesColor }
        val ownImg = rememberCardImage(leaf.imageId?.takeIf { takesColor })
        if (ownImg != null || ownBg != null) {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .let { if (ownImg != null) it.paint(BitmapPainter(ownImg), contentScale = ContentScale.Crop) else it }
                    .background(ownBg?.let(::Color) ?: CARD_IMAGE_SHADE)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The cards to add: drag one onto the canvas, or tap it to add it beside the selected one. */
@Composable
private fun EditorTray(edit: PhoneLayoutEdit) {
    val ui = edit.ui
    val tree = edit.tree
    val density = LocalDensity.current.density
    CardTray(
        dragging = ui.trayDrag?.cardId,
        onTap = { card ->
            val targetId = edit.selectedId ?: tree.leaves().firstOrNull()?.id
            if (targetId != null) ui.pendingDrop = PendingDrop(card, targetId, null)
        },
        onDragStart = { card, at -> ui.trayDrag = TrayDrag(card, at) },
        onDrag = { amount -> ui.trayDrag = ui.trayDrag?.let { it.copy(position = it.position + amount) } },
        onDragEnd = {
            val d = ui.trayDrag
            ui.trayDrag = null
            val target = d?.let { ui.canvasPlace?.let { place -> dropTargetAt(tree, edit.contentW, edit.contentH, place, d.position, density, edit.gap) } }
            if (d != null && target != null) ui.pendingDrop = PendingDrop(d.cardId, target.first, target.second)
        },
        onDragCancel = { ui.trayDrag = null },
    )
}
