package com.example.data

/**
 * Represents the real-time synchronization state of lyrics mapped to active playback timestamps.
 */
data class ActiveLyricState(
    val activeIndex: Int = -1,
    val activeLine: TimedLine? = null,
    val previousLine: TimedLine? = null,
    val nextLine: TimedLine? = null,
    val lineProgressFraction: Float = 0f, // 0.0f..1.0f progress within active line
    val timestampMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val totalLines: Int = 0
) {
    val hasLyrics: Boolean get() = totalLines > 0
    val isIntro: Boolean get() = activeIndex < 0 && hasLyrics
    val isOutro: Boolean get() = activeIndex >= totalLines - 1 && hasLyrics
}
