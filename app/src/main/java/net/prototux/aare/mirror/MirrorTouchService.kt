package net.prototux.aare.mirror

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ComponentName
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Touch for the phone screen shown in the car: replays the driver's taps and swipes on the phone
 * as accessibility gestures, and tells which app is in front (so the mirror can stay paused
 * while driving unless it's a navigation app). Optional; the user turns it on in the phone's
 * accessibility settings.
 */
class MirrorTouchService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val window = event.className?.toString()
        when (shownWindow(pkg, window, keyboard()) { isActivity(pkg, window) }) {
            ShownWindow.APP -> { _foregroundApp.value = pkg; _keyboardShown.value = false }
            ShownWindow.KEYBOARD -> _keyboardShown.value = true
            ShownWindow.SYSTEM -> Unit
        }
    }

    /** The package of the phone's current keyboard. */
    private fun keyboard(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    private fun isActivity(pkg: String, className: String?): Boolean =
        className != null && runCatching { packageManager.getActivityInfo(ComponentName(pkg, className), 0) }.isSuccess

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        _foregroundApp.value = null
        _keyboardShown.value = false
        super.onDestroy()
    }

    /** Taps at ([x], [y]) in phone screen pixels. */
    fun tap(x: Float, y: Float) = stroke(listOf(x to y), 1L)

    /** Drags along [points] (phone screen pixels) over [durationMs]. */
    fun swipe(points: List<Pair<Float, Float>>, durationMs: Long) = stroke(points, durationMs.coerceIn(1, 2_000))

    fun back(): Boolean {
        if (locked() || !performGlobalAction(GLOBAL_ACTION_BACK)) return false
        // Back closes a keyboard before anything else.
        _keyboardShown.value = false
        return true
    }

    private fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun stroke(points: List<Pair<Float, Float>>, durationMs: Long): Boolean {
        // Android 6 has no way for a service to touch the screen: the mirror only shows it there.
        if (points.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        // Never drive a locked phone from the car, whatever the mirror shows.
        if (locked()) return false
        val path = Path().apply {
            moveTo(points[0].first.coerceAtLeast(0f), points[0].second.coerceAtLeast(0f))
            points.drop(1).forEach { (x, y) -> lineTo(x.coerceAtLeast(0f), y.coerceAtLeast(0f)) }
        }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        @Volatile var instance: MirrorTouchService? = null
            private set

        private val _foregroundApp = MutableStateFlow<String?>(null)
        /** The app in front on the phone, as last reported; null without the service. */
        val foregroundApp: StateFlow<String?> = _foregroundApp

        private val _keyboardShown = MutableStateFlow(false)
        /**
         * The phone's keyboard came up, and may still be there: Android says when it opens, not
         * when it closes. False again with the next app window, or a [back].
         */
        val keyboardShown: StateFlow<Boolean> = _keyboardShown
    }
}

/** What a window that just showed on the phone is. */
internal enum class ShownWindow { APP, KEYBOARD, SYSTEM }

/**
 * What the window [pkg] just showed is. Only an [ShownWindow.APP]'s puts [pkg] in front: under
 * System UI's (shade, volume dialog) and the keyboard's the app stays there, and says nothing when
 * they go. The keyboard's window is the system's own class, its popups can be any: from the
 * [keyboard]'s app only an activity ([isActivity]), its settings, is an app's.
 */
internal fun shownWindow(pkg: String, className: String?, keyboard: String?, isActivity: () -> Boolean): ShownWindow = when {
    pkg == "com.android.systemui" -> ShownWindow.SYSTEM
    className?.startsWith("android.inputmethodservice.") == true -> ShownWindow.KEYBOARD
    pkg == keyboard && !isActivity() -> ShownWindow.KEYBOARD
    else -> ShownWindow.APP
}
