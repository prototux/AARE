package net.prototux.aare.car

import android.view.KeyEvent
import net.prototux.aare.link.CarKeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyInjectorTest {
    /** A scheduler on a fake clock: [advance] runs what came due. */
    private class FakeScheduler : KeyInjector.Scheduler {
        var now = 0L
        val tasks = ArrayList<Pair<Long, Runnable>>()
        override fun postDelayed(task: Runnable, delayMs: Long) { tasks += now + delayMs to task }
        override fun cancel(task: Runnable) { tasks.removeAll { it.second === task } }
        override fun uptimeMillis() = now
        fun advance(ms: Long) {
            now += ms
            tasks.filter { it.first <= now }.forEach { tasks.remove(it); it.second.run() }
        }
    }

    private val clock = FakeScheduler()
    private val keys = ArrayList<CarKey>()
    private val injector = KeyInjector(500, clock) { keys += it }

    private val shiftOn = KeyEvent.META_SHIFT_ON

    @Test
    fun aShortPressIsADownAndAnUp() {
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = true, metaState = 0, carLongPress = false)
        clock.advance(100)
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = false, metaState = 0, carLongPress = false)
        clock.advance(1000)
        assertEquals(listOf(CarKey(KeyEvent.KEYCODE_ENTER, true), CarKey(KeyEvent.KEYCODE_ENTER, false)), keys)
    }

    @Test
    fun aHeldKeyGetsALongPressAfterTheTimeout() {
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        clock.advance(499)
        assertEquals(1, keys.size)
        clock.advance(1)
        assertEquals(CarKey(KeyEvent.KEYCODE_HOME, true, repeat = 1, longPress = true), keys[1])
        injector.onKey(KeyEvent.KEYCODE_HOME, down = false, metaState = 0, carLongPress = false)
        assertEquals(CarKey(KeyEvent.KEYCODE_HOME, false), keys[2])
        clock.advance(1000)
        assertEquals("the long press fires once", 3, keys.size)
    }

    @Test
    fun carRepeatsCountUpAndTheLongPressStillComes() {
        injector.onKey(KeyEvent.KEYCODE_VOLUME_UP, down = true, metaState = 0, carLongPress = false)
        clock.advance(100)
        injector.onKey(KeyEvent.KEYCODE_VOLUME_UP, down = true, metaState = 0, carLongPress = false)
        injector.onKey(KeyEvent.KEYCODE_VOLUME_UP, down = true, metaState = 0, carLongPress = false)
        assertEquals(listOf(0, 1, 2), keys.map { it.repeat })
        clock.advance(400)
        assertEquals(CarKey(KeyEvent.KEYCODE_VOLUME_UP, true, repeat = 1, longPress = true), keys.last())
        injector.onKey(KeyEvent.KEYCODE_VOLUME_UP, down = true, metaState = 0, carLongPress = false)
        assertEquals(3, keys.last().repeat)
    }

    @Test
    fun theUpCancelsTheLongPress() {
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        clock.advance(300)
        injector.onKey(KeyEvent.KEYCODE_HOME, down = false, metaState = 0, carLongPress = false)
        clock.advance(1000)
        assertTrue(keys.none { it.longPress })
        // The next press starts its own hold.
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        assertEquals(0, keys.last().repeat)
        clock.advance(500)
        assertTrue(keys.last().longPress)
    }

    @Test
    fun keysAreHeldSeparately() {
        injector.onKey(KeyEvent.KEYCODE_A, down = true, metaState = 0, carLongPress = false)
        clock.advance(300)
        injector.onKey(KeyEvent.KEYCODE_B, down = true, metaState = 0, carLongPress = false)
        injector.onKey(KeyEvent.KEYCODE_A, down = false, metaState = 0, carLongPress = false)
        clock.advance(500)
        assertEquals(CarKey(KeyEvent.KEYCODE_B, true, repeat = 1, longPress = true, downTime = 300), keys.last())
    }

    @Test
    fun repeatsAndTheUpCarryTheFirstDownsTime() {
        clock.advance(1000)
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = true, metaState = 0, carLongPress = false)
        clock.advance(100)
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = true, metaState = 0, carLongPress = false)
        clock.advance(500) // the long press fires on the way
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = true, metaState = 0, carLongPress = true)
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = false, metaState = 0, carLongPress = false)
        assertEquals(5, keys.size)
        assertEquals(listOf(1000L), keys.map { it.downTime }.distinct())
        // The next press is a hold of its own.
        clock.advance(100)
        injector.onKey(KeyEvent.KEYCODE_ENTER, down = true, metaState = 0, carLongPress = false)
        assertEquals(1700, keys.last().downTime)
    }

    @Test
    fun focusKeysGetNoSyntheticLongPress() {
        for (code in listOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, CarKeyCodes.KEYCODE_ROTARY_CONTROLLER, KeyEvent.KEYCODE_NAVIGATE_NEXT,
        )) {
            keys.clear()
            injector.onKey(code, down = true, metaState = 0, carLongPress = false)
            assertEquals("keycode $code", 0, clock.tasks.size)
            clock.advance(1000)
            // The car's repeats step on, and its own long press still goes through.
            injector.onKey(code, down = true, metaState = 0, carLongPress = false)
            injector.onKey(code, down = true, metaState = 0, carLongPress = true)
            injector.onKey(code, down = false, metaState = 0, carLongPress = false)
            assertEquals("keycode $code", listOf(0, 1, 2, 0), keys.map { it.repeat })
            assertEquals("keycode $code", listOf(false, false, true, false), keys.map { it.longPress })
        }
    }

    @Test
    fun theCenterKeyKeepsItsSyntheticLongPress() {
        injector.onKey(KeyEvent.KEYCODE_DPAD_CENTER, down = true, metaState = 0, carLongPress = false)
        clock.advance(500)
        assertEquals(CarKey(KeyEvent.KEYCODE_DPAD_CENTER, true, repeat = 1, longPress = true), keys.last())
    }

    @Test
    fun theCarsOwnLongPressComesThroughOnceAndReplacesTheTimer() {
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        clock.advance(300)
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = true)
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = true)
        clock.advance(1000)
        injector.onKey(KeyEvent.KEYCODE_HOME, down = false, metaState = 0, carLongPress = true)
        assertEquals(
            listOf(
                CarKey(KeyEvent.KEYCODE_HOME, true),
                CarKey(KeyEvent.KEYCODE_HOME, true, repeat = 1, longPress = true),
                CarKey(KeyEvent.KEYCODE_HOME, true, repeat = 2),
                CarKey(KeyEvent.KEYCODE_HOME, false, longPress = true),
            ),
            keys,
        )
    }

    @Test
    fun aLongPressAfterTheTimerFiredIsJustARepeat() {
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        clock.advance(500)
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = true)
        assertEquals(1, keys.count { it.longPress })
    }

    @Test
    fun metastateGoesThroughExceptOnNavigationKeys() {
        injector.onKey(KeyEvent.KEYCODE_A, down = true, metaState = shiftOn, carLongPress = false)
        assertEquals(shiftOn, keys.last().metaState)
        for (code in listOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, CarKeyCodes.KEYCODE_ROTARY_CONTROLLER,
        )) {
            injector.onKey(code, down = true, metaState = shiftOn, carLongPress = false)
            assertEquals("keycode $code", 0, keys.last().metaState)
            injector.onKey(code, down = false, metaState = shiftOn, carLongPress = false)
            assertEquals("keycode $code", 0, keys.last().metaState)
        }
        // The long press keeps the first down's metastate.
        clock.advance(500)
        assertEquals(CarKey(KeyEvent.KEYCODE_A, true, shiftOn, repeat = 1, longPress = true), keys.last())
    }

    @Test
    fun homeTakesItsLongPressOnlyFromTheCar() {
        val home = ArrayList<CarKey>()
        val homeKeys = KeyInjector(500, clock, carLongPressOnly = setOf(KeyEvent.KEYCODE_HOME)) { home += it }
        // Held past the timeout (or a late up): still a short press.
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        clock.advance(2000)
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = false, metaState = 0, carLongPress = false)
        // The car's own long press goes through as it sent it, repeats included.
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = true)
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = true)
        homeKeys.onKey(KeyEvent.KEYCODE_HOME, down = false, metaState = 0, carLongPress = false)
        assertEquals(
            listOf(
                CarKey(KeyEvent.KEYCODE_HOME, true), CarKey(KeyEvent.KEYCODE_HOME, false),
                CarKey(KeyEvent.KEYCODE_HOME, true, downTime = 2000),
                CarKey(KeyEvent.KEYCODE_HOME, true, longPress = true, downTime = 2000),
                CarKey(KeyEvent.KEYCODE_HOME, true, longPress = true, downTime = 2000),
                CarKey(KeyEvent.KEYCODE_HOME, false, downTime = 2000),
            ),
            home,
        )
        assertEquals("no long press left to fire", 0, clock.tasks.size)
    }

    @Test
    fun clearDropsEveryHold() {
        injector.onKey(KeyEvent.KEYCODE_HOME, down = true, metaState = 0, carLongPress = false)
        injector.clear()
        clock.advance(1000)
        assertEquals(1, keys.size)
    }

    /** A Mazda CMU8's held voice button (#423): one down flagged as a long press, and never an up. */
    @Test
    fun aHoldTheCarOpensAsALongPressEndsByItselfWithoutAnUp() {
        val search = KeyEvent.KEYCODE_SEARCH
        injector.onKey(search, down = true, metaState = 0, carLongPress = true)
        clock.advance(KeyInjector.LONG_ONLY_END_MS)
        assertEquals(listOf(CarKey(search, true, repeat = 1, longPress = true), CarKey(search, false, longPress = true)), keys)
        // The next hold is a press of its own.
        keys.clear()
        clock.advance(2000)
        injector.onKey(search, down = true, metaState = 0, carLongPress = true)
        clock.advance(KeyInjector.LONG_ONLY_END_MS)
        assertEquals(listOf(true, false), keys.map { it.down })
        assertEquals(0, clock.tasks.size)
    }

    @Test
    fun aHoldOpenedAsALongPressStillEndsOnTheCarsUp() {
        val search = KeyEvent.KEYCODE_SEARCH
        injector.onKey(search, down = true, metaState = 0, carLongPress = true)
        clock.advance(300)
        injector.onKey(search, down = true, metaState = 0, carLongPress = true) // a repeat keeps it going
        clock.advance(900)
        injector.onKey(search, down = false, metaState = 0, carLongPress = false)
        clock.advance(5000)
        assertEquals(listOf(true, true, false), keys.map { it.down })
        assertEquals(listOf(1, 2, 0), keys.map { it.repeat })
        assertEquals("one long press per hold", 1, keys.count { it.down && it.longPress })
        assertEquals(listOf(0L), keys.map { it.downTime }.distinct())
    }

    @Test
    fun theCarsUpAfterAHoldEndedByItselfIsDropped() {
        val search = KeyEvent.KEYCODE_SEARCH
        injector.onKey(search, down = true, metaState = 0, carLongPress = true)
        clock.advance(3000)
        injector.onKey(search, down = false, metaState = 0, carLongPress = false)
        assertEquals("a single up", 1, keys.count { !it.down })
    }

    @Test
    fun aKeyWithAHoldActionIsTimedHereWhateverItIs() {
        val seen = ArrayList<CarKey>()
        val timed = setOf(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_DPAD_LEFT)
        val injector = KeyInjector(500, clock, carLongPressOnly = setOf(KeyEvent.KEYCODE_HOME), timed = { it in timed }) { seen += it }
        for (code in timed) {
            injector.onKey(code, down = true, metaState = 0, carLongPress = false)
            clock.advance(500)
            assertEquals(code, seen.last().code)
            assertTrue(seen.last().longPress)
            injector.onKey(code, down = false, metaState = 0, carLongPress = false)
        }
        assertEquals(0, clock.tasks.size)
    }
}
