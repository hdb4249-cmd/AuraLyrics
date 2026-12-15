package com.example.service

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.data.ActiveLyricState
import com.example.data.LyricsDatabase
import com.example.data.LyricsSyncRepository
import com.example.data.TimedLine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Service engine responsible for mapping playback timestamps from NotificationListenerService
 * and MediaController metadata to fetched lyrics in real-time, computing active line indices,
 * sub-line progress fractions, and smooth interpolation.
 */
class LyricsSyncService private constructor(private val context: Context) {

    companion object {
        private const val TAG = "LyricsSyncService"

        @Volatile
        private var instance: LyricsSyncService? = null

        fun getInstance(context: Context): LyricsSyncService {
            return instance ?: synchronized(this) {
                instance ?: LyricsSyncService(context.applicationContext).also { instance = it }
            }
        }
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        Log.w(TAG, "Handled error in LyricsSyncService: ${t.message}")
    }
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + exceptionHandler)
    private val database = LyricsDatabase.getDatabase(context)
    val repository = LyricsSyncRepository(database.lyricsDao())

    private var lyricsFetchJob: Job? = null

    // Real-time Active Lyric State Flow
    private val _activeLyricState = MutableStateFlow(ActiveLyricState())
    val activeLyricState: StateFlow<ActiveLyricState> = _activeLyricState.asStateFlow()

    init {
        // Reactively map MediaStateHolder's 30ms interpolated playbackProgress to active lyrics
        // without spawning a duplicate polling loop.
        serviceScope.launch {
            combine(
                MediaStateHolder.playbackProgress,
                MediaStateHolder.lyrics,
                MediaStateHolder.lyricsOffset,
                MediaStateHolder.duration,
                MediaStateHolder.isPlaying
            ) { progress, lyrics, offset, duration, isPlaying ->
                repository.mapTimestampToActiveLyric(
                    timestampMs = progress,
                    lyricsList = lyrics,
                    syncOffsetMs = offset,
                    durationMs = duration,
                    isPlaying = isPlaying
                )
            }
                .distinctUntilChanged()
                .collect { mappedState ->
                    _activeLyricState.value = mappedState
                }
        }
    }

    /**
     * Fetches synced lyrics for track and updates MediaStateHolder.
     */
    fun fetchLyricsForTrack(title: String, artist: String) {
        lyricsFetchJob?.cancel()
        lyricsFetchJob = serviceScope.launch {
            try {
                val durationSecs = (MediaStateHolder.duration.value / 1000L).coerceAtLeast(180L)
                Log.d(TAG, "Fetching synchronized lyrics for '$title' by '$artist'")
                val fetched = repository.getLyrics(artist, title, durationSecs)
                if (MediaStateHolder.currentTitle.value.trim().equals(title.trim(), ignoreCase = true) &&
                    fetched.isNotEmpty()
                ) {
                    MediaStateHolder.setLyricsList(fetched)
                }
                Log.d(TAG, "Loaded ${fetched.size} lines for '$title'")
            } catch (t: Throwable) {
                Log.w(TAG, "fetchLyricsForTrack error: ${t.message}")
            }
        }
    }

    /**
     * Updates playback timestamp manually (e.g. from seek gesture or NotificationListener).
     */
    fun updatePlaybackPosition(positionMs: Long) {
        MediaStateHolder.setProgress(positionMs)
        val state = repository.mapTimestampToActiveLyric(
            timestampMs = positionMs,
            lyricsList = MediaStateHolder.lyrics.value,
            syncOffsetMs = MediaStateHolder.lyricsOffset.value,
            durationMs = MediaStateHolder.duration.value,
            isPlaying = MediaStateHolder.isPlaying.value
        )
        _activeLyricState.value = state
    }

    /**
     * Adjusts the fine-sync offset in milliseconds.
     */
    fun adjustSyncOffset(deltaMs: Long) {
        MediaStateHolder.adjustLyricsOffset(deltaMs)
    }

    /**
     * Resets the fine-sync offset to 0.
     */
    fun resetSyncOffset() {
        MediaStateHolder.resetLyricsOffset()
    }

    /**
     * Closes resources and coroutine scopes.
     */
    fun destroy() {
        lyricsFetchJob?.cancel()
        serviceScope.cancel()
    }
}
