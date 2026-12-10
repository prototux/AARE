package net.prototux.aare.ui

import net.prototux.aare.ui.car.DASH_CORNER_MAX
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DASH_CORNER_STEP
import net.prototux.aare.ui.car.MINIMIZING_CARDS
import net.prototux.aare.ui.car.cardInset
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.resolveCardCorner
import net.prototux.aare.ui.car.setLeafCorner
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material3.Slider
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.key
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.prototux.aare.R
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.Settings
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashGeometry
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.DividerBounds
import net.prototux.aare.ui.car.DividerId
import net.prototux.aare.ui.car.DividerLayout
import net.prototux.aare.ui.car.DividerOrientation
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HeadUnitLayouts
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.canAddCard
import net.prototux.aare.ui.car.canRemoveLeaf
import net.prototux.aare.ui.car.changeCard
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.dividerBounds
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.setHideWhenEmpty
import net.prototux.aare.ui.car.swapLeaves

// ---------------------------------------------------------------- pure helpers (unit-tested)

private const val FALLBACK_RAIL_DP = 96f
private const val FALLBACK_MARGIN_DP = 24f
private const val MIN_ESTIMATED_CONTENT_DP = 160f

/** Scaled phone canvas dimensions preserving the car dashboard's exact aspect ratio. */
internal data class CanvasFit(
    val scale: Float,
    val canvasWidthDp: Float,
    val canvasHeightDp: Float,
)

/**
 * Dashboard content area in dp for [entry]: uses the car's last measured dashboard size when
 * available, otherwise estimates it from the screen size minus the 96 dp rail and 24 dp margins.
 */
