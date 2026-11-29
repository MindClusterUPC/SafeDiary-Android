package com.mindcluster.safediary.assistantai.domain.model

enum class VoicePhase {
    IDLE,
    INITIALIZING,
    LISTENING,
    THINKING,
    SPEAKING,
    MUTED,
    ERROR
}

enum class VoiceErrorReason {
    PERMISSION_DENIED,
    RECOGNIZER_UNAVAILABLE,
    AUDIO_ERROR,
    NETWORK_OR_AI_ERROR,
    OFFLINE
}

data class VoiceUiState(
    val isActive: Boolean = false,
    val phase: VoicePhase = VoicePhase.IDLE,
    val rmsLevel: Float = 0f,
    val liveUserTranscript: String = "",
    val lastSentTranscript: String = "",
    val assistantCaption: String = "",
    val showCaptions: Boolean = true,
    val isMuted: Boolean = false,
    val errorReason: VoiceErrorReason? = null,
    val turnCount: Int = 0
)
