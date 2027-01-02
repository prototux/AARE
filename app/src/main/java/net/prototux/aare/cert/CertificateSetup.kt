package net.prototux.aare.cert

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import java.io.IOException
import java.util.Date
import kotlin.concurrent.thread

/**
 * The setup's certificate step: downloads the latest certificate and turns the automatic update on, only when the
 * user asks. Process-wide, so that leaving the screen neither loses the download nor starts a second one.
 */
object CertificateSetup {
    private const val TAG = "AareCertSetup"

    sealed interface Download {
        data object Idle : Download
        data object Running : Download
        /** [message]: why, as a string resource. */
        data class Failed(val message: Int) : Download
        /** Valid until [notAfter]; shown until [acknowledge]. */
        data class Done(val notAfter: Date) : Download
    }

    private val _download = MutableStateFlow<Download>(Download.Idle)
    val download: StateFlow<Download> = _download.asStateFlow()

    /** Main thread. */
    fun start(context: Context) {
        if (_download.value == Download.Running) return
        _download.value = Download.Running
        val app = context.applicationContext
        thread(isDaemon = true, name = "aare-cert-setup") {
            _download.value = runCatching { fetch(app) }.getOrElse { e ->
                Log.w(TAG, "certificate download", e)
                DiagLog.add("certificate download failed: ${e.message}")
                Download.Failed(failure(e))
            }
        }
    }

    fun acknowledge() {
        _download.value = Download.Idle
    }

    private fun fetch(context: Context): Download {
        val certs = CertificateStore(context)
        val entry = certs.importDownloaded(CertificateDownload.fetch())
        val settings = Settings(context)
        // Offered first on the next connection.
        settings.link.certificateIndex = certs.indexOf(entry.name)
        settings.app.certAutoUpdate = true
        // Just asked: the daily check starts tomorrow.
        settings.app.certUpdateLastCheckMs = System.currentTimeMillis()
        CertificateUpdates.refresh(context)
        // An expired one leaves the step open: say why rather than "ready".
        return if (entry.notAfter.after(Date())) Download.Done(entry.notAfter) else Download.Failed(R.string.cert_setup_failed_expired)
    }

    internal fun failure(e: Throwable): Int = when (e) {
        is CertificateDownload.Unavailable -> R.string.cert_setup_failed_gone
        is CertificateDownload.Invalid -> R.string.cert_setup_failed_rejected
        is IOException -> R.string.cert_setup_failed_network
        else -> R.string.cert_setup_failed
    }
}
