package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewestTest {
    private val app = "app"
    private val home = "home"
    private val screens = Newest<String, Int>().apply { put(app, 1) }

    @Test
    fun theNextScreenCountsAndStaysWhenTheOldOneIsGone() {
        screens.put(home, 2)
        assertEquals(home to 2, screens.key to screens.value)
        screens.remove(app)
        assertEquals(home to 2, screens.key to screens.value)
        screens.remove(home)
        assertNull(screens.key)
        assertNull(screens.value)
    }

    @Test
    fun aFadeThatTurnsBackLeavesTheOlderScreen() {
        screens.put(home, 2)
        assertEquals(listOf(1, 2), screens.values)
        screens.remove(home)
        assertEquals(app to 1, screens.key to screens.value)
    }

    @Test
    fun aScreenSaysSomethingNew() {
        screens.put(app, 3)
        assertEquals(listOf(3), screens.values)
    }
}
