package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsDao {
    @Query("SELECT * FROM user_settings WHERE id = 0")
    fun getUserSettings(): Flow<UserSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveUserSettings(settings: UserSettingsEntity)

    @Query("SELECT * FROM cached_lyrics WHERE songKey = :songKey LIMIT 1")
    suspend fun getCachedLyrics(songKey: String): CachedLyricEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCachedLyrics(lyrics: CachedLyricEntity)

    @Query("DELETE FROM cached_lyrics")
    suspend fun clearCachedLyrics()

    @Query("DELETE FROM cached_lyrics WHERE cachedTime < :thresholdMs")
    suspend fun pruneOldCachedLyrics(thresholdMs: Long): Int

    @Query("DELETE FROM cached_lyrics WHERE songKey = :songKey")
    suspend fun deleteCachedLyrics(songKey: String)

    @Query("SELECT * FROM favorite_songs ORDER BY addedTime DESC")
    fun getAllFavorites(): Flow<List<FavoriteSongEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_songs WHERE songId = :songId LIMIT 1)")
    fun isSongFavorite(songId: String): Flow<Boolean>

    @Query("SELECT * FROM favorite_songs WHERE songId = :songId LIMIT 1")
    suspend fun getFavoriteSong(songId: String): FavoriteSongEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(song: FavoriteSongEntity)

    @Query("DELETE FROM favorite_songs WHERE songId = :songId")
    suspend fun deleteFavorite(songId: String)
}
