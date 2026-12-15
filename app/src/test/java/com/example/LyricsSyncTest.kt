package com.example

import com.example.data.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FakeLyricsDao : LyricsDao {
    private val cached = mutableMapOf<String, CachedLyricEntity>()
    private val favorites = mutableMapOf<String, FavoriteSongEntity>()
    private var settings: UserSettingsEntity? = null

    override fun getUserSettings(): Flow<UserSettingsEntity?> = flowOf(settings)
    override suspend fun saveUserSettings(settings: UserSettingsEntity) { this.settings = settings }
    override suspend fun getCachedLyrics(songKey: String): CachedLyricEntity? = cached[songKey]
    override suspend fun insertCachedLyrics(lyrics: CachedLyricEntity) { cached[lyrics.songKey] = lyrics }
    override suspend fun clearCachedLyrics() { cached.clear() }
    override suspend fun pruneOldCachedLyrics(thresholdMs: Long): Int {
        val count = cached.values.count { it.cachedTime < thresholdMs }
        cached.entries.removeAll { it.value.cachedTime < thresholdMs }
        return count
    }
    override suspend fun deleteCachedLyrics(songKey: String) { cached.remove(songKey) }
    override fun getAllFavorites(): Flow<List<FavoriteSongEntity>> = flowOf(favorites.values.toList())
    override fun isSongFavorite(songId: String): Flow<Boolean> = flowOf(favorites.containsKey(songId))
    override suspend fun getFavoriteSong(songId: String): FavoriteSongEntity? = favorites[songId]
    override suspend fun insertFavorite(song: FavoriteSongEntity) { favorites[song.songId] = song }
    override suspend fun deleteFavorite(songId: String) { favorites.remove(songId) }
}

class LyricsSyncTest {

    private lateinit var repository: LyricsSyncRepository
    private val mockDao: LyricsDao = FakeLyricsDao()

    private val sampleLyrics = listOf(
        TimedLine(timeMs = 10000L, text = "First line of song", translation = "Primera línea"),
        TimedLine(timeMs = 20000L, text = "Second line of song", translation = "Segunda línea"),
        TimedLine(timeMs = 30000L, text = "Third line with chorus", translation = "Tercera línea"),
        TimedLine(timeMs = 45000L, text = "Final outro line", translation = "Línea final")
    )

    @Before
    fun setup() {
        repository = LyricsSyncRepository(mockDao)
    }

    @Test
    fun testEmptyLyricsMapping() {
        val state = repository.mapTimestampToActiveLyric(
            timestampMs = 5000L,
            lyricsList = emptyList()
        )
        assertEquals(-1, state.activeIndex)
        assertNull(state.activeLine)
        assertEquals(0, state.totalLines)
        assertFalse(state.hasLyrics)
    }

    @Test
    fun testIntroMappingBeforeFirstLine() {
        val state = repository.mapTimestampToActiveLyric(
            timestampMs = 4000L,
            lyricsList = sampleLyrics,
            durationMs = 60000L,
            isPlaying = true
        )
        assertEquals(-1, state.activeIndex)
        assertNull(state.activeLine)
        assertEquals("First line of song", state.nextLine?.text)
        assertTrue(state.isIntro)
        assertEquals(0.4f, state.lineProgressFraction, 0.01f)
    }

    @Test
    fun testActiveLineMapping() {
        // At 25,000ms, should be on line 1 ("Second line of song" started at 20,000ms, next line at 30,000ms)
        val state = repository.mapTimestampToActiveLyric(
            timestampMs = 25000L,
            lyricsList = sampleLyrics,
            durationMs = 60000L,
            isPlaying = true
        )
        assertEquals(1, state.activeIndex)
        assertEquals("Second line of song", state.activeLine?.text)
        assertEquals("First line of song", state.previousLine?.text)
        assertEquals("Third line with chorus", state.nextLine?.text)
        assertEquals(0.5f, state.lineProgressFraction, 0.01f)
    }

    @Test
    fun testSyncOffsetCorrection() {
        // At 19,500ms without offset, active line is index 0.
        // With +1,000ms offset (effective 20,500ms), active line should advance to index 1.
        val stateWithoutOffset = repository.mapTimestampToActiveLyric(
            timestampMs = 19500L,
            lyricsList = sampleLyrics,
            syncOffsetMs = 0L
        )
        assertEquals(0, stateWithoutOffset.activeIndex)

        val stateWithOffset = repository.mapTimestampToActiveLyric(
            timestampMs = 19500L,
            lyricsList = sampleLyrics,
            syncOffsetMs = 1000L
        )
        assertEquals(1, stateWithOffset.activeIndex)
        assertEquals("Second line of song", stateWithOffset.activeLine?.text)
    }

    @Test
    fun testOutroLineMapping() {
        // At 50,000ms (after last line at 45,000ms)
        val state = repository.mapTimestampToActiveLyric(
            timestampMs = 50000L,
            lyricsList = sampleLyrics,
            durationMs = 60000L
        )
        assertEquals(3, state.activeIndex)
        assertEquals("Final outro line", state.activeLine?.text)
        assertNull(state.nextLine)
        assertTrue(state.isOutro)
    }

