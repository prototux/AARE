package net.prototux.aare.ui.layout

import androidx.compose.ui.geometry.Rect
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.SplitAxis
import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutThumbTest {
    @Test
    fun `the small picture follows the splits and their weights`() {
        val side = DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("b", "media"), DashNode.Leaf("c", "weather")), listOf(1f, 1f))
        val root = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("a", "map"), side), listOf(3f, 1f))
        assertEquals(
            listOf("map" to Rect(0f, 0f, 0.75f, 1f), "media" to Rect(0.75f, 0f, 1f, 0.5f), "weather" to Rect(0.75f, 0.5f, 1f, 1f)),
            cardRects(root),
        )
    }
}
