package net.prototux.aare.car

import android.view.KeyEvent

/**
 * The car's buttons that have an action of their own for holding them (`Settings.controls.carKeyHoldMap`).
 * Such a button can't act when it goes down, as nobody knows yet which of the two it is: its down
 * waits. Let go soon, it is [pass]ed on with the up after it, and the button does what it does
 * without this. Held (the key injector's long press, or the car's), the action runs through [onHold]
 * at once, and the up goes nowhere. The other buttons go through untouched. Main thread.
 */
internal class KeyHolds(
    /** What the car screen shows: the knob's press waiting for its up is dropped if this changes. */
    private val place: () -> Any?,
    private val pass: (CarKey) -> Unit,
    private val onHold: (CarKeyAction) -> Unit,
) {
    private class Press(val first: CarKey, val place: Any?, var held: Boolean = false)

    private val presses = HashMap<Int, Press>()

    /** True when [key] was taken here; false: it goes on as usual. [action] is the one for holding it, if any. */
    fun onKey(key: CarKey, action: CarKeyAction?): Boolean {
        if (key.down && key.repeat == 0 && !key.longPress) {
            presses.remove(key.code)
            if (action == null) return false
            presses[key.code] = Press(key, place())
            return true
        }
        if (key.down) {
            // A hold may start with its long press: some cars send nothing before it (#423).
            val press = presses[key.code]
                ?: if (action != null && key.longPress) Press(key, null).also { presses[key.code] = it } else return false
            if (key.longPress && !press.held) {
                press.held = true
                action?.let(onHold)
            }
            return true
        }
        val press = presses.remove(key.code)
        if (press?.held == true) return true
        // A car may say only on the up that it was a long press.
        if (key.longPress && action != null) { onHold(action); return true }
        if (press == null) return false
        // The press was meant for what was there when it went down (a call may have come in since).
        if (key.code in SELECT_KEYS && press.place != place()) return true
        pass(press.first)
        return false
    }

    companion object {
        private val SELECT_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

        /** Whether [code] is a button that can be held: not the knob's turns or the navigation steps, which come as keys on some cars. */
        fun canHold(code: Int) = code !in KeyInjector.FOCUS_KEYS || code in ARROWS

        private val ARROWS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }
}
