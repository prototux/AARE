package net.prototux.aare.ui.car

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutOutlineTest {
    private val side = DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("b", "media"), DashNode.Leaf("c", "weather")), listOf(1f, 1f))
    private val root = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("a", "map"), side), listOf(3f, 1f))

    @Test
    fun `each card has a box where the layout puts it, only the map's is filled`() {
        assertEquals(
            listOf(
                OutlineBox(Rect(1f, 11f, 74f, 89f), filled = true),
                OutlineBox(Rect(76f, 11f, 99f, 49f), filled = false),
                OutlineBox(Rect(76f, 51f, 99f, 89f), filled = false),
            ),
            layoutOutline(root, ratio = 1.25f, size = 100f, line = 1f),
        )
    }

    @Test
    fun `the outline has the screen's shape, within limits`() {
        fun bounds(ratio: Float) = layoutOutline(DashNode.Leaf("a", "map"), ratio, 100f, 0f).single().rect
        assertEquals(Rect(0f, 10f, 100f, 90f), bounds(1.25f))
        assertEquals(Rect(10f, 0f, 90f, 100f), bounds(0.8f))
        assertEquals("a very wide screen stays readable", bounds(1.5f), bounds(5f))
        assertEquals("a very tall one too", bounds(0.67f), bounds(0.2f))
    }

    @Test
    fun `a card too small for a hole is filled and never turned inside out`() {
        val many = DashNode.Split(SplitAxis.VERTICAL, List(8) { DashNode.Leaf("$it", "weather") }, List(8) { 1f })
        layoutOutline(many, 2f, 40f, 2.8f).forEach {
            assertTrue(it.filled)
            assertTrue(it.rect.width > 0 && it.rect.height > 0)
        }
    }
}