internal fun phoneEditorContentSize(entry: HeadUnitLayouts): Pair<Float, Float> {
    if (entry.contentWidthDp > 0 && entry.contentHeightDp > 0) {
        return entry.contentWidthDp.toFloat() to entry.contentHeightDp.toFloat()
    }
    val w = entry.key.widthDp.toFloat()
    val h = entry.key.heightDp.toFloat()
    return if (h > w) {
        (w - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    } else {
        (w - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    }
}

/** Computes the largest uniform scale fitting `[contentWidthDp] x [contentHeightDp]` into the phone box. */
internal fun fitCanvasScale(
    contentWidthDp: Float,
    contentHeightDp: Float,
    maxCanvasWidthDp: Float,
    maxCanvasHeightDp: Float,
): CanvasFit {
    val cw = contentWidthDp.coerceAtLeast(1f)
    val ch = contentHeightDp.coerceAtLeast(1f)
    val mw = maxCanvasWidthDp.coerceAtLeast(1f)
    val mh = maxCanvasHeightDp.coerceAtLeast(1f)
    val scale = minOf(mw / cw, mh / ch).coerceAtLeast(0.01f)
    return CanvasFit(scale = scale, canvasWidthDp = cw * scale, canvasHeightDp = ch * scale)
}

/** Finds the leaf containing ([xCarDp], [yCarDp]) in car-dp coordinates, or null if outside leaves. */
internal fun leafAtPoint(geometry: DashGeometry, xCarDp: Float, yCarDp: Float): DashNode.Leaf? =
    geometry.leaves.firstOrNull { (_, r) ->
        xCarDp >= r.left && xCarDp <= r.right && yCarDp >= r.top && yCarDp <= r.bottom
    }?.leaf

/** Result of persisting one phone-editor mutation into [DashLayoutStore]. */
internal data class PhoneEditCommit(
    val store: DashLayoutStore,
    val layoutId: String,
    val layoutName: String,
)

/**
 * Commits [newTree] into [store] for [key] and makes it the active layout. When [editingLayoutId] is
 * null (the user started from Automatic), creates a new numbered layout; otherwise updates that one.
 */
internal fun commitPhoneEdit(
    store: DashLayoutStore,
    key: HeadUnitKey,
    editingLayoutId: String?,
    newTree: DashNode,
    defaultNameFormat: (Int) -> String,
): PhoneEditCommit {
    val hu = store.forHeadUnit(key)
    val existing = editingLayoutId?.let { id -> hu.layouts.firstOrNull { it.id == id } }
    return if (existing != null) {
        val updated = existing.copy(root = newTree)
        // The layout being edited goes on the car, so a connected car shows each change live.
        PhoneEditCommit(
            store = store.saveLayout(key, updated, activate = true),
            layoutId = existing.id,
            layoutName = existing.name,
        )
    } else {
        val id = nextLayoutId(hu.layouts.map { it.id })
        val name = nextLayoutName(hu.layouts.map { it.name }, defaultNameFormat)
        val created = NamedDashLayout(id = id, name = name, root = newTree)
        PhoneEditCommit(
            store = store.saveLayout(key, created, activate = true),
            layoutId = id,
            layoutName = name,
        )
    }
}

/** Bounded in-memory undo stack for layout trees while the editor is open. */
internal data class PhoneUndoStack(
    val states: List<DashNode> = emptyList(),
    val maxEntries: Int = 50,
) {
    val canUndo: Boolean get() = states.isNotEmpty()

    fun push(previous: DashNode): PhoneUndoStack {
        val next = (states + previous).let { if (it.size > maxEntries) it.drop(it.size - maxEntries) else it }
        return copy(states = next)
    }

    fun pop(): Pair<DashNode?, PhoneUndoStack> =
        if (states.isEmpty()) null to this else states.last() to copy(states = states.dropLast(1))
}

// ---------------------------------------------------------------- phone settings entry point

private data class EditorTarget(
    val key: HeadUnitKey,
    /** Null when editing from Automatic (first edit forks a new layout and activates it). */
    val layoutId: String?,
)

private data class RenameTarget(
    val key: HeadUnitKey,
    val layoutId: String,
    val currentName: String,
)

/**
 * Phone-app dashboard layout editor section ("Personalize layout"), placed inside the Dashboard
 * settings section next to `DashboardCardsEditor`.
 *
 * Reads and writes [Settings.dashboardLayouts] immediately so edits appear live on a connected car.
 */
@Composable
internal fun DashLayoutPhoneEditor(settings: Settings) {
    val ctx = LocalContext.current
    var store by remember { mutableStateOf(DashLayoutStore.fromJson(settings.dashboardLayouts)) }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }
    var renameTarget by remember { mutableStateOf<RenameTarget?>(null) }

    // Stay in sync when the car connects (remembering a new HU / size) or edits a layout on-screen.
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, prefKey ->
            if (prefKey == "dashboard_layouts") {
                store = DashLayoutStore.fromJson(settings.dashboardLayouts)
            }
        }
        settings.registerListener(listener)
        onDispose { settings.unregisterListener(listener) }
    }

    fun persist(next: DashLayoutStore) {
        store = next
        settings.dashboardLayouts = next.toJson()
    }

    val formatName: (Int) -> String = { n -> ctx.getString(R.string.dash_layout_name, n) }

    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dash_layout_personalize), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.dash_layout_personalize_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        val headUnits = store.knownHeadUnits()
        if (headUnits.isEmpty()) {
            Text(
                stringResource(R.string.dash_layout_phone_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            headUnits.forEachIndexed { idx, key ->
                if (idx > 0) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                }
                HeadUnitLayoutBlock(
                    entry = store.forHeadUnit(key),
                    onSelect = { layoutId -> persist(store.selectLayout(key, layoutId)) },
                    onEdit = { layoutId -> editorTarget = EditorTarget(key, layoutId) },
                    onNew = {
                        val entry = store.forHeadUnit(key)
                        val (cw, ch) = phoneEditorContentSize(entry)
                        val seed = defaultDashLayout(cw, ch, DEFAULT_GUTTER_DP, settings.dashboardCards, mapBig = settings.dashboardMapBig)
                        val id = nextLayoutId(entry.layouts.map { it.id })
                        val name = nextLayoutName(entry.layouts.map { it.name }, formatName)
                        persist(store.saveLayout(key, NamedDashLayout(id, name, seed), activate = true))
                        editorTarget = EditorTarget(key, id)
                    },
                    onRename = { layout -> renameTarget = RenameTarget(key, layout.id, layout.name) },
                    onDelete = { layoutId -> persist(store.deleteLayout(key, layoutId)) },
                )
            }
        }
    }

    editorTarget?.let { target ->
        PhoneLayoutEditorDialog(
            store = store,
            key = target.key,
            initialLayoutId = target.layoutId,
            cardOrder = settings.dashboardCards,
            mapBig = settings.dashboardMapBig,
            formatName = formatName,
            onStoreChange = { persist(it) },
            onRequestRename = { id, name -> renameTarget = RenameTarget(target.key, id, name) },
            onDismiss = { editorTarget = null },
        )
    }

    renameTarget?.let { rt ->
        RenameLayoutDialog(
            initialName = rt.currentName,
            onConfirm = { newName ->
                persist(store.renameLayout(rt.key, rt.layoutId, newName))
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun HeadUnitLayoutBlock(
    entry: HeadUnitLayouts,
    onSelect: (String?) -> Unit,
    onEdit: (String?) -> Unit,
    onNew: () -> Unit,
    onRename: (NamedDashLayout) -> Unit,
    onDelete: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.key.headUnitName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.dash_layout_hu_size, entry.key.widthDp, entry.key.heightDp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onNew) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.dash_layout_new))
            }
        }

        // Automatic row
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(null) }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = entry.activeLayoutId == null, onClick = { onSelect(null) })
            Text(
                stringResource(R.string.dash_layout_automatic),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onEdit(null) }) {
                Icon(Icons.Rounded.Edit, stringResource(R.string.dash_layout_edit))
            }
        }

        // Saved named layouts
        entry.layouts.forEach { layout ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(layout.id) }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = entry.activeLayoutId == layout.id, onClick = { onSelect(layout.id) })
                Text(
                    layout.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onEdit(layout.id) }) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.dash_layout_edit))
                }
                IconButton(onClick = { onRename(layout) }) {
                    Icon(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.dash_layout_rename))
                }
                IconButton(onClick = { onDelete(layout.id) }) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.dash_layout_delete))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- full-width editor dialog

