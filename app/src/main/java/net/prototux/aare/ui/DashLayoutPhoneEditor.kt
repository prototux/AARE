package net.prototux.aare.ui

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.ui.car.DASH_CORNER_MAX
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DASH_CORNER_STEP
import net.prototux.aare.ui.car.DASH_GAP_MAX
import net.prototux.aare.ui.car.DASH_GAP_STEP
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
import net.prototux.aare.ui.car.MINIMIZING_CARDS
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.addEdgeCard
import net.prototux.aare.ui.car.canAddCard
import net.prototux.aare.ui.car.canRemoveLeaf
import net.prototux.aare.ui.car.cardInset
import net.prototux.aare.ui.car.changeCard
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.dashSpacing
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.dividerBounds
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.fits
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.resolveCardCorner
import net.prototux.aare.ui.car.setHideWhenEmpty
import net.prototux.aare.ui.car.setLeafCorner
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

/** A copy's name: "[name] copy" ([format]), then "… copy 2", "… copy 3" while taken. */
internal fun copyLayoutName(name: String, existingNames: Collection<String>, format: (String) -> String): String {
    val taken = existingNames.toSet()
    val base = format(name)
    if (base !in taken) return base
    var n = 2
    while ("$base $n" in taken) n++
    return "$base $n"
}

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

/**
 * One-line summary under a saved layout's name in the phone list: lists active overrides
 * (corners, hidden rail) separated by " · ", or falls back to the card count.
 */
internal fun formatLayoutSummary(
    cornerDp: Int?,
    hideRail: Boolean,
    cardCount: Int,
    cornerLabel: (Int) -> String,
    railHiddenLabel: String,
    cardCountLabel: (Int) -> String,
): String {
    val parts = buildList {
        cornerDp?.let { add(cornerLabel(it)) }
        if (hideRail) add(railHiddenLabel)
    }
    return if (parts.isNotEmpty()) parts.joinToString(" · ") else cardCountLabel(cardCount)
}

/**
 * Whether a scaled phone-canvas tile has enough inner room (after [padDp] on each side) for both
 * an icon and a one-line label; short tiles (such as top-row round pills) show only their icon.
 */
internal fun phoneCanvasTileShowsLabel(
    tileWidthDp: Float,
    tileHeightDp: Float,
    padDp: Float,
): Boolean {
    val innerW = tileWidthDp - padDp * 2f
    val innerH = tileHeightDp - padDp * 2f
    return innerW >= 46f && innerH >= 38f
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
                    onCopy = { layout ->
                        // Everything but the star: its cards, corners, gap, border and rail. Opens on the copy.
                        val entry = store.forHeadUnit(key)
                        val id = nextLayoutId(entry.layouts.map { it.id })
                        val name = copyLayoutName(layout.name, entry.layouts.map { it.name }) { ctx.getString(R.string.dash_layout_copy_name, it) }
                        persist(store.saveLayout(key, layout.copy(id = id, name = name, favorite = false), activate = true))
                        editorTarget = EditorTarget(key, id)
                    },
                    onRename = { layout -> renameTarget = RenameTarget(key, layout.id, layout.name) },
                    onDelete = { layout -> persist(store.deleteLayout(key, layout.id)) },
                    onStar = { layout -> persist(store.setFavorite(key, layout.id, !layout.favorite)) },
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
    onCopy: (NamedDashLayout) -> Unit,
    onRename: (NamedDashLayout) -> Unit,
    onDelete: (NamedDashLayout) -> Unit,
    onStar: (NamedDashLayout) -> Unit,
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
        }

        // Automatic row: radio selects it; tapping the row opens the editor.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(null) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = entry.activeLayoutId == null, onClick = { onSelect(null) })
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

        // Saved named layouts: radio selects; tapping the row opens the editor; ☆ stars; ⋮ holds Rename / Delete.
        entry.layouts.forEach { layout ->
            var menuOpen by remember(layout.id) { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(layout.id) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = entry.activeLayoutId == layout.id, onClick = { onSelect(layout.id) })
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
                IconButton(onClick = { onStar(layout) }) {
                    Icon(
                        if (layout.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        stringResource(if (layout.favorite) R.string.dash_layout_unfavorite else R.string.dash_layout_favorite),
                        tint = if (layout.favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onCopy(layout) }) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.dash_layout_copy), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.dash_layout_more_actions))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_rename)) },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                            onClick = { menuOpen = false; onRename(layout) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dash_layout_delete)) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menuOpen = false; onDelete(layout) },
                        )
                    }
                }
            }
        }
        TextButton(onClick = onNew) {
            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.dash_layout_new))
        }
    }
}

