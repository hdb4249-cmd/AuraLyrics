package com.example.data

import android.content.Context
import com.example.api.GeminiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

class Repository(private val dao: LyricsDao) {

    // Helper default settings generator
    private val defaultSettings = UserSettingsEntity(
        id = 0,
        selectedTheme = "Obsidian Cyber",
        selectedFont = "Outfit Geometric",
        isDynamicTheme = true,
        screenSaver = "Purple Aurora Waves",
        lyricsLayout = "Vertical Scroll",
        overlayOpacity = 0.75f,
        isPremium = true,
        aodStyle = "Pixel Minimal",
        isTouchLocked = false,
        lyricsFontSize = 22f,
        showTranslation = false
    )

    // Flow of all favorite songs
    val allFavorites: Flow<List<FavoriteSongEntity>> = dao.getAllFavorites()

    fun isSongFavorite(artist: String, title: String): Flow<Boolean> {
        val songId = "${artist.trim().lowercase()} - ${title.trim().lowercase()}"
        return dao.isSongFavorite(songId)
    }

    suspend fun toggleFavorite(artist: String, title: String, timedLines: List<TimedLine>) {
        val songId = "${artist.trim().lowercase()} - ${title.trim().lowercase()}"
        val isFav = dao.isSongFavorite(songId).first()
        if (isFav) {
            dao.deleteFavorite(songId)
        } else {
            val rawStr = serializeLyricsList(timedLines)
            dao.insertFavorite(
                FavoriteSongEntity(
                    songId = songId,
                    artist = artist,
                    title = title,
                    timedLyricsRaw = rawStr
                )
            )
        }
    }

    // Flow that emits user settings, returns default if null
    val userSettingsFlow: Flow<UserSettingsEntity> = dao.getUserSettings().map { settings ->
        settings ?: defaultSettings
    }

    suspend fun saveUserSettings(settings: UserSettingsEntity) {
        dao.saveUserSettings(settings.copy(id = 0)) // Force singleton pattern
    }

    suspend fun invalidateLyricsCache(artist: String, title: String) {
        val songKey = "${artist.trim().lowercase()} - ${title.trim().lowercase()}"
        dao.deleteCachedLyrics(songKey)
        syncRepository.invalidateLyricsCache(artist, title)
    }

    private val syncRepository = LyricsSyncRepository(dao)

    suspend fun getLyrics(artist: String, title: String): List<TimedLine> {
        val durationMs = com.example.service.MediaStateHolder.duration.value
        val durationSecs = if (durationMs > 0L) durationMs / 1000L else 180L
        return syncRepository.getLyrics(artist, title, durationSecs)
    }

    private fun parseTimedLyricsRaw(raw: String): List<TimedLine> {
        val list = mutableListOf<TimedLine>()
        raw.lines().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split("|")
            if (parts.size >= 2) {
                val timeMs = parts[0].toLongOrNull() ?: 0L
                val text = parts[1]
                val translation = if (parts.size >= 3) parts[2] else ""
                val romanization = if (parts.size >= 4) parts[3] else ""
                val durationMs = if (parts.size >= 5) parts[4].toLongOrNull() ?: 0L else 0L
                val meaning = if (parts.size >= 6) parts[5] else ""
                list.add(TimedLine(timeMs, text, translation, romanization, durationMs, meaning))
            }
        }
        return list.sortedBy { it.timeMs }
    }

    private fun serializeLyricsList(list: List<TimedLine>): String {
        return list.joinToString("\n") {
            "${it.timeMs}|${it.text}|${it.translation}|${it.romanization}|${it.durationMs}|${it.meaning}"
        }
    }
}
