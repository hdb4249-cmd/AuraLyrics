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
        private const val TICK_INTERVAL_MS = 25L // ~40 updates per second for fluid active line highlight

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
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + exceptionHandler)
    private val database = LyricsDatabase.getDatabase(context)
    val repository = LyricsSyncRepository(database.lyricsDao())

    private var tickerJob: Job? = null
    private var lyricsFetchJob: Job? = null

    // Real-time Active Lyric State Flow
    private val _activeLyricState = MutableStateFlow(ActiveLyricState())
    val activeLyricState: StateFlow<ActiveLyricState> = _activeLyricState.asStateFlow()

    init {
        // Observe metadata and progress changes to update mapped active lyrics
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
            }.collect { mappedState ->
                _activeLyricState.value = mappedState
            }
        }

        // Manage continuous interpolation ticker based on playback state
        serviceScope.launch {
            MediaStateHolder.isPlaying.collect { playing ->
                if (playing) {
                    startHighPrecisionTicker()
                } else {
                    stopTicker()
                }
            }
        }
    }

    /**
     * Starts continuous high-precision timestamp interpolation ticker while playing.
     */
    private fun startHighPrecisionTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch(Dispatchers.Default) {
            while (isActive) {
                val isPlaying = MediaStateHolder.isPlaying.value
                if (!isPlaying) break

                val duration = MediaStateHolder.duration.value
                val baseProgress = MediaStateHolder.playbackProgress.value
                val lyricsList = MediaStateHolder.lyrics.value
                val offset = MediaStateHolder.lyricsOffset.value

                // Compute mapped state for current interpolated timestamp
                val state = repository.mapTimestampToActiveLyric(
                    timestampMs = baseProgress,
                    lyricsList = lyricsList,
                    syncOffsetMs = offset,
                    durationMs = duration,
                    isPlaying = true
                )

                _activeLyricState.value = state
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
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
        tickerJob?.cancel()
        lyricsFetchJob?.cancel()
        serviceScope.cancel()
    }
}