    @Test
    fun testFineMillisecondOffsetSync() {
        // Target is line 2 (starts at 30,000ms)
        // At 29,950ms without offset: line 1 is active.
        val stateBefore = repository.mapTimestampToActiveLyric(
            timestampMs = 29950L,
            lyricsList = sampleLyrics,
            syncOffsetMs = 0L
        )
        assertEquals(1, stateBefore.activeIndex)

        // Adding +50ms offset brings effective timestamp to 30,000ms: line 2 becomes active.
        val stateAfter = repository.mapTimestampToActiveLyric(
            timestampMs = 29950L,
            lyricsList = sampleLyrics,
            syncOffsetMs = 50L
        )
        assertEquals(2, stateAfter.activeIndex)
        assertEquals("Third line with chorus", stateAfter.activeLine?.text)
    }

    @Test
    fun testNegativeMillisecondOffsetSync() {
        // At 30,040ms: with -50ms negative offset, effective time is 29,990ms (line 1 active)
        val stateNegative = repository.mapTimestampToActiveLyric(
            timestampMs = 30040L,
            lyricsList = sampleLyrics,
            syncOffsetMs = -50L
        )
        assertEquals(1, stateNegative.activeIndex)
        assertEquals("Second line of song", stateNegative.activeLine?.text)
    }

    @Test
    fun testWordSyncRelativeOffsetNormalization() {
        // Line starts at 45,000ms, but word timestamps are relative line offsets (0ms..1200ms)
        val relativeWords = listOf(
            TimedWord(word = "Never", startMs = 0L, endMs = 400L),
            TimedWord(word = "gonna", startMs = 400L, endMs = 800L),
            TimedWord(word = "give", startMs = 800L, endMs = 1200L)
        )
        val line = TimedLine(
            timeMs = 45000L,
            text = "Never gonna give",
            durationMs = 2500L,
            words = relativeWords
        )

        val resolved = line.getOrComputeWordsForText("Never gonna give", 2500L)
        assertEquals(3, resolved.size)
        // Must be normalized to absolute song time (45000 + offset)
        assertEquals(45000L, resolved[0].startMs)
        assertEquals(45400L, resolved[0].endMs)
        assertEquals(45400L, resolved[1].startMs)
        assertEquals(45800L, resolved[1].endMs)
        assertEquals(45800L, resolved[2].startMs)
        assertEquals(46200L, resolved[2].endMs)
    }

    @Test
    fun testWordSyncProportionalFallbackWhenEmpty() {
        val line = TimedLine(
            timeMs = 10000L,
            text = "Hello beautiful world",
            durationMs = 3000L,
            words = emptyList()
        )

        val resolved = line.getOrComputeWordsForText("Hello beautiful world", 3000L)
        assertEquals(3, resolved.size)
        assertEquals("Hello", resolved[0].word)
        assertEquals(10000L, resolved[0].startMs)
        assertTrue(resolved[0].endMs > resolved[0].startMs)
        assertEquals("beautiful", resolved[1].word)
        assertEquals(resolved[0].endMs, resolved[1].startMs)
        assertEquals("world", resolved[2].word)
        assertTrue(resolved[2].endMs >= 13000L)
    }

    @Test
    fun testRapidSeekAndListShrinkResilience() {
        // Simulate seeking near the end of a long lyric list, then abruptly switching to a 1-line list or empty list
        val longList = (0 until 20).map { idx ->
            TimedLine(timeMs = (idx + 1) * 5000L, text = "Line $idx")
        }
        val shortList = listOf(TimedLine(timeMs = 2000L, text = "Only line"))

        val endIdx = repository.findActiveLineIndex(longList, 95000L)
        assertEquals(18, endIdx)

        // Immediately jump onto a shorter list with earlier and later timestamps — must never throw IndexOutOfBoundsException
        val shortAfter = repository.findActiveLineIndex(shortList, 95000L)
        assertEquals(0, shortAfter)
        val shortBefore = repository.findActiveLineIndex(shortList, 1000L)
        assertEquals(-1, shortBefore)

        val progress = repository.computeIntraLineProgress(shortList, shortAfter, 95000L)
        assertTrue(progress in 0f..1f)

        val emptyIdx = repository.findActiveLineIndex(emptyList(), 50000L)
        assertEquals(-1, emptyIdx)
        assertEquals(0f, repository.computeIntraLineProgress(emptyList(), emptyIdx, 50000L), 0.001f)
    }

    @Test
    fun testSequentialForwardLineProgression() {
        val timestamps = listOf(10000L, 20000L, 30000L, 45000L)
        val observedIndices = timestamps.map { ts ->
            repository.mapTimestampToActiveLyric(
                timestampMs = ts,
                lyricsList = sampleLyrics,
                durationMs = 60000L,
                isPlaying = true
            ).activeIndex
        }
        assertEquals(listOf(0, 1, 2, 3), observedIndices)
    }
}
