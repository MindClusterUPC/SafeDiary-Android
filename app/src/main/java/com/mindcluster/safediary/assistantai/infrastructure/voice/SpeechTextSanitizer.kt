package com.mindcluster.safediary.assistantai.infrastructure.voice

/**
 * Normalizes LLM replies for natural Text-To-Speech playback and splits long responses
 * into sentence-sized utterances so audio starts quickly and stays responsive to barge-in.
 */
object SpeechTextSanitizer {

    private val markdownHeadingRegex = Regex("(?m)^#{1,6}\\s*")
    private val markdownBulletRegex = Regex("(?m)^\\s*[-*•+]\\s+")
    private val markdownNumberedRegex = Regex("(?m)^\\s*\\d+\\.\\s+")
    private val markdownLinkRegex = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val markdownEmphasisRegex = Regex("(\\*\\*|__|\\*|_|~~|`{1,3})")
    private val urlRegex = Regex("https?://\\S+")
    private val multiSpaceRegex = Regex("\\s+")

    /**
     * Strips markdown syntax, URLs, and emoji/pictograph symbols while keeping
     * Spanish/English letters, digits, and natural spoken punctuation.
     */
    fun sanitizeForSpeech(raw: String): String {
        if (raw.isBlank()) return ""

        var cleaned = raw
            .replace(markdownLinkRegex, "$1")
            .replace(urlRegex, "")
            .replace(markdownHeadingRegex, "")
            .replace(markdownBulletRegex, "")
            .replace(markdownNumberedRegex, "")
            .replace(markdownEmphasisRegex, "")

        val sb = StringBuilder(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val cp = cleaned.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (!isEmojiOrPictograph(cp)) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }

        return sb.toString()
            .replace('\n', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    /**
     * Splits sanitized text into natural sentence chunks, each capped around [maxChunkLength]
     * characters so TTS begins immediately and reports completion reliably.
     */
    fun splitIntoUtterances(cleanText: String, maxChunkLength: Int = 220): List<String> {
        val trimmed = cleanText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val sentences = splitSentences(trimmed)
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (sentence.length > maxChunkLength) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.setLength(0)
                }
                chunks.addAll(splitByClausesOrWords(sentence, maxChunkLength))
                continue
            }

            if (current.isEmpty()) {
                current.append(sentence)
            } else if (current.length + 1 + sentence.length <= maxChunkLength) {
                current.append(' ').append(sentence)
            } else {
                chunks.add(current.toString().trim())
                current.setLength(0)
                current.append(sentence)
            }
        }

        if (current.isNotEmpty()) {
            chunks.add(current.toString().trim())
        }

        return chunks.filter { it.isNotBlank() }
    }

    private fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (idx in text.indices) {
            val c = text[idx]
            current.append(c)
            val isTerminator = c == '.' || c == '!' || c == '?' || c == ';'
            val nextIsBoundary = idx == text.lastIndex || text[idx + 1].isWhitespace()
            if (isTerminator && nextIsBoundary) {
                val piece = current.toString().trim()
                if (piece.isNotEmpty()) result.add(piece)
                current.setLength(0)
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail)
        return result
    }

    private fun splitByClausesOrWords(text: String, maxLen: Int): List<String> {
        val words = text.split(multiSpaceRegex)
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxLen) {
                current.append(' ').append(word)
            } else {
                chunks.add(current.toString())
                current.setLength(0)
                current.append(word)
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        return chunks
    }

    private fun isEmojiOrPictograph(cp: Int): Boolean {
        return cp in 0x1F300..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0xFE00..0xFE0F ||
            cp == 0x200D ||
            cp in 0x1F000..0x1F02F
    }
}
