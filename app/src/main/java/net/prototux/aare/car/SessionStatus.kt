package net.prototux.aare.car

import aap_protobuf.service.control.message.NavFocusTypeOuterClass.NavFocusType
import aap_protobuf.service.mediaplayback.message.MediaPlaybackMetadataOuterClass.MediaPlaybackMetadata
import aap_protobuf.service.mediaplayback.message.MediaPlaybackStatusOuterClass.MediaPlaybackStatus
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.google.protobuf.ByteString
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.channels.MediaPlaybackChannel
import net.prototux.aare.aap.channels.NavigationStatusChannel
import net.prototux.aare.aap.channels.PhoneStatusChannel
import net.prototux.aare.notify.PhoneGuidance

/** What a [CarSession] tells the car to show by itself: the route, what plays, calls, signal and battery. */
internal class SessionStatus(shared: SessionShared) : SessionPart(shared) {

    var navStatus: NavigationStatusChannel? = null
    var playback: MediaPlaybackChannel? = null
    var phoneStatus: net.prototux.aare.aap.channels.PhoneStatusChannel? = null
    /** Calls, signal, battery and call availability to the car (from onRunning). */
    @Volatile var phoneBridge: PhoneStatusBridge? = null

    /** Set by [pauseMediaBeforeRelease]: the car gets no more playback status (main thread). */
    var mediaReleasing = false

    private var navBridge: NavStatusBridge? = null
    private val turnIcons = TurnIcons()
    // Guarded by navLock: trips, phone guidance and onRunning come from different threads.
    private val navLock = Any()
    private var hostedGuiding = false
    private var phoneGuiding = false
    /**
     * A route started and the car wasn't asked for projected nav focus yet. Once per route: a
     * driver who switched to the car's own navigation mid-route isn't overridden at every update,
     * but the next route asks again.
     */
    private var navFocusPending = false
    /** The car was asked for projected nav focus and hasn't been given it back yet. */
    private var navFocusProjected = false

    /** A hosted app's trip or a phone app's guidance started, changed or ended. */
    private fun guidanceChanged(hosted: Boolean, guiding: Boolean) {
        val handBack: Boolean
        synchronized(navLock) {
            val was = hostedGuiding || phoneGuiding
            if (hosted) hostedGuiding = guiding else phoneGuiding = guiding
            val now = hostedGuiding || phoneGuiding
            if (now && !was) navFocusPending = true
            else if (!now) navFocusPending = false
            // When projected navigation stops, give nav focus back to the
            // car, or its own navigation may stay suppressed after the route.
            handBack = !now && navFocusProjected
            if (handBack) navFocusProjected = false
        }
        if (handBack && aap.state == AapSession.State.RUNNING) aap.requestNavFocus(NavFocusType.NAV_FOCUS_NATIVE)
        requestNavFocus()
    }

    private fun requestNavFocus() {
        synchronized(navLock) {
            if (!navFocusPending || aap.state != AapSession.State.RUNNING) return
            navFocusPending = false
            navFocusProjected = true
        }
        aap.requestNavFocus(NavFocusType.NAV_FOCUS_PROJECTED)
    }

    private fun turnImage(m: androidx.car.app.navigation.model.Maneuver, w: Int, h: Int): ByteArray? {
        val icon = m.icon ?: return null
        val img = runtime.icons.load(icon, maxOf(w, h), runtime.ui.tripPackage) ?: return null
        val bmp = Bitmap.createScaledBitmap(img.asAndroidBitmapCompat(), w, h, true)
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun png(bmp: Bitmap, w: Int, h: Int): ByteArray? = runCatching {
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }.getOrNull()

    private fun startPlaybackStatus() {
        val ch = playback ?: return
        scope.launch {
            var lastTrack: List<Any?>? = null
            var lastArt: Bitmap? = null
            media.playback.collectLatest { p ->
                if (p == null || mediaReleasing) return@collectLatest
                // Not just the title: the art (often loaded after the rest), the artist or the
                // duration can come in a later update of the same track. The art compares by
                // content: a platform session hands out a new Bitmap on every update, and the
                // PNG must be made once per cover, not on every play, pause or seek (it's slower
                // to encode than JPEG, which is no longer accepted here).
                val track = listOf(p.title, p.artist, p.album, p.durationMs)
                if (track != lastTrack || !sameArt(lastArt, p.art)) {
                    lastTrack = track
                    lastArt = p.art
                    val meta = fillMediaMetadata(MediaPlaybackMetadata.newBuilder(), p)
                    p.art?.let { art -> meta.setAlbumArt(ByteString.copyFrom(CarImage.toCarPng(art))) }
                    ch.metadata(meta.build())
                }
                ch.status(MediaPlaybackStatus.newBuilder()
                    .setState(if (p.playing) MediaPlaybackStatus.State.PLAYING else MediaPlaybackStatus.State.PAUSED)
                    .setMediaSource(runtime.ui.app(runtime.ui.activeMediaAppId)?.label ?: p.packageName)
                    .setPlaybackSeconds((p.positionMs / 1000).toInt().coerceAtLeast(0))
                    .build())
            }
        }
    }

    private fun sameArt(a: Bitmap?, b: Bitmap?): Boolean = a === b ||
        (a != null && b != null && a.width == b.width && a.height == b.height && runCatching { a.sameAs(b) }.getOrDefault(false))

    /** A hosted app's trip changed or ended (null). */
    fun onTrip(trip: androidx.car.app.navigation.model.Trip?) {
        guidanceChanged(hosted = true, guiding = trip != null)
        navBridge?.update(trip)
    }

    /** A phone app's guidance, from its notification, changed or ended (null). */
    fun onPhoneGuidance(guidance: PhoneGuidance?) {
        guidanceChanged(hosted = false, guiding = guidance != null)
        navBridge?.updatePhone(guidance)
    }

    /** The session runs: the route, if there is one. */
    fun startRoute() {
        navStatus?.let { navBridge = NavStatusBridge(it, { m, w, h -> turnImage(m, w, h) }, ::png, turnIcons::png) }
        navBridge?.updatePhone(runtime.ui.phoneGuidance)
        // A route that started before the session was running still gets the focus.
        requestNavFocus()
    }

    /** What plays, and the phone's calls, signal and battery. */
    fun startPlaybackAndPhone() {
        startPlaybackStatus()
        phoneBridge = PhoneStatusBridge(context, aap, phoneStatus).also { it.start() }
    }

    fun stop() {
        phoneBridge?.stop(); phoneBridge = null
    }
}

private fun androidx.compose.ui.graphics.ImageBitmap.asAndroidBitmapCompat(): Bitmap = asAndroidBitmap()
