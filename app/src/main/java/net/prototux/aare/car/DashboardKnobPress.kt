package net.prototux.aare.car

/**
 * The knob's press on the dashboard, while [active] (the setting for it, a knob car, the dashboard, a
 * layout to switch to, nothing else driving the knob): it waits for its up. A short press works the card under the
 * knob as before (its down is [pass]ed with the up after it); a long one (the key injector's) is
 * [onLongPress], the layout switch, and its up goes nowhere. When things moved on during the
 * press (an app opened, the shelf took the knob), the press is dropped rather than replayed there.
 * Elsewhere, and on D-pad-only cars, presses go through untouched.
 */
internal class DashboardKnobPress(
    private val active: () -> Boolean,
    private val onLongPress: () -> Unit,
    private val pass: (CarKey) -> Unit,
) {
    private var held: CarKey? = null
    private var longFired = false

    /** True when [key] was taken here; false: it goes on as usual. */
    fun onKey(key: CarKey): Boolean {
        if (key.down) {
            if (key.repeat == 0 && !key.longPress) {
                held = null
                longFired = false
                if (!active()) return false
                held = key
                return true
            }
            if (held == null) return false
            if (key.longPress && !longFired) {
                longFired = true
                if (active()) onLongPress()
            }
            return true
        }
        val first = held ?: return false
        held = null
        if (longFired) { longFired = false; return true }
        if (!active()) return true
        pass(first)
        return false
    }
}
