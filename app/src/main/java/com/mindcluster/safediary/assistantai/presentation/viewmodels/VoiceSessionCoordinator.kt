package com.mindcluster.safediary.assistantai.presentation.viewmodels

import com.mindcluster.safediary.assistantai.application.commands.OfflineException
import com.mindcluster.safediary.assistantai.application.commands.VoiceReplyOutcome
import com.mindcluster.safediary.assistantai.domain.model.VoiceErrorReason
import com.mindcluster.safediary.assistantai.domain.model.VoicePhase
import com.mindcluster.safediary.assistantai.domain.model.VoiceUiState
import com.mindcluster.safediary.assistantai.infrastructure.voice.VoiceEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.VoiceEngineListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates the hands-free ChatGPT-style conversational loop:
 * LISTENING -> THINKING -> SPEAKING -> (postTtsDelayMs) -> LISTENING,
 * with silent timeout recovery, instant barge-in interruption, and mute/error recovery.
 */
class VoiceSessionCoordinator(
    private val voiceEngine: VoiceEngine,
    private val scope: CoroutineScope,
    private val localeProvider: () -> String,
    private val sendVoiceTurn: suspend (String) -> Result<VoiceReplyOutcome>,
    private val postTtsDelayMs: Long = 320L,
    private val restartDelayMs: Long = 280L
) : VoiceEngineListener {

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var turnJob: Job? = null
    private var restartJob: Job? = null

    init {
        voiceEngine.setListener(this)
    }

    fun startSession() {
        cancelJobs()
        if (!voiceEngine.isRecognitionAvailable()) {
            _state.update {
                it.copy(
                    isActive = true,
                    phase = VoicePhase.ERROR,
                    rmsLevel = 0f,
                    isMuted = false,
                    errorReason = VoiceErrorReason.RECOGNIZER_UNAVAILABLE
                )
            }
            return
        }

        _state.update {
            VoiceUiState(
                isActive = true,
                phase = VoicePhase.LISTENING,
                showCaptions = it.showCaptions
            )
        }
        voiceEngine.startListening(localeProvider())
    }

    fun stopSession() {
        cancelJobs()
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        _state.update {
            VoiceUiState(showCaptions = it.showCaptions)
        }
    }

    fun interruptAndListen() {
        val current = _state.value
        if (!current.isActive) return
        cancelJobs()
        voiceEngine.stopSpeaking()
        voiceEngine.stopListening()

        if (!voiceEngine.isRecognitionAvailable()) {
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    isMuted = false,
                    rmsLevel = 0f,
                    errorReason = VoiceErrorReason.RECOGNIZER_UNAVAILABLE
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = VoicePhase.LISTENING,
                isMuted = false,
                rmsLevel = 0f,
                liveUserTranscript = "",
                errorReason = null
            )
        }
        voiceEngine.startListening(localeProvider())
    }

    fun toggleMute() {
        val current = _state.value
        if (!current.isActive) return

        if (current.isMuted) {
            interruptAndListen()
        } else {
            cancelJobs()
            voiceEngine.stopListening()
            voiceEngine.stopSpeaking()
            _state.update {
                it.copy(
                    isMuted = true,
                    phase = VoicePhase.MUTED,
                    rmsLevel = 0f,
                    errorReason = null
                )
            }
        }
    }

    fun toggleCaptions() {
        _state.update { it.copy(showCaptions = !it.showCaptions) }
    }

    fun retryLastTurn() {
        val current = _state.value
        if (!current.isActive) return

        val pendingTranscript = current.lastSentTranscript
        val isRecoverableSendError =
            current.errorReason == VoiceErrorReason.NETWORK_OR_AI_ERROR ||
                current.errorReason == VoiceErrorReason.OFFLINE

        if (current.phase == VoicePhase.ERROR && isRecoverableSendError && pendingTranscript.isNotBlank()) {
            submitTranscript(pendingTranscript)
        } else {
            interruptAndListen()
        }
    }

    fun release() {
        stopSession()
        voiceEngine.release()
    }

    override fun onPartialResult(text: String) {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != VoicePhase.LISTENING) return
        _state.update { it.copy(liveUserTranscript = text) }
    }

    override fun onFinalResult(text: String) {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != VoicePhase.LISTENING) return

        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            scheduleRestartListening()
            return
        }
        submitTranscript(trimmed)
    }

    override fun onRmsChanged(normalizedLevel: Float) {
        val current = _state.value
        if (!current.isActive || current.phase != VoicePhase.LISTENING) return
        _state.update { it.copy(rmsLevel = normalizedLevel.coerceIn(0f, 1f)) }
    }

    override fun onSilentTimeout() {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != VoicePhase.LISTENING) return
        scheduleRestartListening()
    }

    override fun onRecognitionError(reason: VoiceErrorReason) {
        val current = _state.value
        if (!current.isActive || current.isMuted) return
        cancelJobs()
        _state.update {
            it.copy(
                phase = VoicePhase.ERROR,
                rmsLevel = 0f,
                errorReason = reason
            )
        }
    }

    override fun onTtsStarted() {
        val current = _state.value
        if (!current.isActive || current.isMuted) return
        _state.update {
            it.copy(
                phase = VoicePhase.SPEAKING,
                rmsLevel = 0f
            )
        }
    }

    override fun onTtsFinished() {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != VoicePhase.SPEAKING) return

        restartJob?.cancel()
        restartJob = scope.launch {
            if (postTtsDelayMs > 0L) delay(postTtsDelayMs)
            val latest = _state.value
            if (!latest.isActive || latest.isMuted || latest.phase != VoicePhase.SPEAKING) return@launch
            _state.update {
                it.copy(
                    phase = VoicePhase.LISTENING,
                    rmsLevel = 0f,
                    liveUserTranscript = "",
                    errorReason = null
                )
            }
            voiceEngine.startListening(localeProvider())
        }
    }

    override fun onTtsError() {
        // If TTS fails, fall back cleanly to listening so the user is never stuck;
        // the reply text is already saved in the chat and shown as caption.
        val current = _state.value
        if (!current.isActive || current.isMuted) return
        if (current.phase == VoicePhase.SPEAKING) {
            scheduleTransitionToListeningAfterTtsFallback()
        }
    }

    private fun submitTranscript(transcript: String) {
        cancelJobs()
        _state.update {
            it.copy(
                phase = VoicePhase.THINKING,
                rmsLevel = 0f,
                liveUserTranscript = transcript,
                lastSentTranscript = transcript,
                errorReason = null
            )
        }

        turnJob = scope.launch {
            val result = sendVoiceTurn(transcript)
            val current = _state.value
            if (!current.isActive || current.isMuted) return@launch

            result.fold(
                onSuccess = { outcome ->
                    _state.update {
                        it.copy(
                            phase = VoicePhase.SPEAKING,
                            rmsLevel = 0f,
                            assistantCaption = outcome.replyText,
                            errorReason = null,
                            turnCount = it.turnCount + 1
                        )
                    }
                    voiceEngine.speak(outcome.replyText, localeProvider())
                },
                onFailure = { error ->
                    val reason = if (error is OfflineException) {
                        VoiceErrorReason.OFFLINE
                    } else {
                        VoiceErrorReason.NETWORK_OR_AI_ERROR
                    }
                    _state.update {
                        it.copy(
                            phase = VoicePhase.ERROR,
                            rmsLevel = 0f,
                            errorReason = reason
                        )
                    }
                }
            )
        }
    }

    private fun scheduleRestartListening() {
        restartJob?.cancel()
        restartJob = scope.launch {
            if (restartDelayMs > 0L) delay(restartDelayMs)
            val latest = _state.value
            if (!latest.isActive || latest.isMuted || latest.phase != VoicePhase.LISTENING) return@launch
            voiceEngine.startListening(localeProvider())
        }
    }

    private fun scheduleTransitionToListeningAfterTtsFallback() {
        restartJob?.cancel()
        restartJob = scope.launch {
            if (postTtsDelayMs > 0L) delay(postTtsDelayMs)
            val latest = _state.value
            if (!latest.isActive || latest.isMuted) return@launch
            _state.update {
                it.copy(
                    phase = VoicePhase.LISTENING,
                    rmsLevel = 0f,
                    liveUserTranscript = "",
                    errorReason = null
                )
            }
            voiceEngine.startListening(localeProvider())
        }
    }

    private fun cancelJobs() {
        turnJob?.cancel()
        turnJob = null
        restartJob?.cancel()
        restartJob = null
    }
}
