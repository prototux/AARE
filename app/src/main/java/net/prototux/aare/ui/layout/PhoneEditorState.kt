package net.prototux.aare.ui.layout

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.leaves

/** The editor's tabs, in the order shown: the layout's own settings first, then the selected card's. */
internal enum class PhoneEditorTab { LAYOUT, CARD }

/** What the card list is open for. */
internal enum class CardPickerMode { CHANGE, ADD, ADD_COLUMN, ADD_ROW }

/** Which target is waiting for the photo picker's result. */
internal sealed interface ImagePickTarget {
    data object Layout : ImagePickTarget
    data class Card(val leafId: String) : ImagePickTarget
}

/** Which dialog is open and what is being dragged: unlike [PhoneEditorState], not tied to one layout. */
internal class PhoneEditorUi {
    /** Why the last edit wasn't made, shown under the canvas. */
    var feedbackMessage by mutableStateOf<String?>(null)
    var cardPickerMode by mutableStateOf<CardPickerMode?>(null)
    var cardStyleOpen by mutableStateOf(false)
    /** The dialog for the cards sharing the selected slot. */
    var slotCardsOpen by mutableStateOf(false)
    /** The slot whose sharing switch is on with no second card yet. */
    var sharing by mutableStateOf<String?>(null)
    var pendingImageTarget by mutableStateOf<ImagePickTarget?>(null)
    var importingImage by mutableStateOf(false)
    /** A card dragged up from the tray: which, and where the finger is (px, in the dialog's root). */
    var trayDrag by mutableStateOf<TrayDrag?>(null)
    /** Where the canvas is (its top-left in the root, px) and its scale (canvas dp per car dp), for dropping on it. */
    var canvasPlace by mutableStateOf<CanvasPlace?>(null)
    /** Where the overlay (that draws the dragged card) starts in the root, px. */
    var overlayOrigin by mutableStateOf(Offset.Zero)
    /** A dropped (or tapped) tray card, waiting for Left / Right / Above / Below / Replace. */
    var pendingDrop by mutableStateOf<PendingDrop?>(null)
}

/** What the editor knows about the layout it has open: which one, the selection, the tab and what can be undone. */
internal class PhoneEditorState(
    val ui: PhoneEditorUi,
    initialLayoutId: String?,
    initialTab: PhoneEditorTab,
) {
    /** Null while on Automatic: the first edit forks a named layout. */
    var editingLayoutId by mutableStateOf(initialLayoutId)
    var selectedLeafId by mutableStateOf<String?>(null)
    var tab by mutableStateOf(initialTab)
    var undoStack by mutableStateOf(PhoneUndoStack())
    private var selectionStarted = false

    /**
     * The selected card of [tree]: its first one when the editor opens, then the user's pick, and none
     * once an external edit or an undo took that one away.
     */
    fun keepSelection(tree: DashNode): String? {
        if (!selectionStarted) {
            selectionStarted = true
            selectedLeafId = tree.leaves().firstOrNull()?.id
        }
        val valid = selectedLeafId?.takeIf { tree.findLeaf(it) != null }
        if (valid != selectedLeafId) selectedLeafId = valid
        return valid
    }
}
