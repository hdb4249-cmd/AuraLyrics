package com.example.data

/**
 * Word-level timestamp for progressive karaoke synchronization (similar to Bitchord & Apple Music).
 */
data class TimedWord(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

data class TimedLine(
    val timeMs: Long,
    val text: String,
    val translation: String = "",
    val romanization: String = "",
    val durationMs: Long = 0L,
    val meaning: String = "",
    val nativeText: String = text,
    val words: List<TimedWord> = emptyList()
) {
    /**
     * Resolves word-level timestamp breakdown: either explicitly parsed from TTML/Enhanced LRC,
     * or computed with natural syllable/character-weighted proportional intervals across the line duration.
     */
    fun getOrComputeWords(effectiveSpanMs: Long = durationMs): List<TimedWord> {
        return getOrComputeWordsForText(text, effectiveSpanMs)
    }

    fun getOrComputeWordsForText(targetText: String, effectiveSpanMs: Long = durationMs): List<TimedWord> {
        val targetTokens = targetText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (targetTokens.isEmpty()) return emptyList()

        if (words.isNotEmpty()) {
            val firstStart = words.first().startMs
            val lastEnd = words.last().endMs
            if (lastEnd >= firstStart + 200L) {
                // Check if timestamps need normalization from relative line offsets
                val normalizedWords = if (firstStart < timeMs - 1500L) {
                    words.map { tw ->
                        tw.copy(
                            startMs = timeMs + tw.startMs,
                            endMs = timeMs + tw.endMs
                        )
                    }
                } else {
                    words
                }

                // If word counts match targetText tokens, align words with targetText tokens so Romanization / script is preserved!
                if (normalizedWords.size == targetTokens.size) {
                    return normalizedWords.mapIndexed { idx, tw ->
                        tw.copy(word = targetTokens[idx])
                    }
                } else {
                    val joinedWords = normalizedWords.joinToString(" ") { it.word }
                    if (joinedWords.equals(targetText.trim(), ignoreCase = true)) {
                        return normalizedWords
                    }
                    val actualSpan = (normalizedWords.last().endMs - normalizedWords.first().startMs).coerceAtLeast(1000L)
                    return computeWordsForTarget(targetText, actualSpan, normalizedWords.first().startMs)
                }
            }
        }
        return computeWordsForTarget(targetText, effectiveSpanMs, timeMs)
    }

    private fun computeWordsForTarget(targetText: String, effectiveSpanMs: Long, baseStartMs: Long = timeMs): List<TimedWord> {
        val tokens = targetText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val naturalDuration = (tokens.size * 480L).coerceIn(3600L, 12000L)
        val span = (if (effectiveSpanMs > 0L) effectiveSpanMs else naturalDuration)
            .coerceAtLeast(tokens.size * 220L)
        val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
        var currentStart = baseStartMs
        val result = ArrayList<TimedWord>(tokens.size)

        for (index in tokens.indices) {
            val token = tokens[index]
            val charRatio = token.length.toFloat() / totalChars
            val allotted = if (index == tokens.lastIndex) {
                (baseStartMs + span - currentStart).coerceAtLeast(200L)
            } else {
                (span * charRatio).toLong().coerceIn(180L, 4000L)
            }
            val wordEnd = currentStart + allotted
            result.add(
                TimedWord(
                    word = token,
                    startMs = currentStart,
                    endMs = wordEnd
                )
            )
            currentStart = wordEnd
        }
        return result
    }
}
