package net.prototux.aare.ui.layout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import net.prototux.aare.R
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.swapLeaves

@Composable
internal fun PhoneLayoutEditorDialog(
    store: DashLayoutStore,
    key: HeadUnitKey,
    initialLayoutId: String?,
    cardOrder: List<String>,
    mapBig: Boolean,
    formatName: (Int) -> String,
    onStoreChange: (DashLayoutStore) -> Unit,
    onRequestRename: (layoutId: String, currentName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            PhoneLayoutEditorContent(
                store = store,
                key = key,
                initialLayoutId = initialLayoutId,
                cardOrder = cardOrder,
                mapBig = mapBig,
                formatName = formatName,
                onStoreChange = onStoreChange,
                onRequestRename = onRequestRename,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
internal fun PhoneLayoutEditorContent(
    store: DashLayoutStore,
    key: HeadUnitKey,
    initialLayoutId: String?,
    cardOrder: List<String>,
    mapBig: Boolean,
    formatName: (Int) -> String,
    onStoreChange: (DashLayoutStore) -> Unit,
    onRequestRename: (layoutId: String, currentName: String) -> Unit,
    onDismiss: () -> Unit,
    initialTab: PhoneEditorTab = PhoneEditorTab.LAYOUT,
    modifier: Modifier = Modifier,
) {
    val edit = rememberPhoneLayoutEdit(store, key, initialLayoutId, initialTab, cardOrder, mapBig, formatName, onStoreChange)
    val pickImage = rememberPicturePicker(edit)
    val ui = edit.ui

    Box(modifier.fillMaxWidth().onGloballyPositioned { ui.overlayOrigin = it.positionInRoot() }) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Header: title (tap to rename, with small edit icon) + size only, Undo and Done on the right.
            EditorHeader(edit, onRequestRename, onDismiss)

            if (edit.activeSaved == null) {
                Text(
                    stringResource(R.string.dash_layout_automatic_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // 2. Pinned scaled car canvas (stays in view while the selected tab scrolls below).
            EditorCanvas(edit)

            // 3. One short hint (or error) line under the canvas.
            CanvasStatus(ui.feedbackMessage)

            // 4. Segmented button: Layout | Card.
            TabSelector(edit.state)

            // 5. Scrollable tab content beneath the pinned canvas, with a bar when it runs off the bottom.
            val tabScroll = rememberScrollState()
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .scrollbar(tabScroll)
                    .verticalScroll(tabScroll)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (edit.state.tab == PhoneEditorTab.CARD) CardTab(edit) else LayoutTab(edit, pickImage)
            }
        }
        // The tray card being dragged, under the finger.
        DraggedTrayChip(ui)
    }

    EditorDialogs(edit, pickImage)
}

@Composable
private fun EditorCanvas(edit: PhoneLayoutEdit) {
    val ui = edit.ui
    val tree = edit.tree
    val activeSaved = edit.activeSaved
    val contentW = edit.contentW
    val contentH = edit.contentH
    val gap = edit.gap
    PhoneLayoutCanvas(
        tree = tree,
        layoutCornerDp = activeSaved?.cornerDp,
        layoutColorArgb = activeSaved?.cardColorArgb,
        layoutImageId = activeSaved?.cardImageId,
        gapDp = gap,
        marginDp = activeSaved?.marginDp?.toFloat() ?: DEFAULT_GUTTER_DP,
        contentWidthDp = contentW,
        contentHeightDp = contentH,
        selectedLeafId = edit.selectedId,
        dropHint = ui.trayDrag?.let { d -> ui.canvasPlace?.let { dropTarget(tree, contentW, contentH, gap, it, d.position) } },
        onPlaced = { ui.canvasPlace = it },
        onTapLeaf = { leafId ->
            ui.feedbackMessage = null
            edit.state.selectedLeafId = leafId
            edit.state.tab = PhoneEditorTab.CARD
        },
        onDragSwap = { fromId, toId ->
            edit.applyTree(swapLeaves(tree, fromId, toId), selectLeaf = fromId)
        },
        onCommitDivider = { divId, deltaCarDp ->
            val next = moveDivider(
                root = tree,
                dividerId = divId,
                deltaDp = deltaCarDp,
                widthDp = contentW,
                heightDp = contentH,
                gutterDp = gap,
                minSizes = DEFAULT_MIN_SIZES,
                snap = true,
            )
            edit.applyTree(next)
        },
    )
}

@Composable
private fun DraggedTrayChip(ui: PhoneEditorUi) {
    ui.trayDrag?.let { d ->
        val density = LocalDensity.current.density
        val p = d.position - ui.overlayOrigin
        TrayChip(d.cardId, Modifier.offset(x = (p.x / density).dp - 40.dp, y = (p.y / density).dp - 20.dp).zIndex(2f)
            .graphicsLayer { shadowElevation = 16f; alpha = 0.9f })
    }
}
