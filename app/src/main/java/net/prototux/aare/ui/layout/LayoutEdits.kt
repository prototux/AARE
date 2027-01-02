package net.prototux.aare.ui.layout

import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import net.prototux.aare.ui.car.opacityOf
import net.prototux.aare.ui.car.setLeafColor
import net.prototux.aare.ui.car.setLeafImage
import net.prototux.aare.ui.car.validCardImageId
import net.prototux.aare.ui.car.withOpacity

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

/** One edit to take back: how the layout [layoutId] was before it, null if the edit made it, and which one the car showed. */
internal data class PhoneUndoStep(val layoutId: String, val before: NamedDashLayout?, val activeBefore: String?)

/**
 * Takes [step] back in [store]. The rest stays as it is now: the layout's name (the editor doesn't change it)
 * and a layout put on the car meanwhile. Nothing happens if the layout is gone.
 */
internal fun undoPhoneEdit(store: DashLayoutStore, key: HeadUnitKey, step: PhoneUndoStep): DashLayoutStore {
    val now = store.forHeadUnit(key)
    val edited = now.layouts.firstOrNull { it.id == step.layoutId } ?: return store
    val restored = if (step.before == null) store.deleteLayout(key, step.layoutId)
    else store.saveLayout(key, step.before.copy(name = edited.name), activate = false)
    return if (now.activeLayoutId == step.layoutId) restored.selectLayout(key, step.activeBefore) else restored
}

/** Bounded in-memory undo stack while the editor is open. */
internal data class PhoneUndoStack(
    val steps: List<PhoneUndoStep> = emptyList(),
    val maxEntries: Int = 50,
) {
    val canUndo: Boolean get() = steps.isNotEmpty()

    fun push(step: PhoneUndoStep): PhoneUndoStack = copy(steps = (steps + step).takeLast(maxEntries))

    fun pop(): Pair<PhoneUndoStep?, PhoneUndoStack> = steps.lastOrNull() to copy(steps = steps.dropLast(1))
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

/** Opacity (%) applied to a card's fully opaque own colour when a picture is picked for it. */
internal const val PICTURE_TINT_OPACITY = 55

/**
 * Sets [leafId]'s picture to [imageId]. When the card already has a fully opaque own colour, lowers
 * that colour's opacity to [PICTURE_TINT_OPACITY] % so the picture shows through as a tint.
 */
internal fun applyCardPicture(root: DashNode, leafId: String, imageId: String): DashNode {
    if (!validCardImageId(imageId)) return root
    val leaf = root.findLeaf(leafId) ?: return root
    var next = setLeafImage(root, leafId, imageId)
    val own = leaf.colorArgb
    if (own != null && opacityOf(own) >= 100) {
        next = setLeafColor(next, leafId, withOpacity(own, PICTURE_TINT_OPACITY))
    }
    return next
}
