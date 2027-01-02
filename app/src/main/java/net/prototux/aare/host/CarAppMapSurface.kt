package net.prototux.aare.host

import android.graphics.Rect
import android.view.Surface
import androidx.car.app.ISurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.serialization.Bundleable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The surface an app draws its map on: whose it is, what the app was told of it, and the gestures on it.
 * The surface belongs to the screen that draws the app, the callback to the app's session: when a session
 * ends the surface stays, and the next one gets it as soon as it asks for one.
 */
internal class CarAppMapSurface(
    shared: CarAppShared,
    private val calls: CarAppCalls,
    /** The surface of an app that sizes its map once per session has settled at a size: its session's first, and this one. */
    private val onSizeSettled: (first: SurfaceSize, now: SurfaceSize) -> Unit,
) : CarAppPart(shared) {
    /** The app wants a map surface (it called setSurfaceCallback). */
    var wantsSurface by mutableStateOf(false)
        private set
    @Volatile private var surfaceCallback: ISurfaceCallback? = null
    private var surfaceOwner: Any? = null
    private var surface: SurfaceContainer? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    /** onSurfaceDestroyed went out for the current surface when the app was hidden. */
    var surfaceGoneSent = false
        private set
    /** The size of the first surface this session of the app got ([TemplateQuirks.mapSizedOnce]). */
    private var sessionSurfaceSize: SurfaceSize? = null
    private val sizeCheck = Runnable { checkSize() }
    /** [sizeCheck] found the driver trying layouts, the last time it ran ([resizeWaits]). */
    private var resizeWaited = false

    val hasSurface: Boolean get() = surface != null
    val hasCallback: Boolean get() = surfaceCallback != null

    /** The app's session is over. What the screen gave (the surface, its areas) stays for the next one. */
    fun sessionEnded() {
        main.removeCallbacks(sizeCheck)
        sessionSurfaceSize = null
        surfaceCallback = null
        wantsSurface = false
    }

    /** The app asks for the surface, or (null) wants it no more. */
    fun setCallback(callback: ISurfaceCallback?) {
        surfaceCallback = callback
        wantsSurface = callback != null
        if (callback != null) send()
    }

    // ------------------------------------------------------------------ from the screen

    fun available(owner: Any, s: Surface, width: Int, height: Int, dpi: Int) {
        val previous = surface
        val holder = when {
            surfaceOwner == null -> SurfaceHolder.NONE
            surfaceOwner === owner -> SurfaceHolder.SAME_OWNER
            else -> SurfaceHolder.OTHER_OWNER
        }
        // The catalog's version, not a fresh read: this runs at every surface, and a stale one only restarts an updated app until the next scan.
        val sizedOnce = TemplateQuirks.mapSizedOnce(info.packageName, info.versionCode)
        for (step in surfaceCalls(holder, previous?.size(), SurfaceSize(width, height, dpi), surfaceGoneSent, sizedOnce)) when (step) {
            SurfaceCall.RELEASE_OTHER_OWNER -> release()
            // The same surface at a new size (the map area resized: a card opened, the dashboard's map
            // card going full screen): gone first, so an app that sizes its renderer once per surface builds it afresh.
            // (The rule only gives this step with a previous surface.)
            SurfaceCall.DESTROY_OLD -> sayGone()
            SurfaceCall.KEEP_NEW -> { surfaceOwner = owner; surface = SurfaceContainer(s, width, height, dpi) }
            SurfaceCall.SEND_NEW -> send()
            // Hidden and told its surface is gone: the new one is sent when it's shown (CarAppConnection.applyVisibility).
            SurfaceCall.HOLD_UNTIL_SHOWN -> surfaceGoneSent = true
            // Once the size settles (a divider dragged sends many): a split pane resized live would restart it at every step.
            SurfaceCall.RESIZE_CHECK -> {
                main.removeCallbacks(sizeCheck)
                main.postDelayed(sizeCheck, RESIZE_SETTLE_MS)
            }
        }
    }

    private fun SurfaceContainer.size() = SurfaceSize(width, height, dpi)

    private fun checkSize() {
        val wait = resizeWaits(env.tryingLayouts, resizeWaited)
        resizeWaited = env.tryingLayouts
        if (wait) { main.postDelayed(sizeCheck, RESIZE_SETTLE_MS); return }
        val now = surface ?: return
        val first = sessionSurfaceSize ?: return
        onSizeSettled(first, now.size())
    }

    fun destroyed(owner: Any) {
        if (surfaceOwner !== owner) return
        val container = surface
        surfaceOwner = null
        surface = null
        val alreadyGone = surfaceGoneSent
        surfaceGoneSent = false
        val cb = surfaceCallback ?: return
        // The app was told when it was hidden: not a second time for the same surface.
        if (container == null || alreadyGone) return
        // The surface goes once this returns: wait for the app to have let go of it. An app still
        // drawing on it then (Blitzer.de, its render thread) aborts with "no surface".
        val answered = CountDownLatch(1)
        calls.call("onSurfaceDestroyed", answered = answered) { cb.onSurfaceDestroyed(Bundleable.create(container), it) }
        answered.await(SURFACE_RELEASE_WAIT_MS, TimeUnit.MILLISECONDS)
    }

    /** Takes the surface back from whoever holds it, the way it goes when they give it up. */
    fun release() {
        surfaceOwner?.let { destroyed(it) }
    }

    fun setVisibleArea(r: Rect) {
        if (r == visibleArea) return
        visibleArea = Rect(r)
        val cb = surfaceCallback ?: return
        if (surface != null) calls.call("onVisibleAreaChanged") { cb.onVisibleAreaChanged(r, it) }
    }

    fun setStableArea(r: Rect) {
        if (r == stableArea) return
        stableArea = Rect(r)
        val cb = surfaceCallback ?: return
        if (surface != null) calls.call("onStableAreaChanged") { cb.onStableAreaChanged(r, it) }
    }

    fun scroll(dx: Float, dy: Float) = surfaceCallback?.let { runCatching { it.onScroll(dx, dy) } }
    fun fling(vx: Float, vy: Float) = surfaceCallback?.let { runCatching { it.onFling(vx, vy) } }
    fun scale(fx: Float, fy: Float, factor: Float) = surfaceCallback?.let { runCatching { it.onScale(fx, fy, factor) } }
    fun click(x: Float, y: Float) = surfaceCallback?.let { runCatching { it.onClick(x, y) } }

    // ------------------------------------------------------------------ to the app

    /** Gives the app the surface and its areas, if it asked for one and there is one. */
    fun send() {
        val cb = surfaceCallback ?: return
        val container = surface ?: return
        calls.call("onSurfaceAvailable") { cb.onSurfaceAvailable(Bundleable.create(container), it) }
        surfaceGoneSent = false
        if (sessionSurfaceSize == null) sessionSurfaceSize = container.size()
        visibleArea?.let { r -> calls.call("onVisibleAreaChanged") { cb.onVisibleAreaChanged(r, it) } }
        stableArea?.let { r -> calls.call("onStableAreaChanged") { cb.onStableAreaChanged(r, it) } }
    }

    /** Tells the app its surface is gone while the screen still has it. */
    fun sayGone() {
        val container = surface ?: return
        surfaceCallback?.let { cb -> calls.call("onSurfaceDestroyed") { cb.onSurfaceDestroyed(Bundleable.create(container), it) } }
    }

    /** [sayGone] to an app about to stop: not said again for this surface, which it gets anew when it is shown. */
    fun sayGoneUntilShown() {
        if (!hasSurface || !hasCallback) return
        surfaceGoneSent = true
        sayGone()
    }

    private companion object {
        /** How long a map surface waits for its app to let go of it before it goes anyway. */
        const val SURFACE_RELEASE_WAIT_MS = 500L
        /** How long a new map size has to hold before an app that sizes its map once is restarted. */
        const val RESIZE_SETTLE_MS = 400L
    }
}
