package net.prototux.aare.service

import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import kotlinx.coroutines.flow.update
import net.prototux.aare.mirror.PhoneMirror

/**
 * The screen-capture consent, for the phone's sound in the car and for the phone's screen. It lives
 * as long as the service, which stays for it between drives: it can't be given again silently.
 */
internal class CaptureConsent(
    shared: ServiceShared,
    /** Makes the service a media-projection foreground service. */
    private val goForeground: () -> Unit,
    /** It was given or taken back: a running session has to know. */
    private val onChanged: () -> Unit,
) : ServicePart(shared) {
    var projection: MediaProjection? = null
        private set

    val held: Boolean get() = projection != null

    fun accept(resultCode: Int, data: Intent) {
        // The service must be a media-projection foreground service before taking the token.
        goForeground()
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        projection?.stop()
        val granted = runCatching { mpm.getMediaProjection(resultCode, data) }.onFailure { log("audio capture: ${it.message}") }.getOrNull()
        projection = granted
        granted?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // The consent given again stops the one before, and its stop arrives after the new one is in
                // place: only this consent's own end counts, or the new one would be dropped with it.
                if (projection !== granted) return
                projection = null
                PhoneMirror.release()
                state.update { it.copy(audioCapture = false) }
                log("car audio: screen-capture consent stopped")
                onChanged()
                if (destroyed) return
                notifications.showOngoing(state.value.status)
                // The consent was what kept an unconnected service alive.
                scheduleIdleStop()
            }
        }, main)
        state.update { it.copy(audioCapture = projection != null) }
        log(if (projection != null) "car audio enabled" else "car audio not enabled")
        // A car may already be connected, its audio channels set up without the consent.
        onChanged()
        notifications.showOngoing(state.value.status)
    }

    fun close() {
        projection?.stop()
    }
}
