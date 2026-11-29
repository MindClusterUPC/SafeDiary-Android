package com.mindcluster.safediary.assistantai

import com.mindcluster.safediary.assistantai.domain.model.DictationError
import com.mindcluster.safediary.assistantai.infrastructure.voice.SpeechToTextEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.SpeechToTextListener
import com.mindcluster.safediary.assistantai.presentation.viewmodels.VoiceDictationController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceDictationControllerTest {

    private class FakeSpeechToTextEngine(
        var available: Boolean = true
    ) : SpeechToTextEngine {
        var currentListener: SpeechToTextListener? = null
        var startCalls = 0
        var stopCalls = 0
        var cancelCalls = 0

        override fun isAvailable(): Boolean = available

        override fun setListener(listener: SpeechToTextListener?) {
            currentListener = listener
        }

        override fun startListening(localeTag: String) {
            startCalls++
        }

        override fun stopListening() {
            stopCalls++
        }

        override fun cancel() {
            cancelCalls++
        }

        override fun release() {}
    }

    @Test
    fun `streams partial and final transcripts into empty input`() {
        val engine = FakeSpeechToTextEngine()
        var currentInput = ""
        val controller = VoiceDictationController(
            engine = engine,
            localeProvider = { "es" },
            onTranscriptUpdated = { currentInput = it }
        )

        controller.start(currentInput)
        assertTrue(controller.state.value.isListening)
        assertEquals(1, engine.startCalls)

        engine.currentListener?.onRmsChanged(0.6f)
        assertEquals(0.6f, controller.state.value.rmsLevel, 0.01f)

        engine.currentListener?.onPartialResult("Hoy me siento")
        assertEquals("Hoy me siento", currentInput)

        engine.currentListener?.onFinalResult("Hoy me siento mucho mejor")
        assertEquals("Hoy me siento mucho mejor", currentInput)
        assertFalse(controller.state.value.isListening)
        assertNull(controller.state.value.error)
    }

    @Test
    fun `appends dictated text cleanly to existing input`() {
        val engine = FakeSpeechToTextEngine()
        var currentInput = "Hola Diarito,"
        val controller = VoiceDictationController(
            engine = engine,
            localeProvider = { "es" },
            onTranscriptUpdated = { currentInput = it }
        )

        controller.start(currentInput)
        engine.currentListener?.onPartialResult("tuve un día pesado")
        assertEquals("Hola Diarito, tuve un día pesado", currentInput)

        engine.currentListener?.onFinalResult("tuve un día pesado en la uni")
        assertEquals("Hola Diarito, tuve un día pesado en la uni", currentInput)
    }

    @Test
    fun `stopping mid-dictation keeps already streamed text`() {
        val engine = FakeSpeechToTextEngine()
        var currentInput = ""
        val controller = VoiceDictationController(
            engine = engine,
            localeProvider = { "es" },
            onTranscriptUpdated = { currentInput = it }
        )

        controller.start(currentInput)
        engine.currentListener?.onPartialResult("Quiero desahogarme")
        controller.stop()

        assertEquals(1, engine.stopCalls)
        assertFalse(controller.state.value.isListening)
        assertEquals("Quiero desahogarme", currentInput)
    }

    @Test
    fun `errors preserve existing input and recover on retry`() {
        val engine = FakeSpeechToTextEngine()
        var currentInput = "Texto previo"
        val controller = VoiceDictationController(
            engine = engine,
            localeProvider = { "es" },
            onTranscriptUpdated = { currentInput = it }
        )

        controller.start(currentInput)
        engine.currentListener?.onError(DictationError.NO_SPEECH)
        assertFalse(controller.state.value.isListening)
        assertEquals(DictationError.NO_SPEECH, controller.state.value.error)
        assertEquals("Texto previo", currentInput)

        controller.start(currentInput)
        assertTrue(controller.state.value.isListening)
        assertNull(controller.state.value.error)

        engine.currentListener?.onError(DictationError.NETWORK_ERROR)
        assertEquals(DictationError.NETWORK_ERROR, controller.state.value.error)

        controller.onPermissionDenied()
        assertEquals(DictationError.PERMISSION_DENIED, controller.state.value.error)
    }

    @Test
    fun `unavailable recognizer sets RECOGNIZER_UNAVAILABLE without starting engine`() {
        val engine = FakeSpeechToTextEngine(available = false)
        val controller = VoiceDictationController(
            engine = engine,
            localeProvider = { "es" },
            onTranscriptUpdated = {}
        )

        controller.start("")
        assertFalse(controller.state.value.isListening)
        assertEquals(DictationError.RECOGNIZER_UNAVAILABLE, controller.state.value.error)
        assertEquals(0, engine.startCalls)
    }
}
