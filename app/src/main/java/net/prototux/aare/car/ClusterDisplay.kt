package net.prototux.aare.car

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import net.prototux.aare.host.CarAppClusterScreen
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.link.CarScreen
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer
import net.prototux.aare.ui.car.ClusterTurnCard
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.video.ProjectionDisplay
import net.prototux.aare.video.VideoEncoder

/**
 * The instrument cluster's own video, for head units that offer a cluster display (a second
 * video sink with display_type CLUSTER): the navigation app's cluster session when it has one
 * (FEATURE_CLUSTER), otherwise AARE's turn card (next maneuver, distance, road, arrival).
 */
class ClusterDisplay(private val context: Context, private val runtime: CarRuntime) : CarScreenListener {
    private val main = Handler(Looper.getMainLooper())
    /** The cluster's screen, which tells this object what the car says. */
    var screen: CarScreen? = null
    private var encoder: VideoEncoder? = null
    private var display: ProjectionDisplay? = null
    /** A cluster encoder that keeps failing goes dark instead of restarting forever. */
    private val restarts = RestartLimiter(SessionVideo.MAX_RESTARTS, SessionVideo.RESTART_WINDOW_MS)

    // The cluster usually offers one configuration: take the smallest, it's a small screen. It stays
    // on H.264 (universally decoded, and bandwidth is a non-issue on a tiny screen); only the main
    // display matches newer codecs.
    override fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>): Int =
        VideoChoice.videoCandidates(offers, preferred, VideoCodecKind.H264, TAG).minByOrNull { offers[it].height } ?: 0

    override fun onVideoStart(offer: VideoOffer) {
        main.post { runCatching { start(offer) }.onFailure { Log.w(TAG, "cluster video", it) } }
    }

    override fun onVideoFocus(projected: Boolean) {
        main.post {
            encoder?.setSuspended(!projected)
            if (projected) onKeyFrameNeeded()
        }
    }

    override fun onKeyFrameNeeded() {
        encoder?.requestKeyFrame()
        // The encoder repeats a still picture for a moment only, and this one is often still.
        display?.invalidate()
    }

    private fun start(offer: VideoOffer) {
        stop()
        val ch = screen ?: return
        val w = offer.width
        val h = offer.height
        val fps = offer.fps
        val dpi = if (offer.density > 0) offer.density else VideoChoice.defaultDensity(minOf(w, h))
        Log.i(TAG, "cluster video ${w}x$h@$fps ${dpi}dpi")
        // lateinit: the sink below needs to know whether its encoder is still the current one.
        lateinit var enc: VideoEncoder
        enc = VideoEncoder(w, h, fps, sink = object : VideoEncoder.Sink {
            override fun onCodecConfig(data: ByteArray, offset: Int, length: Int) = ch.sendCodecConfig(data, offset, length)
            override fun onFrame(data: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean) =
                ch.sendFrame(data, offset, length, ptsUs, keyFrame) { encoder?.recycle(it) }
            override fun onError(e: Exception) {
                Log.e(TAG, "cluster encoder failed, restarting", e)
                main.post {
                    // Stopped (the session ended), or this encoder was already replaced.
                    if (encoder !== enc) return@post
                    // A cluster that can't restart goes dark; the main display carries on.
                    if (!restarts.allow()) { Log.w(TAG, "cluster encoder keeps failing, leaving it dark"); stop(); return@post }
                    runCatching { start(offer) }.onFailure { Log.w(TAG, "cluster video restart", it); stop() }
                }
            }
        })
        enc.start()
        encoder = enc
        // Assigned before show(), so that a failing show() still has stop() release the display.
        val pd = ProjectionDisplay(context, w, h, dpi, enc.inputSurface) { Content() }
        display = pd
        pd.show()
    }

    @Composable
    private fun Content() {
        val ui = runtime.ui
        // The main screen's theme and day/night colours, so the two screens match.
        CarTheme(night = ui.night, theme = ui.theme) {
            // carBackdrop: a glass theme's background is transparent, its gradient drawn behind it.
            Box(Modifier.fillMaxSize().carBackdrop().background(MaterialTheme.colorScheme.background)) {
                val nav = ui.app(ui.activeNavAppId)
                val conn = nav?.takeIf { ui.trip != null }?.let { runtime.clusterConnection(it) }
                if (conn != null) CarAppClusterScreen(conn, runtime, Modifier.fillMaxSize())
                else ClusterTurnCard(ui, runtime, Modifier.fillMaxSize())
            }
        }
    }

    fun stop() {
        display?.release(); display = null
        encoder?.stop(); encoder = null
    }

    private companion object {
        const val TAG = "AareCluster"
    }
}
