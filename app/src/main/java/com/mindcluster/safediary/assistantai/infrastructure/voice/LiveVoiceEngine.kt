package com.mindcluster.safediary.assistantai.infrastructure.voice

import com.mindcluster.safediary.assistantai.domain.model.LiveVoiceErrorReason

interface LiveVoiceEngineListener {
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onRmsChanged(normalizedLevel: Float)
    fun onSilentTimeout()
    fun onRecognitionError(reason: LiveVoiceErrorReason)
    fun onTtsStarted()
    fun onTtsFinished()
    fun onTtsError()
}

interface LiveVoiceEngine {
    fun isRecognitionAvailable(): Boolean
    fun setListener(listener: LiveVoiceEngineListener?)
    fun startListening(localeTag: String)
    fun stopListening()
    fun speak(text: String, localeTag: String)
    fun stopSpeaking()
    fun release()
}
