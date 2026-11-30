package com.mindcluster.safediary.assistantai.domain.model

enum class LiveVoicePhase {
    IDLE,
    INITIALIZING,
    LISTENING,
    THINKING,
    SPEAKING,
    MUTED,
    ERROR
}

enum class LiveVoiceErrorReason {
    PERMISSION_DENIED,
    RECOGNIZER_UNAVAILABLE,
    AUDIO_ERROR,
    NETWORK_OR_AI_ERROR,
    OFFLINE
}

data class LiveVoiceUiState(
    val isActive: Boolean = false,
    val phase: LiveVoicePhase = LiveVoicePhase.IDLE,
    val rmsLevel: Float = 0f,
    val liveUserTranscript: String = "",
    val lastSentTranscript: String = "",
    val assistantCaption: String = "",
    val showCaptions: Boolean = true,
    val isMuted: Boolean = false,
    val errorReason: LiveVoiceErrorReason? = null,
    val turnCount: Int = 0
)
