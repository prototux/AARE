package net.prototux.aare.ui.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.addEdgeCard
import net.prototux.aare.ui.car.canAddCard
import net.prototux.aare.ui.car.contentSizeAt
import net.prototux.aare.ui.car.dashSpacing
import net.prototux.aare.ui.car.defaultDashLayout
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.fits
import net.prototux.aare.ui.car.leaves

/**
 * The layout as the editor shows it right now, and the edits that can be made to it. Made anew with
 * every change of what's shown; every edit goes to [onStoreChange] at once.
 */
internal class PhoneLayoutEdit(
    val state: PhoneEditorState,
    val store: DashLayoutStore,
    val key: HeadUnitKey,
    /** The saved layout being edited; null on Automatic. */
    val activeSaved: NamedDashLayout?,
    val tree: DashNode,
    val selectedId: String?,
    /** The car's screen as the layout gets it, in dp, before the layout's margin. */
    val screenW: Float,
    val screenH: Float,
    /** The room the cards get, and the gap between them. */
    val contentW: Float,
    val contentH: Float,
    val gap: Float,
    private val formatName: (Int) -> String,
    private val onStoreChange: (DashLayoutStore) -> Unit,
) {
    val ui get() = state.ui
    val entry = store.forHeadUnit(key)
    val canUndo: Boolean get() = state.undoStack.canUndo

    fun applyTree(nextTree: DashNode, selectLeaf: String? = selectedId) {
        if (nextTree == tree) return
        ui.feedbackMessage = null
        val commit = commitPhoneEdit(store, key, state.editingLayoutId, nextTree, formatName)
        save(commit.store, commit.layoutId)
        if (selectLeaf != null && nextTree.findLeaf(selectLeaf) != null) {
            state.selectedLeafId = selectLeaf
        }
    }

    /** Updates a layout-level setting; on Automatic, forks a new named layout first. */
    fun editLayoutSetting(update: (DashLayoutStore, String) -> DashLayoutStore) {
        ui.feedbackMessage = null
        if (activeSaved != null) {
            save(update(store, activeSaved.id), activeSaved.id)
        } else {
            val commit = commitPhoneEdit(store, key, null, tree, formatName)
            save(update(commit.store, commit.layoutId), commit.layoutId)
        }
    }

    /** Stores an edit of the layout [layoutId], with its undo step. */
    private fun save(next: DashLayoutStore, layoutId: String) {
        if (next != store) {
            val before = entry.layouts.firstOrNull { it.id == layoutId }
            state.undoStack = state.undoStack.push(PhoneUndoStep(layoutId, before, entry.activeLayoutId))
        }
        state.editingLayoutId = layoutId
        onStoreChange(next)
    }

    fun undo() {
        val (step, rest) = state.undoStack.pop()
        if (step == null) return
        state.undoStack = rest
        ui.feedbackMessage = null
        onStoreChange(undoPhoneEdit(store, key, step))
        // The first edit on Automatic made the layout: without it, the editor is on Automatic again.
        if (step.before == null) state.editingLayoutId = null
    }

    /** Splits [targetId] for a [cardId] on [side] and selects it; says [tooSmall] when the cards wouldn't fit. */
    fun addBeside(targetId: String, cardId: String, side: AddSide, tooSmall: String) {
        if (!canAddCard(tree, targetId, cardId, contentW, contentH, gap, axis = side.axis, minSizes = DEFAULT_MIN_SIZES)) {
            ui.feedbackMessage = tooSmall
        } else {
            val next = addCard(tree, targetId, cardId, axis = side.axis, after = side.after,
                widthDp = contentW, heightDp = contentH, gutterDp = gap)
            applyTree(next, selectLeaf = addedLeafId(next) ?: targetId)
        }
    }

    /** Adds [cardId] as a new column or row of the whole dashboard (see [addEdgeCard]). */
    fun addAtEdge(cardId: String, axis: SplitAxis, tooSmall: String) {
        val next = addEdgeCard(tree, cardId, axis)
        if (!fits(next, contentW, contentH, gap, DEFAULT_MIN_SIZES)) {
            ui.feedbackMessage = tooSmall
        } else {
            applyTree(next, selectLeaf = addedLeafId(next) ?: selectedId)
        }
    }

    private fun addedLeafId(next: DashNode): String? {
        val before = tree.leaves().mapTo(HashSet()) { it.id }
        return next.leaves().firstOrNull { it.id !in before }?.id
    }

    /** Puts the imported picture [imageId] where it was asked for, unless that card is gone by now. */
    fun applyPicture(target: ImagePickTarget, imageId: String) {
        when (target) {
            ImagePickTarget.Layout -> editLayoutSetting { s, layoutId -> s.setLayoutCardImage(key, layoutId, imageId) }
            is ImagePickTarget.Card -> if (tree.findLeaf(target.leafId) != null) {
                applyTree(applyCardPicture(tree, target.leafId, imageId), selectLeaf = target.leafId)
            }
        }
    }
}

/** The editor's state and what [store] and it say is shown now. */
@Composable
internal fun rememberPhoneLayoutEdit(
    store: DashLayoutStore,
    key: HeadUnitKey,
    initialLayoutId: String?,
    initialTab: PhoneEditorTab,
    cardOrder: List<String>,
    mapBig: Boolean,
    formatName: (Int) -> String,
    onStoreChange: (DashLayoutStore) -> Unit,
): PhoneLayoutEdit {
    val entry = store.editorEntry(key)
    val ui = remember { PhoneEditorUi() }
    val state = remember(key, initialLayoutId) { PhoneEditorState(ui, initialLayoutId, initialTab) }
    val activeSaved = state.editingLayoutId?.let { id -> entry.layouts.firstOrNull { it.id == id } }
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
    val selectedId = state.keepSelection(tree)
    return PhoneLayoutEdit(state, store, key, activeSaved, tree, selectedId, screenW, screenH, contentW, contentH, gap, formatName, onStoreChange)
}
