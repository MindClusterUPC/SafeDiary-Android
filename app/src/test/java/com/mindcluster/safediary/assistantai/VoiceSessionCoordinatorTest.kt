package com.mindcluster.safediary.assistantai

import com.mindcluster.safediary.assistantai.application.commands.OfflineException
import com.mindcluster.safediary.assistantai.application.commands.VoiceReplyOutcome
import com.mindcluster.safediary.assistantai.domain.model.VoiceErrorReason
import com.mindcluster.safediary.assistantai.domain.model.VoicePhase
import com.mindcluster.safediary.assistantai.infrastructure.voice.VoiceEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.VoiceEngineListener
import com.mindcluster.safediary.assistantai.presentation.viewmodels.VoiceSessionCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceSessionCoordinatorTest {

    private class FakeVoiceEngine(
        var available: Boolean = true
    ) : VoiceEngine {
        var currentListener: VoiceEngineListener? = null
        var startListeningCalls = 0
        var stopListeningCalls = 0
        var stopSpeakingCalls = 0
        val spokenTexts = mutableListOf<String>()

        override fun isRecognitionAvailable(): Boolean = available

        override fun setListener(listener: VoiceEngineListener?) {
            currentListener = listener
        }

        override fun startListening(localeTag: String) {
            startListeningCalls++
        }

        override fun stopListening() {
            stopListeningCalls++
        }

        override fun speak(text: String, localeTag: String) {
            spokenTexts.add(text)
            currentListener?.onTtsStarted()
        }

        override fun stopSpeaking() {
            stopSpeakingCalls++
        }

        override fun release() {}
    }

    @Test
    fun `uninterrupted multi-turn loop returns to listening after TTS finishes`() = runTest {
        val engine = FakeVoiceEngine()
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { prompt ->
                Result.success(VoiceReplyOutcome("conv-1", "Respuesta a: $prompt", false))
            },
            postTtsDelayMs = 0L,
            restartDelayMs = 0L
        )

        coordinator.startSession()
        assertTrue(coordinator.state.value.isActive)
        assertEquals(VoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(1, engine.startListeningCalls)

        // Turn 1
        engine.currentListener?.onPartialResult("Hoy me")
        assertEquals("Hoy me", coordinator.state.value.liveUserTranscript)

        engine.currentListener?.onFinalResult("Hoy me siento tranquilo")
        advanceUntilIdle()
        assertEquals(VoicePhase.SPEAKING, coordinator.state.value.phase)
        assertEquals(1, coordinator.state.value.turnCount)
        assertEquals(listOf("Respuesta a: Hoy me siento tranquilo"), engine.spokenTexts)

        engine.currentListener?.onTtsFinished()
        advanceUntilIdle()
        assertEquals(VoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
        assertEquals("", coordinator.state.value.liveUserTranscript)

        // Turn 2
        engine.currentListener?.onFinalResult("Y quiero seguir hablando")
        advanceUntilIdle()
        assertEquals(VoicePhase.SPEAKING, coordinator.state.value.phase)
        assertEquals(2, coordinator.state.value.turnCount)

        coordinator.stopSession()
        assertFalse(coordinator.state.value.isActive)
    }

    @Test
    fun `silent timeout restarts listening without showing an error`() = runTest {
        val engine = FakeVoiceEngine()
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { Result.success(VoiceReplyOutcome("1", "ok", false)) },
            postTtsDelayMs = 0L,
            restartDelayMs = 0L
        )

        coordinator.startSession()
        assertEquals(1, engine.startListeningCalls)

        engine.currentListener?.onSilentTimeout()
        advanceUntilIdle()

        assertEquals(VoicePhase.LISTENING, coordinator.state.value.phase)
        assertNull(coordinator.state.value.errorReason)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `interruptAndListen stops TTS immediately and starts listening`() = runTest {
        val engine = FakeVoiceEngine()
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { Result.success(VoiceReplyOutcome("1", "Larga respuesta", false)) },
            postTtsDelayMs = 0L,
            restartDelayMs = 0L
        )

        coordinator.startSession()
        engine.currentListener?.onFinalResult("Hola Diarito")
        advanceUntilIdle()
        assertEquals(VoicePhase.SPEAKING, coordinator.state.value.phase)

        coordinator.interruptAndListen()
        assertEquals(1, engine.stopSpeakingCalls)
        assertEquals(VoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `toggleMute pauses and unmutes back into listening`() = runTest {
        val engine = FakeVoiceEngine()
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { Result.success(VoiceReplyOutcome("1", "Hola", false)) },
            postTtsDelayMs = 0L,
            restartDelayMs = 0L
        )

        coordinator.startSession()
        coordinator.toggleMute()
        assertTrue(coordinator.state.value.isMuted)
        assertEquals(VoicePhase.MUTED, coordinator.state.value.phase)
        assertEquals(1, engine.stopListeningCalls)

        coordinator.toggleMute()
        assertFalse(coordinator.state.value.isMuted)
        assertEquals(VoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `offline or network failure preserves transcript and retries cleanly`() = runTest {
        val engine = FakeVoiceEngine()
        var failTurn = true
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { prompt ->
                if (failTurn) {
                    Result.failure(OfflineException())
                } else {
                    Result.success(VoiceReplyOutcome("1", "Ya volví: $prompt", false))
                }
            },
            postTtsDelayMs = 0L,
            restartDelayMs = 0L
        )

        coordinator.startSession()
        engine.currentListener?.onFinalResult("No pude dormir")
        advanceUntilIdle()

        assertEquals(VoicePhase.ERROR, coordinator.state.value.phase)
        assertEquals(VoiceErrorReason.OFFLINE, coordinator.state.value.errorReason)
        assertEquals("No pude dormir", coordinator.state.value.lastSentTranscript)

        failTurn = false
        coordinator.retryLastTurn()
        advanceUntilIdle()

        assertEquals(VoicePhase.SPEAKING, coordinator.state.value.phase)
        assertNull(coordinator.state.value.errorReason)
        assertEquals(listOf("Ya volví: No pude dormir"), engine.spokenTexts)
    }

    @Test
    fun `unavailable speech recognizer surfaces RECOGNIZER_UNAVAILABLE`() = runTest {
        val engine = FakeVoiceEngine(available = false)
        val coordinator = VoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { Result.success(VoiceReplyOutcome("1", "ok", false)) }
        )

        coordinator.startSession()

        assertTrue(coordinator.state.value.isActive)
        assertEquals(VoicePhase.ERROR, coordinator.state.value.phase)
        assertEquals(VoiceErrorReason.RECOGNIZER_UNAVAILABLE, coordinator.state.value.errorReason)
        assertEquals(0, engine.startListeningCalls)
    }
}
