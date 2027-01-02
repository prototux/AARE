package net.prototux.aare.host.templates

import androidx.compose.ui.geometry.Rect
import net.prototux.aare.host.templates.MapGeometry.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class MapRoomTest {
    private val map = Rect(0f, 0f, 1280f, 720f)

    @Test
    fun aMapInItsOwnPlaceIsFreeButForItsTemplate() {
        val card = Rect(12f, 12f, 412f, 708f)
        assertEquals(Box(0f, 0f, 1280f, 720f), freeOfMap(map, emptyList(), null))
        assertEquals(Box(412f, 0f, 1280f, 720f), freeOfMap(map, listOf(card), null))
    }

    @Test
    fun underTheBarAndTheCardsOnlyWhatTheyLeaveIsFree() {
        val room = MapRoom(controls = Rect(108f, 12f, 872f, 708f), visible = Rect(96f, 0f, 872f, 720f))
        assertEquals(Box(96f, 0f, 872f, 720f), freeOfMap(map, emptyList(), room))
        // The template's own card, in that part, takes its share too.
        assertEquals(Box(428f, 0f, 872f, 720f), freeOfMap(map, listOf(Rect(108f, 12f, 428f, 708f)), room))
        // So does the app list while it is open.
        assertEquals(Box(800f, 0f, 872f, 720f), freeOfMap(map, emptyList(), room.copy(covers = listOf(Rect(96f, 0f, 800f, 720f)))))
    }

    @Test
    fun theRoomMovesWithAMapThatIsNotInTheScreensCorner() {
        val room = MapRoom(controls = Rect(108f, 12f, 872f, 708f), visible = Rect(96f, 0f, 872f, 720f))
        assertEquals(Box(116f, 30f, 892f, 750f), freeOfMap(map.translate(20f, 30f), emptyList(), room))
    }
}
