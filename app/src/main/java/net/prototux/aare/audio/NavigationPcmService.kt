package net.prototux.aare.audio

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import net.prototux.aare.DiagLog

/**
 * Bound only by the Waze APK we patch. It forwards the recorded guidance voice the app already
 * produces into the car's Android Auto guidance channel, without any screen or audio capture.
 */
class NavigationPcmService : Service() {
    private val binder = object : INavigationPcm.Stub() {
        override fun start(token: String, sampleRate: Int, channelCount: Int) {
            requireWaze()
            if (token != NavigationPcmBridge.TOKEN) throw SecurityException("bad navigation PCM token")
            if (sampleRate <= 0 || channelCount <= 0) throw IllegalArgumentException("bad PCM format")
            NavigationPcmBridge.format(sampleRate, channelCount)
            DiagLog.add("navigation voice: Waze guidance PCM connected ($sampleRate Hz, $channelCount ch)")
        }

        override fun feed(pcm: ByteArray?) {
            requireWaze()
            if (pcm != null) NavigationPcmBridge.feed(pcm)
        }

        override fun promptDone() {
            requireWaze()
            // The source stays silent after the prompt, so the car keeps the channel reusable.
            DiagLog.add("navigation voice: Waze guidance prompt delivered")
        }
    }

    private fun requireWaze() {
        val uid = Binder.getCallingUid()
        val packages = packageManager.getPackagesForUid(uid)
        if (packages == null || "com.waze" !in packages) {
            throw SecurityException("navigation PCM is only available to the patched Waze")
        }
    }

    override fun onCreate() {
        super.onCreate()
        DiagLog.add("navigation voice: Waze PCM service created")
    }

    override fun onBind(intent: Intent?): IBinder {
        DiagLog.add("navigation voice: Waze PCM service bound by ${intent?.`package` ?: "?"}")
        return binder
    }

    override fun onDestroy() {
        DiagLog.add("navigation voice: Waze PCM service destroyed")
        super.onDestroy()
    }
}
