package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.AppsLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGridTest {
    @Test fun plainLooksKeepThePlainGrid() {
        assertFalse(customGrid(AppsLook()))
        assertFalse(customGrid(AppsLook(form = AppsForm.DRAWER)))
        assertTrue(customGrid(AppsLook(columns = 4)))
        assertTrue(customGrid(AppsLook(tiles = true)))
    }

    @Test fun noWantedColumnsIsAsManyAsFit() {
        assertEquals(AppGridSpec(6, 80), appGrid(0, 1184f, 720f, 76f, 1f))
    }

    @Test fun wantedColumnsGetLargerIcons() {
        // the drawer: cells of 173.5, and a low screen holds the icon at 105
        assertEquals(AppGridSpec(4, 104), appGrid(4, 790f, 720f, 76f, 1f))
        assertEquals(4, appGrid(4, 1184f, 720f, 76f, 1f).columns)
        assertEquals(128, appGrid(4, 1184f, 720f, 76f, 1f).iconDp)
    }

    @Test fun fewerColumnsWhereALabelWouldNotFit() {
        assertEquals(5, appGrid(6, 800f, 480f, 76f, 1f).columns)
        assertEquals(4, appGrid(6, 800f, 480f, 76f, 1.3f).columns)
        assertEquals(1, appGrid(4, 100f, 480f, 76f, 1f).columns)
        assertEquals(82, appGrid(8, 800f, 480f, 76f, 1f).iconDp)
    }

    @Test fun pages() {
        assertEquals(2, pageRows(520f, 220f, 16f))
        assertEquals(1, pageRows(50f, 220f, 16f))
        assertEquals(1, pageCount(0, 10))
        assertEquals(2, pageCount(11, 10))
        assertEquals(1, pageCount(10, 10))
    }

    @Test fun thumbFollowsTheRows() {
        assertEquals(0f to 0.5f, scrollThumb(0f, 2f, 4))
        assertEquals(0.5f to 0.5f, scrollThumb(3f, 2f, 4))
        assertEquals(0f to 1f, scrollThumb(0f, 3f, 2))
        assertEquals(0f to 1f, scrollThumb(0f, 1f, 0))
    }
}
