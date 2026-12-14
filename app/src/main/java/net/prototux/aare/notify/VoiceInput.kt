package net.prototux.aare.notify

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Dictation through the phone's own recognition service (the one Android Auto uses), for the
 * hands-free reply: the driver speaks, the recognizer turns it into text, AARE repeats it aloud
 * and asks before sending.
 *
 * Everything must run on the main thread: [SpeechRecognizer] is a main-thread API.
 */
internal class VoiceInput(context: Context) {
    private val context = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var onText: ((String) -> Unit)? = null
    private var onFail: ((Int) -> Unit)? = null

    /** Whether the phone has a recognition service at all: without one, dictation can't work. */
    val available: Boolean
        get() = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun start(onText: (String) -> Unit, onError: (Int) -> Unit) {
        this.onText = onText
        this.onFail = onError
        stop()
        if (!available) {
            onError(ERROR_NO_SERVICE)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onError(ERROR_NO_PERMISSION)
            return
        }
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (r == null) {
            onError(ERROR_NO_SERVICE)
            return
        }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                Log.i(TAG, "recognition error $error")
                val e = onFail
                release()
                e?.invoke(error)
            }

            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                val t = onText
                val e = onFail
                release()
                if (heard.isEmpty()) e?.invoke(SpeechRecognizer.ERROR_NO_MATCH) else t?.invoke(heard)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching { r.startListening(intent()) }.onFailure {
            Log.i(TAG, "startListening failed", it)
            release()
            onError(ERROR_NO_SERVICE)
        }
    }

    /** Stops listening and frees the recognizer (safe to call when it isn't running). */
    fun stop() {
        val r = recognizer ?: return
        runCatching { r.cancel() }
        release()
    }

    private fun release() {
        recognizer?.let { r -> runCatching { r.destroy() } }
        recognizer = null
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // End the utterance soon after the driver stops talking, without the service's long tail.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
    }

    companion object {
        private const val TAG = "AareVoice"

        /** Not an Android code: the phone has no recognition service. */
        const val ERROR_NO_SERVICE = -100
        /** Not an Android code: AARE has no microphone permission. */
        const val ERROR_NO_PERMISSION = -101
    }
}
