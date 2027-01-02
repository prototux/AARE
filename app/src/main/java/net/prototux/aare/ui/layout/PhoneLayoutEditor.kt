package net.prototux.aare.ui.layout

import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.ui.car.CARD_IMAGE_SHADE
import net.prototux.aare.ui.car.CardImages
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.addEdgeCard
import net.prototux.aare.ui.car.canAddCard
import net.prototux.aare.ui.car.canRemoveLeaf
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.changeCard
import net.prototux.aare.ui.car.contentSizeAt
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.dashSpacing
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.fits
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.setHideWhenEmpty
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
import net.prototux.aare.ui.car.shrinksWhenEmpty
import net.prototux.aare.ui.car.swapLeaves

private enum class CardPickerMode { CHANGE, ADD, ADD_COLUMN, ADD_ROW }

/** Which target is waiting for the photo picker's result. */
private sealed interface ImagePickTarget {
    data object Layout : ImagePickTarget
    data class Card(val leafId: String) : ImagePickTarget
}

/** The editor's tabs, in the order shown: the layout's own settings first, then the selected card's. */
internal enum class PhoneEditorTab { LAYOUT, CARD }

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

@OptIn(ExperimentalLayoutApi::class)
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
    val entry = store.forHeadUnit(key)
    var editingLayoutId by remember(key, initialLayoutId) { mutableStateOf(initialLayoutId) }
    val activeSaved = editingLayoutId?.let { id -> entry.layouts.firstOrNull { it.id == id } }
    // The car draws a layout with a density of its own at that density: the area it gets, in dp, scales.
    val (screenW, screenH) = remember(entry.contentWidthDp, entry.contentHeightDp, key, entry.carDensityDpi, activeSaved?.densityDpi) {
        val (w, h) = phoneEditorContentSize(entry)
        contentSizeAt(w, h, entry.carDensityDpi, activeSaved?.densityDpi)
    }
    // The layout's own gap and margin (see dashSpacing): the cards get the room inside the margin.
    val spacing = dashSpacing(activeSaved?.gapDp, activeSaved?.marginDp, DEFAULT_GUTTER_DP)
    val gap = spacing.gapDp
    val contentW = spacing.width(screenW)
    val contentH = spacing.height(screenH)
    val tree: DashNode = activeSaved?.root
        ?: remember(contentW, contentH, cardOrder, mapBig) {
            defaultDashLayout(contentW, contentH, gap, cardOrder, mapBig = mapBig)
        }

    var selectedLeafId by remember(key, initialLayoutId) { mutableStateOf(tree.leaves().firstOrNull()?.id) }
    var tab by remember(key, initialLayoutId) { mutableStateOf(initialTab) }
    var undoStack by remember(key, initialLayoutId) { mutableStateOf(PhoneUndoStack()) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var cardPickerMode by remember { mutableStateOf<CardPickerMode?>(null) }
    var cardStyleOpen by remember { mutableStateOf(false) }
    // The dialog for the cards sharing the selected slot, and the slot whose switch is on with no second card yet.
    var slotCardsOpen by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<String?>(null) }
    var pendingImageTarget by remember { mutableStateOf<ImagePickTarget?>(null) }
    var importingImage by remember { mutableStateOf(false) }
    // A card dragged up from the tray: which, and where the finger is (px, in the dialog's root).
    var trayDrag by remember { mutableStateOf<TrayDrag?>(null) }
    // Where the canvas is (its top-left in the root, px) and its scale (canvas dp per car dp), for dropping on it.
    var canvasPlace by remember { mutableStateOf<CanvasPlace?>(null) }
    // Where the overlay (that draws the dragged card) starts in the root, px.
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    // A dropped (or tapped) tray card, waiting for Left / Right / Above / Below / Replace.
    var pendingDrop by remember { mutableStateOf<PendingDrop?>(null) }

    // Keep selection valid after external edits or undo.
    val validSelectedId = selectedLeafId?.takeIf { tree.findLeaf(it) != null }
    if (validSelectedId != selectedLeafId) selectedLeafId = validSelectedId

    fun applyTree(nextTree: DashNode, selectLeaf: String? = validSelectedId) {
        if (nextTree == tree) return
        feedbackMessage = null
        undoStack = undoStack.push(tree)
        val commit = commitPhoneEdit(store, key, editingLayoutId, nextTree, formatName)
        editingLayoutId = commit.layoutId
        onStoreChange(commit.store)
        if (selectLeaf != null && nextTree.findLeaf(selectLeaf) != null) {
            selectedLeafId = selectLeaf
        }
    }

    /** Updates a layout-level setting; on Automatic, forks a new named layout first. */
    fun editLayoutSetting(update: (DashLayoutStore, String) -> DashLayoutStore) {
        feedbackMessage = null
        val (baseStore, layoutId) = if (activeSaved != null) {
            store to activeSaved.id
        } else {
            val commit = commitPhoneEdit(store, key, null, tree, formatName)
            editingLayoutId = commit.layoutId
            commit.store to commit.layoutId
        }
        onStoreChange(update(baseStore, layoutId))
    }

    fun performUndo() {
        val (prev, nextStack) = undoStack.pop()
        if (prev == null) return
        undoStack = nextStack
        feedbackMessage = null
        val id = editingLayoutId ?: return
        val existing = entry.layouts.firstOrNull { it.id == id } ?: return
        val activate = entry.activeLayoutId == id
        onStoreChange(store.saveLayout(key, existing.copy(root = prev), activate = activate))
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val applyImportedImage by rememberUpdatedState<(ImagePickTarget, String) -> Unit> { target, id ->
        when (target) {
            ImagePickTarget.Layout -> editLayoutSetting { s, layoutId -> s.setLayoutCardImage(key, layoutId, id) }
            is ImagePickTarget.Card -> if (tree.findLeaf(target.leafId) != null) {
                applyTree(applyCardPicture(tree, target.leafId, id), selectLeaf = target.leafId)
            }
        }
    }
    // Photo picker (no storage permission needed); guard registry owner so JVM preview/mockup hosts stay safe.
    val launcher = if (LocalActivityResultRegistryOwner.current != null) {
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = pendingImageTarget
            pendingImageTarget = null
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            val appCtx = ctx.applicationContext
            val failedMsg = ctx.getString(R.string.dash_layout_picture_import_failed)
            importingImage = true
            scope.launch {
                val id = try {
                    withContext(Dispatchers.IO) { CardImages.import(appCtx, uri) }
                } finally {
                    importingImage = false
                }
                if (id != null) applyImportedImage(target, id)
                else Toast.makeText(appCtx, failedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    } else null
    fun pickImage(target: ImagePickTarget) {
        if (importingImage || launcher == null) return
        pendingImageTarget = target
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Box(modifier.fillMaxWidth().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Header: title (tap to rename, with small edit icon) + size only, Undo and Done on the right.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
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
                    Text(
                        stringResource(R.string.dash_layout_hu_size, screenW.toInt(), screenH.toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { performUndo() }, enabled = undoStack.canUndo && editingLayoutId != null) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.dash_layout_undo))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
            }

            if (activeSaved == null) {
                Text(
                    stringResource(R.string.dash_layout_automatic_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // 2. Pinned scaled car canvas (stays in view while the selected tab scrolls below).
            PhoneLayoutCanvas(
                tree = tree,
                layoutCornerDp = activeSaved?.cornerDp,
                layoutColorArgb = activeSaved?.cardColorArgb,
                layoutImageId = activeSaved?.cardImageId,
                gapDp = gap,
                marginDp = activeSaved?.marginDp?.toFloat() ?: DEFAULT_GUTTER_DP,
                contentWidthDp = contentW,
                contentHeightDp = contentH,
                selectedLeafId = validSelectedId,
                dropHint = trayDrag?.let { d -> canvasPlace?.let { dropTarget(tree, contentW, contentH, gap, it, d.position) } },
                onPlaced = { canvasPlace = it },
                onTapLeaf = { leafId ->
                    feedbackMessage = null
                    selectedLeafId = leafId
                    tab = PhoneEditorTab.CARD
                },
                onDragSwap = { fromId, toId ->
                    applyTree(swapLeaves(tree, fromId, toId), selectLeaf = fromId)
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
                    applyTree(next)
                },
            )

            // 3. One short hint (or error) line under the canvas.
            val statusText = feedbackMessage ?: stringResource(R.string.dash_layout_canvas_hint_short)
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (feedbackMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 4. Segmented button: Layout | Card.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                PhoneEditorTab.entries.forEachIndexed { idx, item ->
                    SegmentedButton(
                        selected = tab == item,
                        onClick = { tab = item },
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
                if (tab == PhoneEditorTab.CARD) {
                    val selectedLeaf = validSelectedId?.let { tree.findLeaf(it) }
                    if (selectedLeaf != null) {
                        val canRemove = canRemoveLeaf(tree, selectedLeaf.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(dashCardIcon(selectedLeaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(slotLabel(selectedLeaf), style = MaterialTheme.typography.titleSmall)
                        }
                        val actionPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.CHANGE }, contentPadding = actionPadding) {
                                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_change))
                            }
                            FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.ADD }, contentPadding = actionPadding) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_add))
                            }
                            OutlinedButton(
                                onClick = {
                                    val next = removeLeaf(tree, selectedLeaf.id)
                                    applyTree(next, selectLeaf = next.leaves().firstOrNull()?.id)
                                },
                                enabled = canRemove,
                                contentPadding = actionPadding,
                            ) {
                                Icon(Icons.Rounded.Remove, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.dash_layout_remove))
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    applyTree(setHideWhenEmpty(tree, selectedLeaf.id, !selectedLeaf.hideWhenEmpty), selectLeaf = selectedLeaf.id)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                null,
                                tint = if (selectedLeaf.hideWhenEmpty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(if (selectedLeaf.shrinksWhenEmpty) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = selectedLeaf.hideWhenEmpty,
                                onCheckedChange = { checked ->
                                    applyTree(setHideWhenEmpty(tree, selectedLeaf.id, checked), selectLeaf = selectedLeaf.id)
                                },
                            )
                        }
                        // Several cards in this slot, one at a time. Not the map's: it never shares its slot (see withCards).
                        if (selectedLeaf.cardId != DashCard.MAP.id) SharedSlotRow(
                            on = sharing == selectedLeaf.id || selectedLeaf.more.isNotEmpty(),
                            onToggle = { on ->
                                if (on) { sharing = selectedLeaf.id; slotCardsOpen = true } else {
                                    sharing = null
                                    applyTree(setLeafCards(tree, selectedLeaf.id, listOf(selectedLeaf.cardId), 0), selectLeaf = selectedLeaf.id)
                                }
                            },
                            onChoose = { slotCardsOpen = true },
                        )
                        // Background colour, opacity, corners and visualizer art live in the Card style panel.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { cardStyleOpen = true }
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
                            val takesColor = cardTakesColor(selectedLeaf.cardId)
                            val ownBg = selectedLeaf.colorArgb?.takeIf { takesColor }
                            val ownImg = rememberCardImage(selectedLeaf.imageId?.takeIf { takesColor })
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
                    } else {
                        Text(
                            stringResource(R.string.dash_layout_tap_card_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider()

                    // The cards to add: one horizontally scrolling row of compact chips (drag onto canvas, or tap to add beside selected).
                    val density = LocalDensity.current.density
                    CardTray(
                        dragging = trayDrag?.cardId,
                        onTap = { card ->
                            val targetId = validSelectedId ?: tree.leaves().firstOrNull()?.id
                            if (targetId != null) pendingDrop = PendingDrop(card, targetId, null)
                        },
                        onDragStart = { card, at -> trayDrag = TrayDrag(card, at) },
                        onDrag = { amount -> trayDrag = trayDrag?.let { it.copy(position = it.position + amount) } },
                        onDragEnd = {
                            val d = trayDrag
                            trayDrag = null
                            val target = d?.let { canvasPlace?.let { place -> dropTargetAt(tree, contentW, contentH, place, d.position, density, gap) } }
                            if (d != null && target != null) pendingDrop = PendingDrop(d.cardId, target.first, target.second)
                        },
                        onDragCancel = { trayDrag = null },
                    )
                } else {
                    // Layout tab: quick switch star, layout corners, gap, border, hide rail, add column/row.
                    val starred = activeSaved?.favorite == true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editLayoutSetting { s, id -> s.setFavorite(key, id, !starred) } }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            null,
                            tint = if (starred) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.dash_layout_quick_switch_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = starred,
                            onCheckedChange = { checked -> editLayoutSetting { s, id -> s.setFavorite(key, id, checked) } },
                        )
                    }

                    LayoutCornerSlider(activeSaved?.cornerDp) { corner ->
                        editLayoutSetting { s, id -> s.setLayoutCorner(key, id, corner) }
                    }

                    val layoutHasImage = activeSaved?.cardImageId != null
                    CardColorPicker(
                        title = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_title else R.string.dash_layout_card_bg_title),
                        opacityTitle = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_strength else R.string.dash_layout_bg_opacity),
                        colorArgb = activeSaved?.cardColorArgb,
                        defaultLabel = stringResource(R.string.dash_layout_bg_theme),
                        onChange = { argb -> editLayoutSetting { s, id -> s.setLayoutCardColor(key, id, argb) } },
                        imageId = activeSaved?.cardImageId,
                        inheritedPictureLabel = null,
                        importingImage = importingImage,
                        onPickImage = { pickImage(ImagePickTarget.Layout) },
                        onRemoveImage = { editLayoutSetting { s, id -> s.setLayoutCardImage(key, id, null) } },
                    )

                    SpacingSlider(R.string.dash_layout_gap_title, R.string.dash_layout_gap_hint, activeSaved?.gapDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutGap(key, id, dp) }
                    }

                    SpacingSlider(R.string.dash_layout_border_title, R.string.dash_layout_border_hint, activeSaved?.marginDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutMargin(key, id, dp) }
                    }

                    DensitySlider(activeSaved?.densityDpi, entry.carDensityDpi) { dpi ->
                        editLayoutSetting { s, id -> s.setLayoutDensity(key, id, dpi) }
                    }

                    val hideRail = activeSaved?.hideRail == true
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, !hideRail) } }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.dash_layout_hide_rail_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.dash_layout_hide_rail_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = hideRail,
                            onCheckedChange = { checked -> editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, checked) } },
                        )
                    }

                    HorizontalDivider()

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { cardPickerMode = CardPickerMode.ADD_COLUMN },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.ViewColumn, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_layout_add_column), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = { cardPickerMode = CardPickerMode.ADD_ROW },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.TableRows, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_layout_add_row), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        // The tray card being dragged, under the finger.
        trayDrag?.let { d ->
            val density = LocalDensity.current.density
            val p = d.position - overlayOrigin
            TrayChip(d.cardId, Modifier.offset(x = (p.x / density).dp - 40.dp, y = (p.y / density).dp - 20.dp).zIndex(2f)
                .graphicsLayer { shadowElevation = 16f; alpha = 0.9f })
        }
    }

    pendingDrop?.let { drop ->
        val geometry = layoutGeometry(tree, contentW, contentH, gap)
        val rect = geometry.rectOf(drop.targetLeafId)
        val preset = drop.side ?: if (rect == null || rect.width >= rect.height) AddSide.RIGHT else AddSide.BELOW
        val tooSmall = stringResource(R.string.dash_layout_too_small)
        DropSideDialog(
            cardId = drop.cardId,
            targetCardId = tree.findLeaf(drop.targetLeafId)?.cardId,
            preset = preset,
            onSide = { side ->
                pendingDrop = null
                if (!canAddCard(tree, drop.targetLeafId, drop.cardId, contentW, contentH, gap, axis = side.axis, minSizes = DEFAULT_MIN_SIZES)) {
                    feedbackMessage = tooSmall
                } else {
                    val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                    val next = addCard(tree, drop.targetLeafId, drop.cardId, axis = side.axis, after = side.after,
                        widthDp = contentW, heightDp = contentH, gutterDp = gap)
                    applyTree(next, selectLeaf = next.leaves().firstOrNull { it.id !in beforeIds }?.id)
                }
            },
            onReplace = {
                pendingDrop = null
                applyTree(changeCard(tree, drop.targetLeafId, drop.cardId), selectLeaf = drop.targetLeafId)
            },
            onDismiss = { pendingDrop = null },
        )
    }

    val tooSmallText = stringResource(R.string.dash_layout_too_small)
    cardPickerMode?.let { mode ->
        val selId = validSelectedId
        // Where a new card goes, beside the selected one: by default along the selected card's long side.
        val selRect = selId?.let { layoutGeometry(tree, contentW, contentH, gap).rectOf(it) }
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
                cardPickerMode = null
                when (mode) {
                    CardPickerMode.CHANGE -> if (selId != null) applyTree(changeCard(tree, selId, card), selectLeaf = selId)
                    CardPickerMode.ADD -> if (selId != null) {
                        val s = side ?: defaultSide
                        if (!canAddCard(tree, selId, card, contentW, contentH, gap, axis = s.axis, minSizes = DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                            val next = addCard(tree, selId, card, axis = s.axis, after = s.after, widthDp = contentW, heightDp = contentH, gutterDp = gap)
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                    CardPickerMode.ADD_COLUMN, CardPickerMode.ADD_ROW -> {
                        val axis = if (mode == CardPickerMode.ADD_COLUMN) SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
                        val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                        val next = addEdgeCard(tree, card, axis)
                        if (!fits(next, contentW, contentH, gap, DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                }
            },
            onDismiss = { cardPickerMode = null },
        )
    }

    val sharedLeaf = if (slotCardsOpen) validSelectedId?.let { tree.findLeaf(it) } else null
    if (sharedLeaf != null) {
        SlotCardsDialog(
            leaf = sharedLeaf,
            onChange = { cards, seconds -> applyTree(setLeafCards(tree, sharedLeaf.id, cards, seconds), selectLeaf = sharedLeaf.id) },
            // Closed with one card chosen: the slot isn't shared after all, so its switch goes back off.
            onDismiss = { slotCardsOpen = false; sharing = null },
        )
    }

    val styleLeaf = if (cardStyleOpen) validSelectedId?.let { tree.findLeaf(it) } else null
    LaunchedEffect(cardStyleOpen, styleLeaf) {
        if (cardStyleOpen && styleLeaf == null) cardStyleOpen = false
    }
    if (styleLeaf != null) {
        CardStyleDialog(
            leaf = styleLeaf,
            layoutCornerDp = activeSaved?.cornerDp,
            layoutColorArgb = activeSaved?.cardColorArgb,
            layoutImageId = activeSaved?.cardImageId,
            importingImage = importingImage,
            onColorChange = { argb -> applyTree(setLeafColor(tree, styleLeaf.id, argb), selectLeaf = styleLeaf.id) },
            onPickImage = { pickImage(ImagePickTarget.Card(styleLeaf.id)) },
            onRemoveImage = { applyTree(setLeafImage(tree, styleLeaf.id, null), selectLeaf = styleLeaf.id) },
            onCornerChange = { corner -> applyTree(setLeafCorner(tree, styleLeaf.id, corner), selectLeaf = styleLeaf.id) },
            onPadChange = { pad -> applyTree(setLeafPad(tree, styleLeaf.id, pad), selectLeaf = styleLeaf.id) },
            onChannelChange = { ch -> applyTree(setLeafChannel(tree, styleLeaf.id, ch), selectLeaf = styleLeaf.id) },
            onBarColorsChange = { bars -> applyTree(setLeafBarColors(tree, styleLeaf.id, bars), selectLeaf = styleLeaf.id) },
            onShowArtChange = { show -> applyTree(setLeafShowArt(tree, styleLeaf.id, show), selectLeaf = styleLeaf.id) },
            onArtOpacityChange = { p -> applyTree(setLeafArtOpacity(tree, styleLeaf.id, p), selectLeaf = styleLeaf.id) },
            onBorderChange = { argb, w -> applyTree(setLeafBorder(tree, styleLeaf.id, argb, w), selectLeaf = styleLeaf.id) },
            onDismiss = { cardStyleOpen = false },
        )
    }
}
