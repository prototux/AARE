package net.prototux.aare.host

/**
 * The full-screen visualizer makes way for a voice input (the assistant, voice typing), which
 * pauses the music and often opens its own bar or screen, and comes back after it: once the voice
 * is over (the mic closed, the assistant's bar gone), the music plays again and the car shows the
 * screen it was open on, within [WINDOW_MS]. A call during the voice forgets it. [S] is the car's
 * screen. Main thread.
 */
internal class FullScreenAfterVoice<S : Any> {
    private var openOn: S? = null
    private var wasActive = false
    private var lastActiveAt = Long.MIN_VALUE / 2

    /**
     * A voice input starts (the voice button pressed, the mic opened). [fullScreenOn]: the screen
     * the full screen is open on, or null if it isn't (it may have closed for this same voice).
     */
    fun begin(fullScreenOn: S?, nowMs: Long) {
        if (!wasActive && nowMs - lastActiveAt > WINDOW_MS) openOn = null // an old voice's, long over
        if (fullScreenOn != null) openOn = fullScreenOn
        lastActiveAt = nowMs
    }

    /** Something else took over (a call): don't come back. */
    fun cancel() { openOn = null }

    /**
     * Whether to open the full screen again now, true only once. [active]: the voice is still on
     * (the mic open, or the assistant's bar up); [screen]: what the car shows.
     */
    fun shouldReopen(screen: S, playing: Boolean, active: Boolean, nowMs: Long): Boolean {
        if (active) { wasActive = true; lastActiveAt = nowMs; return false }
        if (wasActive) { wasActive = false; lastActiveAt = nowMs }
        val on = openOn ?: return false
        if (nowMs - lastActiveAt > WINDOW_MS) { openOn = null; return false }
        if (screen != on || !playing) return false
        openOn = null
        return true
    }

    companion object {
        const val WINDOW_MS = 30_000L
    }
}
