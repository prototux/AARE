package net.prototux.aare.video

import android.view.Display

/**
 * The beats of the phone's screen, by which every app draws, those on the car's screen too.
 *
 * While the phone's screen is off, Android makes them up whenever an app's display is new to it or gets another surface:
 * one every 16 ms. An app that asks for its display's 60 Hz (Waze does) is let through on every second or fourth beat
 * of the phone's screen, and the made up ones miss those for up to a second at a time. The app then gets no signal
 * to draw, its touches wait, and AARE's own UI moves on beside it.
 * A display that is turned on brings the real beats back, the app's own too: so that one dozes for a millisecond. Turned
 * off, it would pause the app, and a video in it. The phone's screen stays as it is.
 */
internal class PhoneBeats(
    /** The state of the phone's own screen ([Display.getState]). */
    private val screen: () -> Int,
    /** `dumpsys SurfaceFlinger --events`; null if it can't be had. */
    private val signals: () -> String?,
    /** Has the app's display doze, or with [Display.STATE_UNKNOWN] be what it should. False if this phone can't. */
    private val request: (Int) -> Boolean,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    enum class Beats { REAL, SETTLED, MADE_UP }

    /**
     * To be called once the app's display is there, or has its new surface: Android takes that in a moment later, and
     * the beats change then. Blocks for about a second, or until [wanted] is false: a newer call sees to it.
     */
    fun settle(wanted: () -> Boolean = { true }): Beats {
        if (screen() == Display.STATE_ON) return Beats.REAL
        var settled = false
        for (ms in LOOKS_MS) {
            sleep(ms)
            if (!wanted()) break
            if (!madeUp()) continue
            settled = true
            val dozed = try { request(Display.STATE_DOZE) } finally { request(Display.STATE_UNKNOWN) }
            if (!dozed) return Beats.MADE_UP
        }
        return if (!settled) Beats.REAL else if (madeUp()) Beats.MADE_UP else Beats.SETTLED
    }

    private fun madeUp() = signals()?.let(::areMadeUp) == true

    companion object {
        /** The waits before each look. A surface is taken in after some 80 ms. */
        internal val LOOKS_MS = longArrayOf(120, 180, 700)

        /** From "app: state=SyntheticVSync VSyncState={displayId=46, count=27, synthetic}". */
        fun areMadeUp(signals: String): Boolean = signals.lineSequence().any { "VSyncState={" in it && it.trimEnd().endsWith("synthetic}") }
    }
}
