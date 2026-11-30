package com.mindcluster.safediary.assistantai

import com.mindcluster.safediary.assistantai.infrastructure.voice.SpeechTextSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextSanitizerTest {

    @Test
    fun `sanitizeForSpeech removes markdown emojis and urls while keeping Spanish accents`() {
        val raw = "## Hola 👋\n**Respira** un segundo, *todo* está en [calma](https://safediary.app). Ánimo!"
        val clean = SpeechTextSanitizer.sanitizeForSpeech(raw)

        assertEquals("Hola Respira un segundo, todo está en calma. Ánimo!", clean)
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("#"))
        assertFalse(clean.contains("https://"))
    }

    @Test
    fun `splitIntoUtterances groups short sentences and splits long text cleanly`() {
        val clean = "Primera frase corta. Segunda frase corta. " +
            "Esta tercera oración es intencionalmente bastante larga para asegurar que el divisor " +
            "automático la separe en fragmentos naturales sin perder ninguna palabra del mensaje original."
        val chunks = SpeechTextSanitizer.splitIntoUtterances(clean, maxChunkLength = 100)

        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 100 })
        assertTrue(chunks.first().startsWith("Primera frase corta."))
    }
}