private enum class CardPickerMode { CHANGE, ADD }

/** Where an added card goes beside the selected one: the split's axis, and whether it comes after it. */
internal enum class AddSide(val axis: SplitAxis, val after: Boolean, val label: Int, val icon: ImageVector) {
    LEFT(SplitAxis.HORIZONTAL, after = false, R.string.dash_layout_add_left, Icons.AutoMirrored.Rounded.ArrowBack),
    RIGHT(SplitAxis.HORIZONTAL, after = true, R.string.dash_layout_add_right, Icons.AutoMirrored.Rounded.ArrowForward),
    ABOVE(SplitAxis.VERTICAL, after = false, R.string.dash_layout_add_above, Icons.Rounded.ArrowUpward),
    BELOW(SplitAxis.VERTICAL, after = true, R.string.dash_layout_add_below, Icons.Rounded.ArrowDownward),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneLayoutEditorDialog(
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
    val entry = store.forHeadUnit(key)
    val (contentW, contentH) = remember(entry.contentWidthDp, entry.contentHeightDp, key) {
        phoneEditorContentSize(entry)
    }

    var editingLayoutId by remember(key, initialLayoutId) { mutableStateOf(initialLayoutId) }
    val activeSaved = editingLayoutId?.let { id -> entry.layouts.firstOrNull { it.id == id } }
    val tree: DashNode = activeSaved?.root
        ?: remember(contentW, contentH, cardOrder, mapBig) {
            defaultDashLayout(contentW, contentH, DEFAULT_GUTTER_DP, cardOrder, mapBig = mapBig)
        }

    var selectedLeafId by remember(key, initialLayoutId) { mutableStateOf(tree.leaves().firstOrNull()?.id) }
    var undoStack by remember(key, initialLayoutId) { mutableStateOf(PhoneUndoStack()) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var cardPickerMode by remember { mutableStateOf<CardPickerMode?>(null) }
    // A card dragged up from the tray: which, and where the finger is (px, in the dialog's root).
    var trayDrag by remember { mutableStateOf<TrayDrag?>(null) }
    // Where the canvas is (its top-left in the root, px) and its scale (canvas dp per car dp), for dropping on it.
    var canvasPlace by remember { mutableStateOf<CanvasPlace?>(null) }
    // Where the overlay (that draws the dragged card) starts in the root, px.
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    // A dropped (or tapped) tray card, waiting for Left / Right / Above / Below / Replace.
    var pendingDrop by remember { mutableStateOf<PendingDrop?>(null) }

    // Keep selection valid after external edits or undo.
    val validSelectedId = selectedLeafId?.takeIf { tree.findLeaf(it) != null } ?: tree.leaves().firstOrNull()?.id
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
          Box(Modifier.fillMaxWidth().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header: title, HU size, Undo, Rename, Done
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            activeSaved?.name ?: stringResource(R.string.dash_layout_automatic),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${key.headUnitName} · ${contentW.toInt()} × ${contentH.toInt()} dp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { performUndo() }, enabled = undoStack.canUndo && editingLayoutId != null) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.dash_layout_undo))
                    }
                    if (activeSaved != null) {
                        IconButton(onClick = { onRequestRename(activeSaved.id, activeSaved.name) }) {
                            Icon(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.dash_layout_rename))
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
                }

                if (activeSaved != null) {
                    LayoutCornerSlider(activeSaved.cornerDp) { corner ->
                        onStoreChange(store.setLayoutCorner(key, activeSaved.id, corner))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.dash_layout_hide_rail_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.dash_layout_hide_rail_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(activeSaved.hideRail, onCheckedChange = { onStoreChange(store.setLayoutHideRail(key, activeSaved.id, it)) })
                    }
                }

                if (activeSaved == null) {
                    Text(
                        stringResource(R.string.dash_layout_automatic_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Scaled car canvas
                PhoneLayoutCanvas(
                    tree = tree,
                    layoutCornerDp = activeSaved?.cornerDp,
                    contentWidthDp = contentW,
                    contentHeightDp = contentH,
                    selectedLeafId = validSelectedId,
                    dropHint = trayDrag?.let { d -> canvasPlace?.let { dropTarget(tree, contentW, contentH, it, d.position) } },
                    onPlaced = { canvasPlace = it },
                    onTapLeaf = { leafId ->
                        feedbackMessage = null
                        selectedLeafId = leafId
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
                            gutterDp = DEFAULT_GUTTER_DP,
                            minSizes = DEFAULT_MIN_SIZES,
                            snap = true,
                        )
                        applyTree(next)
                    },
                )

                // Contextual hint / error line
                val statusText = feedbackMessage ?: stringResource(R.string.dash_layout_canvas_hint)
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // The cards to add: drag one up onto the layout, or tap one to add it beside the selected card.
                val density = LocalDensity.current.density
                CardTray(
                    dragging = trayDrag?.cardId,
                    onTap = { card -> validSelectedId?.let { pendingDrop = PendingDrop(card, it, null) } },
                    onDragStart = { card, at -> trayDrag = TrayDrag(card, at) },
                    onDrag = { amount -> trayDrag = trayDrag?.let { it.copy(position = it.position + amount) } },
                    onDragEnd = {
                        val d = trayDrag
                        trayDrag = null
                        val target = d?.let { canvasPlace?.let { place -> dropTargetAt(tree, contentW, contentH, place, d.position, density) } }
                        if (d != null && target != null) pendingDrop = PendingDrop(d.cardId, target.first, target.second)
                    },
                    onDragCancel = { trayDrag = null },
                )

                // Action bar for the selected tile
                val selectedLeaf = validSelectedId?.let { tree.findLeaf(it) }
                if (selectedLeaf != null) {
                    val canRemove = canRemoveLeaf(tree, selectedLeaf.id)
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(dashCardIcon(selectedLeaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(cardLabel(selectedLeaf.cardId), style = MaterialTheme.typography.labelLarge)
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.CHANGE }) {
                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.dash_layout_change))
                        }
                        FilledTonalButton(onClick = { cardPickerMode = CardPickerMode.ADD }) {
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
                            stringResource(if (selectedLeaf.cardId in MINIMIZING_CARDS) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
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
                    // Its own corners instead of the layout's, up to Round (a circle, a pill).
                    CardCornerOptions(selectedLeaf.cornerDp, activeSaved?.cornerDp) { corner ->
                        applyTree(setLeafCorner(tree, selectedLeaf.id, corner), selectLeaf = selectedLeaf.id)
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
        }
    }

    pendingDrop?.let { drop ->
        val geometry = layoutGeometry(tree, contentW, contentH, DEFAULT_GUTTER_DP)
        val rect = geometry.rectOf(drop.targetLeafId)
        val preset = drop.side ?: if (rect == null || rect.width >= rect.height) AddSide.RIGHT else AddSide.BELOW
        val tooSmall = stringResource(R.string.dash_layout_too_small)
        DropSideDialog(
            cardId = drop.cardId,
            targetCardId = tree.findLeaf(drop.targetLeafId)?.cardId,
            preset = preset,
            onSide = { side ->
                pendingDrop = null
                if (!canAddCard(tree, drop.targetLeafId, drop.cardId, contentW, contentH, DEFAULT_GUTTER_DP, axis = side.axis, minSizes = DEFAULT_MIN_SIZES)) {
                    feedbackMessage = tooSmall
                } else {
                    val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                    val next = addCard(tree, drop.targetLeafId, drop.cardId, axis = side.axis, after = side.after,
                        widthDp = contentW, heightDp = contentH, gutterDp = DEFAULT_GUTTER_DP)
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
        val selRect = selId?.let { layoutGeometry(tree, contentW, contentH, DEFAULT_GUTTER_DP).rectOf(it) }
        val defaultSide = if (selRect == null || selRect.width >= selRect.height) AddSide.RIGHT else AddSide.BELOW
        CardPickerDialog(
            title = stringResource(if (mode == CardPickerMode.CHANGE) R.string.dash_layout_pick_card else R.string.dash_layout_add),
            initialSide = if (mode == CardPickerMode.ADD) defaultSide else null,
            onPick = { card, side ->
                cardPickerMode = null
                if (selId == null) return@CardPickerDialog
                when (mode) {
                    CardPickerMode.CHANGE -> applyTree(changeCard(tree, selId, card.id), selectLeaf = selId)
                    CardPickerMode.ADD -> {
                        val s = side ?: defaultSide
                        if (!canAddCard(tree, selId, card.id, contentW, contentH, DEFAULT_GUTTER_DP, axis = s.axis, minSizes = DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                            val next = addCard(tree, selId, card.id, axis = s.axis, after = s.after, widthDp = contentW, heightDp = contentH, gutterDp = DEFAULT_GUTTER_DP)
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                }
            },
            onDismiss = { cardPickerMode = null },
        )
    }
}

// ---------------------------------------------------------------- interactive scaled canvas

@Composable
private fun PhoneLayoutCanvas(
    tree: DashNode,
    /** The layout's corners ([NamedDashLayout.cornerDp]): each card is drawn with its shape. */
    layoutCornerDp: Int?,
    contentWidthDp: Float,
    contentHeightDp: Float,
    selectedLeafId: String?,
    /** A tray card dragged over a card: that card, and the side the new one would go. */
    dropHint: Pair<String, AddSide>?,
    onPlaced: (CanvasPlace) -> Unit,
    onTapLeaf: (String) -> Unit,
    onDragSwap: (fromId: String, toId: String) -> Unit,
    onCommitDivider: (DividerId, Float) -> Unit,
) {
    val density = LocalDensity.current.density
    val onTapLatest by rememberUpdatedState(onTapLeaf)
    val onDragSwapLatest by rememberUpdatedState(onDragSwap)
    val onCommitDividerLatest by rememberUpdatedState(onCommitDivider)

    var draggingDivider by remember { mutableStateOf<DividerLayout?>(null) }
    var draggingDividerDeltaCarDp by remember { mutableFloatStateOf(0f) }

    var draggingLeafId by remember { mutableStateOf<String?>(null) }
    var hoverLeafId by remember { mutableStateOf<String?>(null) }
    // The dragged card follows the finger: where the long-press started in it, and how far it moved since (px).
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragMoved by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val fit = remember(contentWidthDp, contentHeightDp, maxWidth) {
            fitCanvasScale(contentWidthDp, contentHeightDp, maxWidth.value, maxCanvasHeightDp = 360f)
        }
        val geometry = remember(tree, contentWidthDp, contentHeightDp) {
            layoutGeometry(tree, contentWidthDp, contentHeightDp, DEFAULT_GUTTER_DP)
        }
        // While a divider is dragged the cards resize with it (the tree itself changes on release).
        val shownGeometry = draggingDivider?.let { div ->
            layoutGeometry(
                moveDivider(tree, div.id, draggingDividerDeltaCarDp, contentWidthDp, contentHeightDp, DEFAULT_GUTTER_DP, DEFAULT_MIN_SIZES, snap = false),
                contentWidthDp, contentHeightDp, DEFAULT_GUTTER_DP,
            )
        } ?: geometry
        val scale = fit.scale

        Box(
            Modifier
                .size(fit.canvasWidthDp.dp, fit.canvasHeightDp.dp)
                .onGloballyPositioned { onPlaced(CanvasPlace(it.positionInRoot(), scale)) }
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        ) {
            // 1. Card tiles
            shownGeometry.leaves.forEach { leafLayout ->
              key(leafLayout.leaf.id) {
                val leaf = leafLayout.leaf
                val rect = leafLayout.rect
                val isSelected = leaf.id == selectedLeafId
                val isDragging = leaf.id == draggingLeafId

                val isDropTarget = hoverLeafId == leaf.id || dropHint?.first == leaf.id
                val containerColor = when {
                    isDragging -> MaterialTheme.colorScheme.tertiaryContainer
                    isDropTarget -> MaterialTheme.colorScheme.primaryContainer
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                // Every card outlined, so the grid (and where each split runs) is easy to see.
                val border = when {
                    isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                    isDropTarget -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                }

                val tileW = (rect.width * scale).dp
                val tileH = (rect.height * scale).dp
                val showLabel = tileW >= 54.dp && tileH >= 40.dp

                Surface(
                    shape = phoneCardShape(resolveCardCorner(leaf.cornerDp, layoutCornerDp), scale),
                    color = containerColor,
                    border = border,
                    modifier = Modifier
                        .offset(x = (rect.left * scale).dp, y = (rect.top * scale).dp)
                        .size(tileW, tileH)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragMoved.x
                                translationY = dragMoved.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                                alpha = 0.85f
                                shadowElevation = 12f
                            }
                        }
                        .pointerInput(leaf.id, scale, geometry) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    draggingLeafId = leaf.id
                                    hoverLeafId = null
                                    dragStart = startOffset
                                    dragMoved = Offset.Zero
                                },
                                onDragEnd = {
                                    val target = hoverLeafId
                                    draggingLeafId = null
                                    hoverLeafId = null
                                    if (target != null && target != leaf.id) {
                                        onDragSwapLatest(leaf.id, target)
                                    }
                                },
                                onDragCancel = {
                                    draggingLeafId = null
                                    hoverLeafId = null
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    // From the start point and the total movement: the card moves under the finger,
                                    // so the pointer's position inside it stays put.
                                    dragMoved += amount
                                    val carX = rect.left + (dragStart.x + dragMoved.x) / density / scale
                                    val carY = rect.top + (dragStart.y + dragMoved.y) / density / scale
                                    hoverLeafId = leafAtPoint(geometry, carX, carY)?.id?.takeIf { it != leaf.id }
                                },
                            )
                        }
                        .clickable { onTapLatest(leaf.id) },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        // Clear of round corners, as on the car (whose themes' corners need nothing more).
                        val inset = cardInset(resolveCardCorner(leaf.cornerDp, layoutCornerDp), rect.width, rect.height) * scale
                        Column(
                            Modifier.fillMaxSize().padding(maxOf(4.dp, inset)),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                dashCardIcon(leaf.cardId),
                                contentDescription = cardLabel(leaf.cardId),
                                tint = if (isSelected || isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (tileH < 44.dp) 16.dp else 22.dp),
                            )
                            if (showLabel) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    cardLabel(leaf.cardId),
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (leaf.hideWhenEmpty) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = stringResource(if (leaf.cardId in MINIMIZING_CARDS) R.string.dash_layout_shrinks_empty else R.string.dash_layout_hides_empty),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .size(14.dp),
                            )
                        }
                    }
                }
              }
            }

            // 1b. Where a tray card would go: a bar along that side of the card under it.
            dropHint?.let { (leafId, side) ->
                shownGeometry.rectOf(leafId)?.let { r ->
                    val bar = 6f
                    val x = (if (side == AddSide.RIGHT) r.right * scale - bar else r.left * scale)
                    val y = (if (side == AddSide.BELOW) r.bottom * scale - bar else r.top * scale)
                    val w = if (side == AddSide.LEFT || side == AddSide.RIGHT) bar else r.width * scale
                    val h = if (side == AddSide.ABOVE || side == AddSide.BELOW) bar else r.height * scale
                    Box(Modifier.offset(x = x.dp, y = y.dp).size(w.dp, h.dp).zIndex(1f).clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary))
                }
            }

            // 2. Draggable divider handles (expanded touch strip so scaled gutters stay easy to grab)
            val minHitDp = 24f
            geometry.dividers.forEach { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val scaledLeft = div.rect.left * scale
                val scaledTop = div.rect.top * scale
                val scaledW = div.rect.width * scale
                val scaledH = div.rect.height * scale

                val hitW = if (verticalBar) maxOf(scaledW, minHitDp) else scaledW
                val hitH = if (verticalBar) scaledH else maxOf(scaledH, minHitDp)
                val hitLeft = if (verticalBar) {
                    (scaledLeft + scaledW / 2f - hitW / 2f).coerceIn(0f, (fit.canvasWidthDp - hitW).coerceAtLeast(0f))
                } else {
                    scaledLeft
                }
                val hitTop = if (verticalBar) {
                    scaledTop
                } else {
                    (scaledTop + scaledH / 2f - hitH / 2f).coerceIn(0f, (fit.canvasHeightDp - hitH).coerceAtLeast(0f))
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = hitLeft.dp, y = hitTop.dp)
                        .size(hitW.dp, hitH.dp)
                        .pointerInput(div.id, scale, tree, contentWidthDp, contentHeightDp) {
                            var bounds: DividerBounds? = null
                            var rawDeltaCarDp = 0f
                            detectDragGestures(
                                onDragStart = {
                                    bounds = dividerBounds(
                                        tree, div.id, contentWidthDp, contentHeightDp, DEFAULT_GUTTER_DP, DEFAULT_MIN_SIZES,
                                    )
                                    rawDeltaCarDp = 0f
                                    draggingDivider = div
                                    draggingDividerDeltaCarDp = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaPx = if (div.splitAxis == SplitAxis.HORIZONTAL) dragAmount.x else dragAmount.y
                                    rawDeltaCarDp += deltaPx / density / scale
                                    draggingDividerDeltaCarDp = bounds?.clampDelta(rawDeltaCarDp) ?: 0f
                                },
                                onDragEnd = {
                                    val finalRaw = rawDeltaCarDp
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                    if (bounds != null) onCommitDividerLatest(div.id, finalRaw)
                                },
                                onDragCancel = {
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                },
                            )
                        },
                ) {
                    val active = draggingDivider?.id == div.id
                    val pillW = if (verticalBar) 4.dp else minOf(28.dp, (hitW * 0.5f).dp)
                    val pillH = if (verticalBar) minOf(28.dp, (hitH * 0.5f).dp) else 4.dp
                    Box(
                        Modifier
                            .size(pillW, pillH)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                            ),
                    )
                }
            }

            // 3. Live clamped overlay bar while dragging a divider (tree commits on release only)
            draggingDivider?.let { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val shift = draggingDividerDeltaCarDp * scale
                val barX = if (verticalBar) div.rect.left * scale + shift else div.rect.left * scale
                val barY = if (verticalBar) div.rect.top * scale else div.rect.top * scale + shift
                val barW = if (verticalBar) maxOf(div.rect.width * scale, 4f) else div.rect.width * scale
                val barH = if (verticalBar) div.rect.height * scale else maxOf(div.rect.height * scale, 4f)
                Box(
                    Modifier
                        .offset(x = barX.dp, y = barY.dp)
                        .size(barW.dp, barH.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- card tray (drag a card into the layout)

private data class TrayDrag(val cardId: String, val position: Offset)

/** The canvas's top-left in the root (px) and its scale (canvas dp per car dp). */
internal data class CanvasPlace(val origin: Offset, val scale: Float)

/** A tray card dropped on [targetLeafId] (or tapped, with the selected card): [side] if the drop said, else ask. */
private data class PendingDrop(val cardId: String, val targetLeafId: String, val side: AddSide?)

/** The card under [position] (px in the root) and its nearest side, or null off the canvas. */
@Composable
private fun dropTarget(tree: DashNode, contentW: Float, contentH: Float, place: CanvasPlace, position: Offset): Pair<String, AddSide>? {
    val density = LocalDensity.current.density
    return dropTargetAt(tree, contentW, contentH, place, position, density)
}

internal fun dropTargetAt(tree: DashNode, contentW: Float, contentH: Float, place: CanvasPlace, position: Offset, density: Float): Pair<String, AddSide>? {
    if (place.scale <= 0f) return null
    val x = (position.x - place.origin.x) / density / place.scale
    val y = (position.y - place.origin.y) / density / place.scale
    val geometry = layoutGeometry(tree, contentW, contentH, DEFAULT_GUTTER_DP)
    val leaf = leafAtPoint(geometry, x, y) ?: return null
    val r = geometry.rectOf(leaf.id) ?: return null
    return leaf.id to nearestSide(r.width, r.height, x - r.left, y - r.top)
}

/** The side of a [w] x [h] card closest to the point ([x], [y]) inside it, relative to its size. */
internal fun nearestSide(w: Float, h: Float, x: Float, y: Float): AddSide {
    val fx = if (w > 0f) x / w else 0.5f
    val fy = if (h > 0f) y / h else 0.5f
    return listOf(AddSide.LEFT to fx, AddSide.RIGHT to 1f - fx, AddSide.ABOVE to fy, AddSide.BELOW to 1f - fy).minBy { it.second }.first
}

@Composable
private fun CardTray(
    dragging: String?,
    onTap: (String) -> Unit,
    onDragStart: (String, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dash_layout_tray_title), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.dash_layout_tray_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DashCard.entries.forEach { card ->
                var origin by remember { mutableStateOf(Offset.Zero) }
                val onDragStartLatest by rememberUpdatedState(onDragStart)
                val onDragLatest by rememberUpdatedState(onDrag)
                val onDragEndLatest by rememberUpdatedState(onDragEnd)
                val onDragCancelLatest by rememberUpdatedState(onDragCancel)
                TrayChip(
                    card.id,
                    Modifier
                        .onGloballyPositioned { origin = it.positionInRoot() }
                        .alpha(if (dragging == card.id) 0.4f else 1f)
                        .pointerInput(card.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at -> onDragStartLatest(card.id, origin + at) },
                                onDrag = { change, amount -> change.consume(); onDragLatest(amount) },
                                onDragEnd = { onDragEndLatest() },
                                onDragCancel = { onDragCancelLatest() },
                            )
                        }
                        .clickable { onTap(card.id) },
                )
            }
        }
    }
}

