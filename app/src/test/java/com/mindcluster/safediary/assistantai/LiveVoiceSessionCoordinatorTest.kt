package com.mindcluster.safediary.assistantai

import com.mindcluster.safediary.assistantai.application.commands.OfflineException
import com.mindcluster.safediary.assistantai.application.commands.VoiceReplyOutcome
import com.mindcluster.safediary.assistantai.domain.model.LiveVoiceErrorReason
import com.mindcluster.safediary.assistantai.domain.model.LiveVoicePhase
import com.mindcluster.safediary.assistantai.infrastructure.voice.LiveVoiceEngine
import com.mindcluster.safediary.assistantai.infrastructure.voice.LiveVoiceEngineListener
import com.mindcluster.safediary.assistantai.presentation.viewmodels.LiveVoiceSessionCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveVoiceSessionCoordinatorTest {

    private class FakeLiveVoiceEngine(
        var available: Boolean = true
    ) : LiveVoiceEngine {
        var currentListener: LiveVoiceEngineListener? = null
        var startListeningCalls = 0
        var stopListeningCalls = 0
        var stopSpeakingCalls = 0
        val spokenTexts = mutableListOf<String>()

        override fun isRecognitionAvailable(): Boolean = available

        override fun setListener(listener: LiveVoiceEngineListener?) {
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
        val engine = FakeLiveVoiceEngine()
        val coordinator = LiveVoiceSessionCoordinator(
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
        assertEquals(LiveVoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(1, engine.startListeningCalls)

        engine.currentListener?.onPartialResult("Hoy me")
        assertEquals("Hoy me", coordinator.state.value.liveUserTranscript)

        engine.currentListener?.onFinalResult("Hoy me siento tranquilo")
        advanceUntilIdle()
        assertEquals(LiveVoicePhase.SPEAKING, coordinator.state.value.phase)
        assertEquals(1, coordinator.state.value.turnCount)
        assertEquals(listOf("Respuesta a: Hoy me siento tranquilo"), engine.spokenTexts)

        engine.currentListener?.onTtsFinished()
        advanceUntilIdle()
        assertEquals(LiveVoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
        assertEquals("", coordinator.state.value.liveUserTranscript)

        engine.currentListener?.onFinalResult("Y quiero seguir hablando")
        advanceUntilIdle()
        assertEquals(LiveVoicePhase.SPEAKING, coordinator.state.value.phase)
        assertEquals(2, coordinator.state.value.turnCount)

        coordinator.stopSession()
        assertFalse(coordinator.state.value.isActive)
    }

    @Test
    fun `silent timeout restarts listening without showing an error`() = runTest {
        val engine = FakeLiveVoiceEngine()
        val coordinator = LiveVoiceSessionCoordinator(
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

        assertEquals(LiveVoicePhase.LISTENING, coordinator.state.value.phase)
        assertNull(coordinator.state.value.errorReason)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `interruptAndListen stops TTS immediately and starts listening`() = runTest {
        val engine = FakeLiveVoiceEngine()
        val coordinator = LiveVoiceSessionCoordinator(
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
        assertEquals(LiveVoicePhase.SPEAKING, coordinator.state.value.phase)

        coordinator.interruptAndListen()
        assertEquals(1, engine.stopSpeakingCalls)
        assertEquals(LiveVoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `toggleMute pauses and unmutes back into listening`() = runTest {
        val engine = FakeLiveVoiceEngine()
        val coordinator = LiveVoiceSessionCoordinator(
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
        assertEquals(LiveVoicePhase.MUTED, coordinator.state.value.phase)
        assertEquals(1, engine.stopListeningCalls)

        coordinator.toggleMute()
        assertFalse(coordinator.state.value.isMuted)
        assertEquals(LiveVoicePhase.LISTENING, coordinator.state.value.phase)
        assertEquals(2, engine.startListeningCalls)
    }

    @Test
    fun `offline or network failure preserves transcript and retries cleanly`() = runTest {
        val engine = FakeLiveVoiceEngine()
        var failTurn = true
        val coordinator = LiveVoiceSessionCoordinator(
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

        assertEquals(LiveVoicePhase.ERROR, coordinator.state.value.phase)
        assertEquals(LiveVoiceErrorReason.OFFLINE, coordinator.state.value.errorReason)
        assertEquals("No pude dormir", coordinator.state.value.lastSentTranscript)

        failTurn = false
        coordinator.retryLastTurn()
        advanceUntilIdle()

        assertEquals(LiveVoicePhase.SPEAKING, coordinator.state.value.phase)
        assertNull(coordinator.state.value.errorReason)
        assertEquals(listOf("Ya volví: No pude dormir"), engine.spokenTexts)
    }

    @Test
    fun `unavailable speech recognizer surfaces RECOGNIZER_UNAVAILABLE`() = runTest {
        val engine = FakeLiveVoiceEngine(available = false)
        val coordinator = LiveVoiceSessionCoordinator(
            voiceEngine = engine,
            scope = this,
            localeProvider = { "es" },
            sendVoiceTurn = { Result.success(VoiceReplyOutcome("1", "ok", false)) }
        )

        coordinator.startSession()

        assertTrue(coordinator.state.value.isActive)
        assertEquals(LiveVoicePhase.ERROR, coordinator.state.value.phase)
        assertEquals(LiveVoiceErrorReason.RECOGNIZER_UNAVAILABLE, coordinator.state.value.errorReason)
        assertEquals(0, engine.startListeningCalls)
    }
}
