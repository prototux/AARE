package net.prototux.aare.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import net.prototux.aare.DiagLog
import net.prototux.aare.permissions.Capability
import net.prototux.aare.service.ProjectionService

/**
 * Takes the screen-capture consent back with nothing to tap, after an update or a restart took it
 * with the service. Started only when Android gives the consent without asking
 * ([CaptureMethods.consentWithoutAsking]), so its dialog opens and closes by itself. Draws nothing.
 */
class CaptureConsentActivity : ComponentActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) ProjectionService.giveAudioConsent(this, r.resultCode, data)
        else DiagLog.add("car audio: the screen-capture consent wasn't given back by itself")
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        started = true
        val intent = Capability.SCREEN_CAPTURE.fixIntent(this) ?: return finish()
        consent.launch(intent)
    }

    companion object {
        /**
         * It started, once per process: a consent refused or lost then stays for the user to give again.
         * Set when it runs, not when it's asked for: Android may drop a start from the background
         * without a word, and opening AARE must still try.
         */
        private var started = false

        /**
         * Takes the consent back if it's missing, car audio would use it, and Android gives it without
         * asking. [from]: why, for the log. Returns whether it was started.
         */
        fun takeBackIfSilent(context: Context, consentHeld: Boolean, from: String): Boolean {
            if (started || consentHeld || !CaptureMethods.silentConsentWanted(context)) return false
            DiagLog.add("car audio: Android gives the screen-capture consent without asking, taking it back ($from)")
            return runCatching {
                context.startActivity(Intent(context, CaptureConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { DiagLog.add("car audio: couldn't take the consent back (${it.message}); opening AARE does") }.isSuccess
        }
    }
}
