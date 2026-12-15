package com.example.data

import android.content.Context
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
        isPremium = false,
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

    // Flow that emits sanitized user settings, returning default if null
    val userSettingsFlow: Flow<UserSettingsEntity> = dao.getUserSettings().map { settings ->
        (settings ?: defaultSettings).sanitized()
    }

    suspend fun saveUserSettings(settings: UserSettingsEntity) {
        dao.saveUserSettings(settings.sanitized()) // Force singleton pattern & safe bounds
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
        return LyricsCodec.deserialize(raw)
    }

    private fun serializeLyricsList(list: List<TimedLine>): String {
        return LyricsCodec.serialize(list)
    }
}