@Composable
private fun layoutSummary(layout: NamedDashLayout): String {
    val ctx = LocalContext.current
    return formatLayoutSummary(
        cornerDp = layout.cornerDp,
        hideRail = layout.hideRail,
        cardCount = layout.root.leaves().size,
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

// ---------------------------------------------------------------- full-width editor dialog

private enum class CardPickerMode { CHANGE, ADD, ADD_COLUMN, ADD_ROW }

internal enum class PhoneEditorTab { CARD, LAYOUT }

/** Where an added card goes beside the selected one: the split's axis, and whether it comes after it. */
internal enum class AddSide(val axis: SplitAxis, val after: Boolean, val label: Int, val icon: ImageVector) {
    LEFT(SplitAxis.HORIZONTAL, after = false, R.string.dash_layout_add_left, Icons.AutoMirrored.Rounded.ArrowBack),
    RIGHT(SplitAxis.HORIZONTAL, after = true, R.string.dash_layout_add_right, Icons.AutoMirrored.Rounded.ArrowForward),
    ABOVE(SplitAxis.VERTICAL, after = false, R.string.dash_layout_add_above, Icons.Rounded.ArrowUpward),
    BELOW(SplitAxis.VERTICAL, after = true, R.string.dash_layout_add_below, Icons.Rounded.ArrowDownward),
}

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
    initialTab: PhoneEditorTab = PhoneEditorTab.CARD,
    modifier: Modifier = Modifier,
) {
    val entry = store.forHeadUnit(key)
    var editingLayoutId by remember(key, initialLayoutId) { mutableStateOf(initialLayoutId) }
    val activeSaved = editingLayoutId?.let { id -> entry.layouts.firstOrNull { it.id == id } }
    val (screenW, screenH) = remember(entry.contentWidthDp, entry.contentHeightDp, key) {
        phoneEditorContentSize(entry)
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

            // 4. Segmented button: Card | Layout.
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

            // 5. Scrollable tab content beneath the pinned canvas.
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tab == PhoneEditorTab.CARD) {
                    val selectedLeaf = validSelectedId?.let { tree.findLeaf(it) }
                    if (selectedLeaf != null) {
                        val canRemove = canRemoveLeaf(tree, selectedLeaf.id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(dashCardIcon(selectedLeaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(cardLabel(selectedLeaf.cardId), style = MaterialTheme.typography.titleSmall)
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

                    SpacingSlider(R.string.dash_layout_gap_title, R.string.dash_layout_gap_hint, activeSaved?.gapDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutGap(key, id, dp) }
                    }

                    SpacingSlider(R.string.dash_layout_border_title, R.string.dash_layout_border_hint, activeSaved?.marginDp) { dp ->
                        editLayoutSetting { s, id -> s.setLayoutMargin(key, id, dp) }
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
                    CardPickerMode.CHANGE -> if (selId != null) applyTree(changeCard(tree, selId, card.id), selectLeaf = selId)
                    CardPickerMode.ADD -> if (selId != null) {
                        val s = side ?: defaultSide
                        if (!canAddCard(tree, selId, card.id, contentW, contentH, gap, axis = s.axis, minSizes = DEFAULT_MIN_SIZES)) {
                            feedbackMessage = tooSmallText
                        } else {
                            val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                            val next = addCard(tree, selId, card.id, axis = s.axis, after = s.after, widthDp = contentW, heightDp = contentH, gutterDp = gap)
                            val addedId = next.leaves().firstOrNull { it.id !in beforeIds }?.id ?: selId
                            applyTree(next, selectLeaf = addedId)
                        }
                    }
                    CardPickerMode.ADD_COLUMN, CardPickerMode.ADD_ROW -> {
                        val axis = if (mode == CardPickerMode.ADD_COLUMN) SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
                        val beforeIds = tree.leaves().mapTo(HashSet()) { it.id }
                        val next = addEdgeCard(tree, card.id, axis)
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
}

// ---------------------------------------------------------------- interactive scaled canvas

/** The space between the preview's frame and its cards. */
private const val CANVAS_MARGIN_DP = 6f

@Composable
private fun PhoneLayoutCanvas(
    tree: DashNode,
    /** The layout's corners ([NamedDashLayout.cornerDp]): each card is drawn with its shape. */
    layoutCornerDp: Int?,
    /** The layout's gap between cards, and its margin, drawn around the cards inside the frame (car dp). */
    gapDp: Float,
    marginDp: Float,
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
        val fit = remember(contentWidthDp, contentHeightDp, marginDp, maxWidth) {
            // The frame's margin comes off the room the cards get.
            fitCanvasScale(contentWidthDp + 2 * marginDp, contentHeightDp + 2 * marginDp, maxWidth.value - 2 * CANVAS_MARGIN_DP, maxCanvasHeightDp = 360f)
        }
        val geometry = remember(tree, contentWidthDp, contentHeightDp, gapDp) {
            layoutGeometry(tree, contentWidthDp, contentHeightDp, gapDp)
        }
        // While a divider is dragged the cards resize with it (the tree itself changes on release).
        val shownGeometry = draggingDivider?.let { div ->
            layoutGeometry(
                moveDivider(tree, div.id, draggingDividerDeltaCarDp, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES, snap = false),
                contentWidthDp, contentHeightDp, gapDp,
            )
        } ?: geometry
        val scale = fit.scale

        // The frame, with a margin inside it so its rounded corners don't cut off the outer cards' outlines.
        Box(
            Modifier
                .size((fit.canvasWidthDp + 2 * CANVAS_MARGIN_DP).dp, (fit.canvasHeightDp + 2 * CANVAS_MARGIN_DP).dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .padding(CANVAS_MARGIN_DP.dp)
                // The layout's margin, at the preview's scale.
                .padding((marginDp * fit.scale).dp),
        ) {
        Box(
            Modifier
                .size((contentWidthDp * fit.scale).dp, (contentHeightDp * fit.scale).dp)
                .onGloballyPositioned { onPlaced(CanvasPlace(it.positionInRoot(), scale)) },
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
                val corner = resolveCardCorner(leaf.cornerDp, layoutCornerDp)
                val inset = cardInset(corner, rect.width, rect.height) * scale
                val pad = maxOf(4.dp, inset)
                val showLabel = phoneCanvasTileShowsLabel(tileW.value, tileH.value, pad.value)

                Surface(
                    shape = phoneCardShape(corner, scale),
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
                        Column(
                            Modifier.fillMaxSize().padding(pad),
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
                                    .padding(top = maxOf(3.dp, inset * 0.6f), end = maxOf(3.dp, inset))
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
                    (scaledLeft + scaledW / 2f - hitW / 2f).coerceIn(0f, (contentWidthDp * fit.scale - hitW).coerceAtLeast(0f))
                } else {
                    scaledLeft
                }
                val hitTop = if (verticalBar) {
                    scaledTop
                } else {
                    (scaledTop + scaledH / 2f - hitH / 2f).coerceIn(0f, (contentHeightDp * fit.scale - hitH).coerceAtLeast(0f))
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = hitLeft.dp, y = hitTop.dp)
                        .size(hitW.dp, hitH.dp)
                        .pointerInput(div.id, scale, tree, contentWidthDp, contentHeightDp, gapDp) {
                            var bounds: DividerBounds? = null
                            var rawDeltaCarDp = 0f
                            detectDragGestures(
                                onDragStart = {
                                    bounds = dividerBounds(
                                        tree, div.id, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES,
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
}

// ---------------------------------------------------------------- card tray (drag a card into the layout)

private data class TrayDrag(val cardId: String, val position: Offset)

/** The canvas's top-left in the root (px) and its scale (canvas dp per car dp). */
internal data class CanvasPlace(val origin: Offset, val scale: Float)

/** A tray card dropped on [targetLeafId] (or tapped, with the selected card): [side] if the drop said, else ask. */
private data class PendingDrop(val cardId: String, val targetLeafId: String, val side: AddSide?)

/** The card under [position] (px in the root) and its nearest side, or null off the canvas. */
@Composable
private fun dropTarget(tree: DashNode, contentW: Float, contentH: Float, gap: Float, place: CanvasPlace, position: Offset): Pair<String, AddSide>? {
    val density = LocalDensity.current.density
    return dropTargetAt(tree, contentW, contentH, place, position, density, gap)
}

internal fun dropTargetAt(tree: DashNode, contentW: Float, contentH: Float, place: CanvasPlace, position: Offset, density: Float, gap: Float = DEFAULT_GUTTER_DP): Pair<String, AddSide>? {
    if (place.scale <= 0f) return null
    val x = (position.x - place.origin.x) / density / place.scale
    val y = (position.y - place.origin.y) / density / place.scale
    val geometry = layoutGeometry(tree, contentW, contentH, gap)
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
    DashCard.VISUALIZER.id -> stringResource(R.string.dash_card_visualizer)
    DashCard.VEHICLE.id -> stringResource(R.string.dash_card_vehicle)
    DashCard.QUEUE.id -> stringResource(R.string.dash_card_queue)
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
 * A layout's gap between cards or its outer margin: the theme's at the far left, then 0 to
 * [DASH_GAP_MAX] dp in steps of [DASH_GAP_STEP]. Saved when the thumb is let go.
 */
@Composable
private fun SpacingSlider(title: Int, hint: Int, dp: Int?, onChange: (Int?) -> Unit) {
    val steps = DASH_GAP_MAX / DASH_GAP_STEP + 1 // positions after the theme's
    fun toPos(v: Int?) = if (v == null) 0f else (v / DASH_GAP_STEP + 1).toFloat()
    fun toDp(pos: Float): Int? = Math.round(pos).let { p -> if (p <= 0) null else (p - 1) * DASH_GAP_STEP }
    var pos by remember(dp) { mutableFloatStateOf(toPos(dp)) }
    val shown = toDp(pos)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                shown?.let { stringResource(R.string.dash_layout_spacing_value, it) }
                    ?: stringResource(R.string.dash_layout_spacing_theme, DEFAULT_GUTTER_DP.toInt()),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val v = toDp(pos); if (v != dp) onChange(v) },
            valueRange = 0f..steps.toFloat(),
            steps = steps - 1,
        )
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
