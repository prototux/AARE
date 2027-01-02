package net.prototux.aare.car

/**
 * Which car session's captures set Settings.sound.carAudioFullVolumeLeft. The marker itself is a saved
 * setting (it has to survive a kill); this says, while the process lives, whether a session that
 * ends may clear it.
 */
internal object FullVolumeMarker {
    private val holder = OwnedSlot<Unit>()

    /** [owner]'s captures record at full volume: the marker is its own now. */
    @Synchronized fun hold(owner: Any) = holder.set(owner, Unit)

    /**
     * [owner]'s captures closed. True when the marker can be cleared: always, as before (a session
     * that only repaired, or never captured, clears it too), except while a newer session holds it.
     */
    @Synchronized fun release(owner: Any): Boolean {
        holder.clear(owner)
        return holder.value == null
    }
}
