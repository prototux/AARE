package net.prototux.aare.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.changeCard
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.setLeafArtOpacity
import net.prototux.aare.ui.car.setLeafBarColors
import net.prototux.aare.ui.car.setLeafBorder
import net.prototux.aare.ui.car.setLeafCards
import net.prototux.aare.ui.car.setLeafChannel
import net.prototux.aare.ui.car.setLeafColor
import net.prototux.aare.ui.car.setLeafCorner
import net.prototux.aare.ui.car.setLeafImage
import net.prototux.aare.ui.car.setLeafPad
import net.prototux.aare.ui.car.setLeafShowArt

/** The dialogs the editor opens over itself. */
@Composable
internal fun EditorDialogs(edit: PhoneLayoutEdit, pickImage: (ImagePickTarget) -> Unit) {
    PendingDropDialog(edit)
    EditorCardPicker(edit)
    SharedCardsDialog(edit)
    SelectedCardStyle(edit, pickImage)
}

@Composable
private fun PendingDropDialog(edit: PhoneLayoutEdit) {
    val ui = edit.ui
    val tree = edit.tree
    ui.pendingDrop?.let { drop ->
        val geometry = layoutGeometry(tree, edit.contentW, edit.contentH, edit.gap)
        val rect = geometry.rectOf(drop.targetLeafId)
        val preset = drop.side ?: if (rect == null || rect.width >= rect.height) AddSide.RIGHT else AddSide.BELOW
        val tooSmall = stringResource(R.string.dash_layout_too_small)
        DropSideDialog(
            cardId = drop.cardId,
            targetCardId = tree.findLeaf(drop.targetLeafId)?.cardId,
            preset = preset,
            onSide = { side ->
                ui.pendingDrop = null
                edit.addBeside(drop.targetLeafId, drop.cardId, side, tooSmall)
            },
            onReplace = {
                ui.pendingDrop = null
                edit.applyTree(changeCard(tree, drop.targetLeafId, drop.cardId), selectLeaf = drop.targetLeafId)
            },
            onDismiss = { ui.pendingDrop = null },
        )
    }
}

@Composable
private fun EditorCardPicker(edit: PhoneLayoutEdit) {
    val ui = edit.ui
    val tree = edit.tree
    val tooSmallText = stringResource(R.string.dash_layout_too_small)
    ui.cardPickerMode?.let { mode ->
        val selId = edit.selectedId
        // Where a new card goes, beside the selected one: by default along the selected card's long side.
        val selRect = selId?.let { layoutGeometry(tree, edit.contentW, edit.contentH, edit.gap).rectOf(it) }
        val defaultSide = if (selRect == null || selRect.width >= selRect.height) AddSide.RIGHT else AddSide.BELOW
        val titleRes = when (mode) {
            CardPickerMode.CHANGE -> R.string.dash_layout_pick_card
            CardPickerMode.ADD -> R.string.dash_layout_add
            CardPickerMode.ADD_COLUMN -> R.string.dash_layout_add_column
            CardPickerMode.ADD_ROW -> R.string.dash_layout_add_row
        }
        CardPickerDialog(
            title = stringResource(titleRes),
            initialSide = if (mode == CardPickerMode.ADD) defaultSide else null,
            onPick = { card, side ->
                ui.cardPickerMode = null
                when (mode) {
                    CardPickerMode.CHANGE -> if (selId != null) edit.applyTree(changeCard(tree, selId, card), selectLeaf = selId)
                    CardPickerMode.ADD -> if (selId != null) edit.addBeside(selId, card, side ?: defaultSide, tooSmallText)
                    CardPickerMode.ADD_COLUMN -> edit.addAtEdge(card, SplitAxis.HORIZONTAL, tooSmallText)
                    CardPickerMode.ADD_ROW -> edit.addAtEdge(card, SplitAxis.VERTICAL, tooSmallText)
                }
            },
            onDismiss = { ui.cardPickerMode = null },
        )
    }
}

@Composable
private fun SharedCardsDialog(edit: PhoneLayoutEdit) {
    val ui = edit.ui
    val sharedLeaf = if (ui.slotCardsOpen) edit.selectedId?.let { edit.tree.findLeaf(it) } else null
    if (sharedLeaf != null) {
        SlotCardsDialog(
            leaf = sharedLeaf,
            onChange = { cards, seconds -> edit.applyTree(setLeafCards(edit.tree, sharedLeaf.id, cards, seconds), selectLeaf = sharedLeaf.id) },
            // Closed with one card chosen: the slot isn't shared after all, so its switch goes back off.
            onDismiss = { ui.slotCardsOpen = false; ui.sharing = null },
        )
    }
}

@Composable
private fun SelectedCardStyle(edit: PhoneLayoutEdit, pickImage: (ImagePickTarget) -> Unit) {
    val ui = edit.ui
    val tree = edit.tree
    val activeSaved = edit.activeSaved
    val styleLeaf = if (ui.cardStyleOpen) edit.selectedId?.let { tree.findLeaf(it) } else null
    LaunchedEffect(ui.cardStyleOpen, styleLeaf) {
        if (ui.cardStyleOpen && styleLeaf == null) ui.cardStyleOpen = false
    }
    if (styleLeaf != null) {
        fun restyle(next: DashNode) = edit.applyTree(next, selectLeaf = styleLeaf.id)
        CardStyleDialog(
            leaf = styleLeaf,
            layoutCornerDp = activeSaved?.cornerDp,
            layoutColorArgb = activeSaved?.cardColorArgb,
            layoutImageId = activeSaved?.cardImageId,
            importingImage = ui.importingImage,
            onColorChange = { argb -> restyle(setLeafColor(tree, styleLeaf.id, argb)) },
            onPickImage = { pickImage(ImagePickTarget.Card(styleLeaf.id)) },
            onRemoveImage = { restyle(setLeafImage(tree, styleLeaf.id, null)) },
            onCornerChange = { corner -> restyle(setLeafCorner(tree, styleLeaf.id, corner)) },
            onPadChange = { pad -> restyle(setLeafPad(tree, styleLeaf.id, pad)) },
            onChannelChange = { ch -> restyle(setLeafChannel(tree, styleLeaf.id, ch)) },
            onBarColorsChange = { bars -> restyle(setLeafBarColors(tree, styleLeaf.id, bars)) },
            onShowArtChange = { show -> restyle(setLeafShowArt(tree, styleLeaf.id, show)) },
            onArtOpacityChange = { p -> restyle(setLeafArtOpacity(tree, styleLeaf.id, p)) },
            onBorderChange = { argb, w -> restyle(setLeafBorder(tree, styleLeaf.id, argb, w)) },
            onDismiss = { ui.cardStyleOpen = false },
        )
    }
}