@Composable
private fun TrayChip(cardId: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(dashCardIcon(cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(cardLabel(cardId), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Where the dropped card goes: Left / Right / Above / Below the card it landed on ([preset] first), or in its place. */
@Composable
private fun DropSideDialog(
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

// ---------------------------------------------------------------- dialogs & card metadata

@Composable
private fun RenameLayoutDialog(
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
private fun CardPickerDialog(
    title: String,
    /** Adding: the side to start with, and the Left / Right / Above / Below choice is shown. Null: changing a card. */
    initialSide: AddSide?,
    onPick: (DashCard, AddSide?) -> Unit,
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
                DashCard.entries.forEach { card ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(card, side) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(dashCardIcon(card.id), null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(cardLabel(card.id), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}


@Composable
private fun cardLabel(cardId: String): String = when (cardId) {
    DashCard.MAP.id -> stringResource(R.string.dash_card_map)
    DashCard.MEDIA.id -> stringResource(R.string.dash_card_media)
    DashCard.CALENDAR.id -> stringResource(R.string.dash_card_calendar)
    DashCard.NOTIFICATION.id -> stringResource(R.string.dash_card_notification)
    DashCard.WEATHER.id -> stringResource(R.string.dash_card_weather)
    DashCard.HOME.id -> stringResource(R.string.dash_card_home)
    DashCard.CAR.id -> stringResource(R.string.obd_dash_card)
    DashCard.TRIP.id -> stringResource(R.string.dash_card_trip)
    DashCard.CLOCK.id -> stringResource(R.string.dash_card_clock)
    DashCard.PHONE.id -> stringResource(R.string.dash_card_phone)
    DashCard.SPEED.id -> stringResource(R.string.dash_card_speed)
    DashCard.VEHICLE.id -> stringResource(R.string.dash_card_vehicle)
    DashCard.QUEUE.id -> stringResource(R.string.dash_card_queue)
    DashCard.VISUALIZER.id -> stringResource(R.string.dash_card_visualizer)
    else -> cardId
}

/**
 * A layout's corners: the theme's at the far left, then 0 to [DASH_CORNER_MAX] dp in steps of
 * [DASH_CORNER_STEP]. Saved when the thumb is let go.
 */
@Composable
private fun LayoutCornerSlider(cornerDp: Int?, onChange: (Int?) -> Unit) {
    val steps = DASH_CORNER_MAX / DASH_CORNER_STEP + 1 // positions after the theme's
    fun toPos(dp: Int?) = if (dp == null) 0f else (dp / DASH_CORNER_STEP + 1).toFloat()
    fun toDp(pos: Float): Int? = Math.round(pos).let { p -> if (p <= 0) null else (p - 1) * DASH_CORNER_STEP }
    var pos by remember(cornerDp) { mutableFloatStateOf(toPos(cornerDp)) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_corners_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(cornerLabel(toDp(pos), R.string.dash_layout_corners_theme), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != cornerDp) onChange(dp) },
            valueRange = 0f..steps.toFloat(),
            steps = steps - 1,
        )
        Text(stringResource(R.string.dash_layout_corners_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A card's own corners: a switch, and while it's on a slider from 0 to [DASH_CORNER_MAX] dp, then
 * Round. Off: the layout's ([layoutCornerDp]), which is also where the slider starts.
 */
@Composable
private fun CardCornerOptions(cornerDp: Int?, layoutCornerDp: Int?, onChange: (Int?) -> Unit) {
    val roundPos = DASH_CORNER_MAX / DASH_CORNER_STEP + 1
    fun toPos(dp: Int) = if (dp >= DASH_CORNER_ROUND) roundPos.toFloat() else (dp / DASH_CORNER_STEP).toFloat()
    fun toDp(pos: Float): Int = Math.round(pos).let { p -> if (p >= roundPos) DASH_CORNER_ROUND else p * DASH_CORNER_STEP }
    var pos by remember(cornerDp) { mutableFloatStateOf(toPos(cornerDp ?: 0)) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable { onChange(if (cornerDp == null) layoutCornerDp ?: PHONE_CORNER_START else null) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.RoundedCorner, null,
            tint = if (cornerDp != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.dash_layout_card_own_corners), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (cornerDp != null) {
            Text(cornerLabel(toDp(pos), R.string.dash_layout_corners_layout), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
        }
        Switch(checked = cornerDp != null, onCheckedChange = { on -> onChange(if (on) layoutCornerDp ?: PHONE_CORNER_START else null) })
    }
    if (cornerDp != null) {
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != cornerDp) onChange(dp) },
            valueRange = 0f..roundPos.toFloat(),
            steps = roundPos - 1,
        )
    }
}

/** Where a card's own corners start when the layout has none set: about the themes' own. */
private const val PHONE_CORNER_START = 24

/**
 * A card's shape on the phone's canvas, drawn [scale] times the car's size. The car's theme isn't
 * known here, so its corners (null) are drawn as [PHONE_CORNER_START], about every theme's.
 */
private fun phoneCardShape(cornerDp: Int?, scale: Float) = when {
    cornerDp != null && cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(((cornerDp ?: PHONE_CORNER_START) * scale).dp)
}
