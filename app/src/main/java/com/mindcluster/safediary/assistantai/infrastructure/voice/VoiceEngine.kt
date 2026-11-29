package com.mindcluster.safediary.assistantai.infrastructure.voice

import com.mindcluster.safediary.assistantai.domain.model.VoiceErrorReason

interface VoiceEngineListener {
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onRmsChanged(normalizedLevel: Float)
    fun onSilentTimeout()
    fun onRecognitionError(reason: VoiceErrorReason)
    fun onTtsStarted()
    fun onTtsFinished()
    fun onTtsError()
}

interface VoiceEngine {
    fun isRecognitionAvailable(): Boolean
    fun setListener(listener: VoiceEngineListener?)
    fun startListening(localeTag: String)
    fun stopListening()
    fun speak(text: String, localeTag: String)
    fun stopSpeaking()
    fun release()
}
