package com.mindcluster.safediary.assistantai.infrastructure.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.mindcluster.safediary.assistantai.domain.model.VoiceErrorReason
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android SpeechRecognizer + TextToSpeech adapter designed for uninterrupted ChatGPT-style voice loops.
 * All SpeechRecognizer calls are marshaled onto the main Looper as required by the Android framework.
 */
class AndroidVoiceEngine(
    context: Context
) : VoiceEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    private var listener: VoiceEngineListener? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false

    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: Pair<String, String>? = null
    private var lastTtsLocaleTag: String? = null
    private val speechGeneration = AtomicInteger(0)
    private var remainingUtterancesInBatch = 0
    private var ttsStartedDispatched = false
    private var audioFocusRequest: AudioFocusRequest? = null

    init {
        initTts()
    }

    override fun isRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    override fun setListener(listener: VoiceEngineListener?) {
        this.listener = listener
    }

    override fun startListening(localeTag: String) {
        runOnMain {
            if (!isRecognitionAvailable()) {
                listener?.onRecognitionError(VoiceErrorReason.RECOGNIZER_UNAVAILABLE)
                return@runOnMain
            }
            abandonAudioFocus()
            ensureRecognizer()
            val intent = buildRecognizerIntent(localeTag)
            isListeningActive = true
            try {
                speechRecognizer?.startListening(intent)
            } catch (_: SecurityException) {
                isListeningActive = false
                listener?.onRecognitionError(VoiceErrorReason.PERMISSION_DENIED)
            } catch (_: Exception) {
                recreateRecognizer()
                isListeningActive = false
                listener?.onSilentTimeout()
            }
        }
    }

    override fun stopListening() {
        runOnMain {
            isListeningActive = false
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
                // Ignore recognizer cancel errors during teardown.
            }
        }
    }

    override fun speak(text: String, localeTag: String) {
        runOnMain {
            val clean = SpeechTextSanitizer.sanitizeForSpeech(text)
            val chunks = SpeechTextSanitizer.splitIntoUtterances(clean)
            if (chunks.isEmpty()) {
                listener?.onTtsFinished()
                return@runOnMain
            }

            if (!ttsReady || textToSpeech == null) {
                pendingSpeech = text to localeTag
                if (textToSpeech == null) initTts()
                return@runOnMain
            }

            speakChunks(chunks, localeTag)
        }
    }

    override fun stopSpeaking() {
        runOnMain {
            pendingSpeech = null
            speechGeneration.incrementAndGet()
            remainingUtterancesInBatch = 0
            ttsStartedDispatched = false
            try {
                textToSpeech?.stop()
            } catch (_: Exception) {
                // Ignore stop errors.
            }
            abandonAudioFocus()
        }
    }

    override fun release() {
        runOnMain {
            listener = null
            isListeningActive = false
            pendingSpeech = null
            speechGeneration.incrementAndGet()
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null

            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            }
            textToSpeech = null
            ttsReady = false
            abandonAudioFocus()
        }
    }

    private fun speakChunks(chunks: List<String>, localeTag: String) {
        val tts = textToSpeech ?: run {
            listener?.onTtsError()
            return
        }

        configureTtsVoice(tts, localeTag)
        requestTransientAudioFocus()

        val generation = speechGeneration.incrementAndGet()
        remainingUtterancesInBatch = chunks.size
        ttsStartedDispatched = false

        chunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = "${generation}_${index}"
            val result = tts.speak(chunk, queueMode, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                abandonAudioFocus()
                listener?.onTtsError()
                return
            }
        }
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(appContext) { status ->
            runOnMain {
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    textToSpeech?.setSpeechRate(1.02f)
                    textToSpeech?.setPitch(1.0f)
                    textToSpeech?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    attachTtsProgressListener()
                    pendingSpeech?.let { (text, locale) ->
                        pendingSpeech = null
                        val clean = SpeechTextSanitizer.sanitizeForSpeech(text)
                        val chunks = SpeechTextSanitizer.splitIntoUtterances(clean)
                        if (chunks.isNotEmpty()) {
                            speakChunks(chunks, locale)
                        } else {
                            listener?.onTtsFinished()
                        }
                    }
                } else {
                    ttsReady = false
                    if (pendingSpeech != null) {
                        pendingSpeech = null
                        listener?.onTtsError()
                    }
                }
            }
        }
    }

    private fun attachTtsProgressListener() {
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val gen = parseGeneration(utteranceId)
                if (gen != speechGeneration.get()) return
                runOnMain {
                    if (gen == speechGeneration.get() && !ttsStartedDispatched) {
                        ttsStartedDispatched = true
                        listener?.onTtsStarted()
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                val gen = parseGeneration(utteranceId)
                runOnMain {
                    if (gen != speechGeneration.get()) return@runOnMain
                    remainingUtterancesInBatch = (remainingUtterancesInBatch - 1).coerceAtLeast(0)
                    if (remainingUtterancesInBatch == 0) {
                        abandonAudioFocus()
                        listener?.onTtsFinished()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleTtsFailure(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleTtsFailure(utteranceId)
            }

            private fun handleTtsFailure(utteranceId: String?) {
                val gen = parseGeneration(utteranceId)
                runOnMain {
                    if (gen != speechGeneration.get()) return@runOnMain
                    abandonAudioFocus()
                    listener?.onTtsError()
                }
            }
        })
    }

    private fun parseGeneration(utteranceId: String?): Int =
        utteranceId?.substringBefore('_')?.toIntOrNull() ?: -1

    private fun configureTtsVoice(tts: TextToSpeech, localeTag: String) {
        if (lastTtsLocaleTag == localeTag) return
        val locale = resolveLocale(localeTag)
        tts.language = locale
        val bestVoice = runCatching { selectBestVoice(tts, locale) }.getOrNull()
        if (bestVoice != null) {
            tts.voice = bestVoice
        }
        lastTtsLocaleTag = localeTag
    }

    private fun selectBestVoice(tts: TextToSpeech, targetLocale: Locale): Voice? {
        val voices = tts.voices.orEmpty()
        return voices
            .filter { voice ->
                voice.locale.language.equals(targetLocale.language, ignoreCase = true) &&
                    !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .maxByOrNull { voice ->
                var score = voice.quality
                if (!voice.isNetworkConnectionRequired) score += 200
                if (voice.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 100
                score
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
            // Android SpeechRecognizer typically reports rmsdB in [-2f, 10f].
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
                    listener?.onSilentTimeout()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> {
                    recreateRecognizer()
                    listener?.onSilentTimeout()
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    listener?.onRecognitionError(VoiceErrorReason.PERMISSION_DENIED)
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    listener?.onRecognitionError(VoiceErrorReason.AUDIO_ERROR)
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    listener?.onRecognitionError(VoiceErrorReason.NETWORK_OR_AI_ERROR)
                }
                else -> {
                    listener?.onSilentTimeout()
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
                listener?.onSilentTimeout()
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
        }
    }

    private fun resolveLocale(localeTag: String): Locale =
        if (localeTag.startsWith("en", ignoreCase = true)) {
            Locale.US
        } else {
            Locale.forLanguageTag("es-419")
        }

    private fun requestTransientAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
            audioFocusRequest = request
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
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
