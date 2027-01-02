package net.prototux.aare.ui.layout

import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.addCard
import net.prototux.aare.ui.car.removeLeaf
import net.prototux.aare.ui.car.setLeafColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLayoutEditTest {
    private val car = HeadUnitKey("Mazda Connect", 1700, 640)
    private val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("map", "map"), DashNode.Leaf("media", "media")), listOf(0.6f, 0.4f))
    private val name: (Int) -> String = { "Layout $it" }

    /** The editor as the screen drives it: what it saves comes back as the next frame's store. */
    private inner class Editor(var store: DashLayoutStore, layoutId: String?, private val width: Float = 1580f) {
        val state = PhoneEditorState(PhoneEditorUi(), layoutId, PhoneEditorTab.LAYOUT)
        var saves = 0

        fun frame(): PhoneLayoutEdit {
            val saved = state.editingLayoutId?.let { id -> store.forHeadUnit(car).layouts.firstOrNull { it.id == id } }
            val shown = saved?.root ?: tree
            val selected = state.keepSelection(shown)
            return PhoneLayoutEdit(state, store, car, saved, shown, selected, width, 616f, width, 616f, 12f, name) { store = it; saves++ }
        }
    }

    private val empty = DashLayoutStore().rememberContentSize(car, 1580, 616)
    private fun saved(root: DashNode) = empty.saveLayout(car, NamedDashLayout("l1", "Main", root), activate = true)

    @Test
    fun `edits are stored byte for byte as the store's own operations write them`() {
        val editor = Editor(empty, layoutId = null)
        var expected = empty
        fun same() = assertEquals(expected.toJson(), editor.store.toJson())

        // The first edit forks a layout from Automatic.
        editor.frame().applyTree(setLeafColor(tree, "media", 0xFF1F3A5F.toInt()))
        expected = commitPhoneEdit(expected, car, null, setLeafColor(tree, "media", 0xFF1F3A5F.toInt()), name).store
        same()

        editor.frame().editLayoutSetting { s, id -> s.setLayoutGap(car, id, 4) }
        expected = expected.setLayoutGap(car, "l1", 4)
        same()

        val root = expected.forHeadUnit(car).activeLayout!!.root
        editor.frame().addBeside("map", "clock", AddSide.BELOW, "too small")
        val added = addCard(root, "map", "clock", axis = SplitAxis.VERTICAL, after = true, widthDp = 1580f, heightDp = 616f, gutterDp = 12f)
        expected = commitPhoneEdit(expected, car, "l1", added, name).store
        same()
        assertEquals("clock", editor.state.selectedLeafId)

        editor.frame().undo()
        expected = expected.saveLayout(car, expected.forHeadUnit(car).activeLayout!!.copy(root = root), activate = true)
        same()
        assertEquals(4, editor.saves)
    }

    @Test
    fun `an edit that changes nothing is neither saved nor undoable`() {
        val editor = Editor(saved(tree), "l1")
        editor.frame().applyTree(tree)
        assertEquals(0, editor.saves)
        assertFalse(editor.frame().canUndo)
    }

    @Test
    fun `a layout setting on Automatic forks a layout of what is shown`() {
        val editor = Editor(empty, layoutId = null)
        editor.frame().editLayoutSetting { s, id -> s.setLayoutHideRail(car, id, true) }
        val made = editor.store.forHeadUnit(car).activeLayout!!
        assertEquals("l1", editor.state.editingLayoutId)
        assertEquals("Layout 1", made.name)
        assertEquals(tree, made.root)
        assertTrue(made.hideRail)
    }

    @Test
    fun `a card that does not fit is refused with a message, and the next edit clears it`() {
        val editor = Editor(saved(tree), "l1", width = 200f)
        editor.frame().addBeside("map", "clock", AddSide.RIGHT, "too small")
        assertEquals("too small", editor.state.ui.feedbackMessage)
        assertEquals(0, editor.saves)

        editor.frame().applyTree(removeLeaf(tree, "media"))
        assertNull(editor.state.ui.feedbackMessage)
    }

    @Test
    fun `the first card starts selected, and a selected card that goes away leaves none`() {
        val editor = Editor(saved(tree), "l1")
        assertEquals("map", editor.frame().selectedId)
        editor.state.selectedLeafId = "media"
        editor.frame().applyTree(removeLeaf(tree, "media"), selectLeaf = null)
        assertNull(editor.frame().selectedId)
        assertNull(editor.state.selectedLeafId)
    }

    @Test
    fun `a picture for a card that is gone changes nothing`() {
        val editor = Editor(saved(tree), "l1")
        editor.frame().applyPicture(ImagePickTarget.Card("gone"), "11111111-1111-1111-1111-111111111111")
        assertEquals(0, editor.saves)
    }
}
