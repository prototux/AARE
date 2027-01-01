package net.prototux.aare.launch;

import android.view.Surface;

/**
 * The privileged helper that puts an ordinary phone app on the car screen: it runs with adb-level
 * (Shizuku) or root rights, creates a virtual display rendering into the car screen's [Surface],
 * launches the chosen app on it, and injects the car's touches and keys into it.
 *
 * Implemented by LaunchHostService; invoked over a Shizuku-bound binder, or in-process by the su
 * app_process helper (LaunchMain), which hands this same binder back to the app over a broadcast.
 */
interface ILaunchHost {
    /**
     * Create the display into [surface] and launch [packageName] on it. Returns the virtual display
     * id (0 or more), or a negative code (LaunchCode): -1 no display could be made, -2 the display
     * was made but the app did not start on it, and the display was removed again. -3 is never
     * returned: the app uses it for "no helper".
     */
    int start(in Surface surface, int width, int height, int dpi, String packageName, boolean keepDisplayAwake) = 1;

    /**
     * The car screen's surface changed, or its size did. True when the app was no longer on the
     * display, and was opened there again.
     */
    boolean resize(in Surface surface, int width, int height, int dpi) = 2;

    /** Inject a key (e.g. Back) into the launched app's display. */
    void key(long eventTime, int action, int keyCode) = 4;

    /** Tear the display down and stop feeding the app. */
    void stop() = 5;

    /**
     * Open [uri] (an ACTION_VIEW, geo: only) in [packageName] on the display [start] created, e.g. a
     * destination for a navigation app. False without a display or for any other URI.
     */
    boolean view(String uri, String packageName) = 6;

    /**
     * Like [start], but opens [packageName]'s voice UI (ACTION_VOICE_COMMAND, else ACTION_ASSIST),
     * or its main activity if it has neither: for an assistant on the car screen. Returns the
     * display id, or [start]'s codes: -1 no display, -2 (and no display left) nothing could be opened.
     */
    int startAssistant(in Surface surface, int width, int height, int dpi, String packageName) = 7;

    /**
     * Whether the launched app's keyboard shows on the car screen (parked) or on the phone (driving,
     * so a navigation app allowed while driving can't be typed into from the car). For the display
     * [start] or [startAssistant] creates next, and the current one. Default: the phone.
     */
    void keyboardInCar(boolean inCar) = 8;

    /** Turns the phone's location on or off, as the shell may. False if it can't. */
    boolean setLocationEnabled(boolean on) = 15;

    /**
     * Starts AARE's location bridge service as the shell or root (a fixed command, AARE's own
     * package): a foreground service started so gets the while-in-use location. False if it can't.
     */
    boolean startLocationBridge() = 16;

    /**
     * Opens [packageName]'s voice session on the phone, as the shell or root may from the
     * background: the active voice interaction service's session if it is that one's, else its
     * voice command activity, or its assist activity when it has none. Only an installed package
     * with one of the two. False if nothing opened.
     */
    boolean showVoiceSession(String packageName) = 17;

    /**
     * Hides the voice session [showVoiceSession] showed: only when [packageName] is an installed
     * package and the active voice interaction service's, so it never closes another assistant's.
     * False if nothing was hidden (an assistant opened by its activity can't be).
     */
    boolean hideVoiceSession(String packageName) = 18;

    /**
     * How far, in pixels, the launched app keeps its controls from the display's edges (its map or
     * picture still fills it): it is told of system bars and a cutout that size, as a phone tells it
     * of its own. For the display [start] creates next, and the current one. Default: 0, none.
     */
    void edgeMargin(int px) = 19;

    /**
     * Inject a touch (MotionEvent) into the launched app's display: [action] with the index of the
     * finger it is about, and every finger down with its id, [xs] and [ys] on the display. (3 was
     * one finger's touch.)
     */
    void touch(long downTime, long eventTime, int action, in int[] ids, in float[] xs, in float[] ys) = 20;

    /**
     * [service], an app's projection service (Google Maps' Android Auto screen) that AARE bound, as the
     * shell or root may call it: AARE's calls to the answer reach the app as this helper's. Null for any
     * other binder.
     */
    IBinder projection(IBinder service) = 21;

    /**
     * AARE's input method [id] is turned on and becomes the phone's keyboard ([before] null), or [before] is again
     * and AARE's is off. Only one of AARE's own is taken for [id]. Whether the phone did it.
     */
    boolean inputMethod(String id, String before) = 22;

    /**
     * The phone's own "Allow 2G" switch of the SIM with subscription id [sim], on or off: 1 if this switched it, 0 if it was
     * so already, -1 if it couldn't (Allow2g). Blocks until the phone has taken it.
     */
    int allow2g(int sim, boolean allow) = 23;

    /** Shizuku's user-service teardown call. */
    void destroy() = 16777114;
}
