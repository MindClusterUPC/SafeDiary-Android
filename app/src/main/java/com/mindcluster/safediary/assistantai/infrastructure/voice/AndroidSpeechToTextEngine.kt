package com.mindcluster.safediary.assistantai.infrastructure.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.mindcluster.safediary.assistantai.domain.model.DictationError

/**
 * Android SpeechRecognizer adapter for live Voice-to-Text dictation in the chat composer.
 * All SpeechRecognizer calls run on the main Looper as required by Android.
 */
class AndroidSpeechToTextEngine(
    context: Context
) : SpeechToTextEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var listener: SpeechToTextListener? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false

    override fun isAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    override fun setListener(listener: SpeechToTextListener?) {
        this.listener = listener
    }

    override fun startListening(localeTag: String) {
        runOnMain {
            if (!isAvailable()) {
                listener?.onError(DictationError.RECOGNIZER_UNAVAILABLE)
                return@runOnMain
            }
            ensureRecognizer()
            val intent = buildRecognizerIntent(localeTag)
            isListeningActive = true
            try {
                speechRecognizer?.startListening(intent)
            } catch (_: SecurityException) {
                isListeningActive = false
                listener?.onError(DictationError.PERMISSION_DENIED)
            } catch (_: Exception) {
                recreateRecognizer()
                isListeningActive = false
                listener?.onError(DictationError.AUDIO_ERROR)
            }
        }
    }

    override fun stopListening() {
        runOnMain {
            if (!isListeningActive) return@runOnMain
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                isListeningActive = false
            }
        }
    }

    override fun cancel() {
        runOnMain {
            isListeningActive = false
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    override fun release() {
        runOnMain {
            listener = null
            isListeningActive = false
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(createRecognitionListener())
        }
    }

    private fun recreateRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        ensureRecognizer()
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (!isListeningActive) return
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            listener?.onRmsChanged(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            listener?.onRmsChanged(0f)
        }

        override fun onError(error: Int) {
            if (!isListeningActive) return
            isListeningActive = false
            listener?.onRmsChanged(0f)

            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    listener?.onError(DictationError.NO_SPEECH)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    listener?.onError(DictationError.PERMISSION_DENIED)
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    listener?.onError(DictationError.AUDIO_ERROR)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> {
                    recreateRecognizer()
                    listener?.onError(DictationError.AUDIO_ERROR)
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    listener?.onError(DictationError.NETWORK_ERROR)
                }
                else -> {
                    listener?.onError(DictationError.AUDIO_ERROR)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            if (!isListeningActive) return
            isListeningActive = false
            listener?.onRmsChanged(0f)
            val best = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (best.isBlank()) {
                listener?.onError(DictationError.NO_SPEECH)
            } else {
                listener?.onFinalResult(best)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isListeningActive) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                listener?.onPartialResult(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun buildRecognizerIntent(localeTag: String): Intent {
        val bcp47 = if (localeTag.startsWith("en", ignoreCase = true)) "en-US" else "es-PE"
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, bcp47)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }
}
