package com.mindcluster.safediary.assistantai.presentation.viewmodels

import com.mindcluster.safediary.assistantai.application.commands.OfflineException
import com.mindcluster.safediary.assistantai.application.commands.VoiceReplyOutcome
import com.mindcluster.safediary.assistantai.domain.model.LiveVoiceErrorReason
import com.mindcluster.safediary.assistantai.domain.model.LiveVoicePhase
import com.mindcluster.safediary.assistantai.domain.model.LiveVoiceUiState
import com.mindcluster.safediary.assistantai.infrastructure.voice.LiveVoiceEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.LiveVoiceEngineListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Orchestrates the hands-free live voice conversation loop:
 * LISTENING -> THINKING -> SPEAKING -> (postTtsDelayMs) -> LISTENING,
 * with silent timeout recovery, instant barge-in interruption, and mute/error recovery.
 */
class LiveVoiceSessionCoordinator(
    private val voiceEngine: LiveVoiceEngine,
    private val scope: CoroutineScope,
    private val localeProvider: () -> String,
    private val sendVoiceTurn: suspend (String) -> Result<VoiceReplyOutcome>,
    private val postTtsDelayMs: Long = 320L,
    private val restartDelayMs: Long = 280L
) : LiveVoiceEngineListener {

    private val _state = MutableStateFlow(LiveVoiceUiState())
    val state: StateFlow<LiveVoiceUiState> = _state.asStateFlow()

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
                    phase = LiveVoicePhase.ERROR,
                    rmsLevel = 0f,
                    isMuted = false,
                    errorReason = LiveVoiceErrorReason.RECOGNIZER_UNAVAILABLE
                )
            }
            return
        }

        _state.update {
            LiveVoiceUiState(
                isActive = true,
                phase = LiveVoicePhase.LISTENING,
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
            LiveVoiceUiState(showCaptions = it.showCaptions)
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
                    phase = LiveVoicePhase.ERROR,
                    isMuted = false,
                    rmsLevel = 0f,
                    errorReason = LiveVoiceErrorReason.RECOGNIZER_UNAVAILABLE
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = LiveVoicePhase.LISTENING,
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
                    phase = LiveVoicePhase.MUTED,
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
            current.errorReason == LiveVoiceErrorReason.NETWORK_OR_AI_ERROR ||
                current.errorReason == LiveVoiceErrorReason.OFFLINE

        if (current.phase == LiveVoicePhase.ERROR && isRecoverableSendError && pendingTranscript.isNotBlank()) {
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
        if (!current.isActive || current.isMuted || current.phase != LiveVoicePhase.LISTENING) return
        _state.update { it.copy(liveUserTranscript = text) }
    }

    override fun onFinalResult(text: String) {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != LiveVoicePhase.LISTENING) return

        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            scheduleRestartListening()
            return
        }
        submitTranscript(trimmed)
    }

    override fun onRmsChanged(normalizedLevel: Float) {
        val current = _state.value
        if (!current.isActive || current.phase != LiveVoicePhase.LISTENING) return
        _state.update { it.copy(rmsLevel = normalizedLevel.coerceIn(0f, 1f)) }
    }

    override fun onSilentTimeout() {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != LiveVoicePhase.LISTENING) return
        scheduleRestartListening()
    }

    override fun onRecognitionError(reason: LiveVoiceErrorReason) {
        val current = _state.value
        if (!current.isActive || current.isMuted) return
        cancelJobs()
        _state.update {
            it.copy(
                phase = LiveVoicePhase.ERROR,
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
                phase = LiveVoicePhase.SPEAKING,
                rmsLevel = 0f
            )
        }
    }

    override fun onTtsFinished() {
        val current = _state.value
        if (!current.isActive || current.isMuted || current.phase != LiveVoicePhase.SPEAKING) return

        restartJob?.cancel()
        restartJob = scope.launch {
            if (postTtsDelayMs > 0L) delay(postTtsDelayMs)
            val latest = _state.value
            if (!latest.isActive || latest.isMuted || latest.phase != LiveVoicePhase.SPEAKING) return@launch
            _state.update {
                it.copy(
                    phase = LiveVoicePhase.LISTENING,
                    rmsLevel = 0f,
                    liveUserTranscript = "",
                    errorReason = null
                )
            }
            voiceEngine.startListening(localeProvider())
        }
    }

    override fun onTtsError() {
        val current = _state.value
        if (!current.isActive || current.isMuted) return
        if (current.phase == LiveVoicePhase.SPEAKING) {
            scheduleTransitionToListeningAfterTtsFallback()
        }
    }

    private fun submitTranscript(transcript: String) {
        cancelJobs()
        _state.update {
            it.copy(
                phase = LiveVoicePhase.THINKING,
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
                            phase = LiveVoicePhase.SPEAKING,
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
                        LiveVoiceErrorReason.OFFLINE
                    } else {
                        LiveVoiceErrorReason.NETWORK_OR_AI_ERROR
                    }
                    _state.update {
                        it.copy(
                            phase = LiveVoicePhase.ERROR,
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
            if (!latest.isActive || latest.isMuted || latest.phase != LiveVoicePhase.LISTENING) return@launch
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
                    phase = LiveVoicePhase.LISTENING,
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
