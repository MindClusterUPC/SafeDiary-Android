package com.mindcluster.safediary.assistantai.domain.model

enum class DictationError {
    PERMISSION_DENIED,
    RECOGNIZER_UNAVAILABLE,
    NO_SPEECH,
    AUDIO_ERROR,
    NETWORK_ERROR
}

data class VoiceDictationState(
    val isListening: Boolean = false,
    val rmsLevel: Float = 0f,
    val error: DictationError? = null
)
