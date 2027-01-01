package net.prototux.aare.car

/**
 * A value that belongs to whoever set it last. Process-wide state a car session sets while
 * connected and clears when it ends goes through one: a session that ends late, after a newer
 * one already set its own value, clears nothing. Owners are compared by identity.
 *
 * No lock of its own: its users (CaptureStatus, FullVolumeMarker, PhoneLocationOwner) call it under theirs.
 */
internal class OwnedSlot<T : Any> {
    private var owner: Any? = null

    /** The current value, whoever owns it; null when none. */
    var value: T? = null
        private set

    /** [owner] takes the slot, over any earlier owner. */
    fun set(owner: Any, value: T) {
        this.owner = owner
        this.value = value
    }

    /** The value, if it is [owner]'s. */
    fun valueOf(owner: Any): T? = value.takeIf { this.owner === owner }

    /** Empties the slot if it is still [owner]'s; false (and nothing changes) when it isn't. */
    fun clear(owner: Any): Boolean {
        if (this.owner !== owner) return false
        this.owner = null
        value = null
        return true
    }
}
