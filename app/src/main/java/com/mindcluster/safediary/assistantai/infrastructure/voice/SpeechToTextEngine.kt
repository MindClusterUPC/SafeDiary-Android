package com.mindcluster.safediary.assistantai.infrastructure.voice

import com.mindcluster.safediary.assistantai.domain.model.DictationError

interface SpeechToTextListener {
    fun onRmsChanged(normalizedLevel: Float)
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(error: DictationError)
}

interface SpeechToTextEngine {
    fun isAvailable(): Boolean
    fun setListener(listener: SpeechToTextListener?)
    fun startListening(localeTag: String)
    fun stopListening()
    fun cancel()
    fun release()
}
