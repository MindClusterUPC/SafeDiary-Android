package com.mindcluster.safediary.assistantai.presentation.viewmodels

import com.mindcluster.safediary.assistantai.domain.model.DictationError
import com.mindcluster.safediary.assistantai.domain.model.VoiceDictationState
import com.mindcluster.safediary.assistantai.infrastructure.voice.SpeechToTextEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.SpeechToTextListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Coordinates live Voice-to-Text dictation into the chat text field, merging streamed
 * partial/final transcripts cleanly onto any pre-existing text.
 */
class VoiceDictationController(
    private val engine: SpeechToTextEngine,
    private val localeProvider: () -> String,
    private val onTranscriptUpdated: (String) -> Unit
) : SpeechToTextListener {

    private val _state = MutableStateFlow(VoiceDictationState())
    val state: StateFlow<VoiceDictationState> = _state.asStateFlow()

    private var baseText: String = ""

    init {
        engine.setListener(this)
    }

    fun start(existingInput: String) {
        if (!engine.isAvailable()) {
            _state.value = VoiceDictationState(
                isListening = false,
                rmsLevel = 0f,
                error = DictationError.RECOGNIZER_UNAVAILABLE
            )
            return
        }

        baseText = existingInput.trimEnd()
        _state.value = VoiceDictationState(
            isListening = true,
            rmsLevel = 0f,
            error = null
        )
        engine.startListening(localeProvider())
    }

    fun stop() {
        engine.stopListening()
        _state.update {
            it.copy(
                isListening = false,
                rmsLevel = 0f
            )
        }
    }

    fun cancel() {
        engine.cancel()
        _state.update {
            it.copy(
                isListening = false,
                rmsLevel = 0f
            )
        }
    }

    fun onPermissionDenied() {
        _state.value = VoiceDictationState(
            isListening = false,
            rmsLevel = 0f,
            error = DictationError.PERMISSION_DENIED
        )
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun release() {
        engine.cancel()
        engine.release()
        _state.value = VoiceDictationState()
    }

    override fun onRmsChanged(normalizedLevel: Float) {
        if (!_state.value.isListening) return
        _state.update { it.copy(rmsLevel = normalizedLevel.coerceIn(0f, 1f)) }
    }

    override fun onPartialResult(text: String) {
        val trimmed = text.trim()
        if (!_state.value.isListening || trimmed.isEmpty()) return
        onTranscriptUpdated(mergeWithBase(trimmed))
    }

    override fun onFinalResult(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onTranscriptUpdated(mergeWithBase(trimmed))
        }
        _state.value = VoiceDictationState(
            isListening = false,
            rmsLevel = 0f,
            error = null
        )
    }

    override fun onError(error: DictationError) {
        _state.value = VoiceDictationState(
            isListening = false,
            rmsLevel = 0f,
            error = error
        )
    }

    private fun mergeWithBase(transcript: String): String =
        if (baseText.isEmpty()) transcript else "$baseText $transcript"
}
