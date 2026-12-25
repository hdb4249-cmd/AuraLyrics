package com.example.service

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.api.LrcLibClient
import com.example.data.TimedLine
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class DemoTrack(
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val rawLrc: String
)

object MediaStateHolder {
    private val stateLock = Any()
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("MediaStateHolder", "Handled coroutine error: ${throwable.message}")
    }
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + exceptionHandler)
    @Volatile
    private var tickerJob: Job? = null
    @Volatile
    private var lastPlaybackUpdateTime: Long = SystemClock.elapsedRealtime()
    @Volatile
    private var basePositionMs: Long = 0L
    @Volatile
    private var lastAutoRefreshMs: Long = 0L
    @Volatile
    private var trackEpoch: Long = 0L
    @Volatile
    private var coverFetchJob: Job? = null
    @Volatile
    private var lastProcessedArtKey: String = ""

    // Player states — default empty, populated by live media playback, notifications, or demo player
    private val _currentTitle = MutableStateFlow("")
    val currentTitle = _currentTitle.asStateFlow()

    private val _currentArtist = MutableStateFlow("")
    val currentArtist = _currentArtist.asStateFlow()

    private val _currentAlbum = MutableStateFlow("")
    val currentAlbum = _currentAlbum.asStateFlow()

    private val _albumArtUrl = MutableStateFlow("")
    val albumArtUrl = _albumArtUrl.asStateFlow()

    private val _albumArtBitmap = MutableStateFlow<Bitmap?>(null)
    val albumArtBitmap = _albumArtBitmap.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _playbackProgress = MutableStateFlow(0L)
    val playbackProgress = _playbackProgress.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration = _duration.asStateFlow()

    private val _lyrics = MutableStateFlow<List<TimedLine>>(emptyList())
    val lyrics = _lyrics.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics = _isLoadingLyrics.asStateFlow()

    private val _lyricsOffset = MutableStateFlow(0L)
    val lyricsOffset = _lyricsOffset.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed = _playbackSpeed.asStateFlow()

    private val _extractedColor = MutableStateFlow(0xFF00F2FE)
    val extractedColor = _extractedColor.asStateFlow()

    private val _dynamicPrimaryColor = MutableStateFlow(Color(0xFF00F2FE))
    val dynamicPrimaryColor = _dynamicPrimaryColor.asStateFlow()

    private val _dynamicSecondaryColor = MutableStateFlow(Color(0xFF4FACFE))
    val dynamicSecondaryColor = _dynamicSecondaryColor.asStateFlow()

    // Ambient Aura Palette Colors (Dynamic harmonic Lissajous mesh)
    private val _auraColors = MutableStateFlow(
        com.example.util.DominantColorExtractor.defaultPalette.auraMeshColors
    )
    val auraColors = _auraColors.asStateFlow()

    // Third-party MediaController & NotificationListener telemetry states
    private val _sourceAppName = MutableStateFlow("")
    val sourceAppName = _sourceAppName.asStateFlow()

    private val _sourcePackageName = MutableStateFlow("")
    val sourcePackageName = _sourcePackageName.asStateFlow()

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected = _isListenerConnected.asStateFlow()

    private val _activeSessionCount = MutableStateFlow(0)
    val activeSessionCount = _activeSessionCount.asStateFlow()

    private val _lastMetadataUpdateTime = MutableStateFlow(0L)
    val lastMetadataUpdateTime = _lastMetadataUpdateTime.asStateFlow()

    private val _isSystemOverlayRunning = MutableStateFlow(false)
    val isSystemOverlayRunning = _isSystemOverlayRunning.asStateFlow()

    private val _useNativeScript = MutableStateFlow(true)
    val useNativeScript = _useNativeScript.asStateFlow()

    private val _showMeaning = MutableStateFlow(false)
    val showMeaning = _showMeaning.asStateFlow()

    private val _showTranslation = MutableStateFlow(false)
    val showTranslation = _showTranslation.asStateFlow()

    private val _isWordByWordSync = MutableStateFlow(true)
    val isWordByWordSync = _isWordByWordSync.asStateFlow()

    private val _isPremiumActive = MutableStateFlow(false)
    val isPremiumActive = _isPremiumActive.asStateFlow()

    fun setPremiumActive(active: Boolean) {
        _isPremiumActive.value = active
    }

    fun setSystemOverlayRunning(running: Boolean) {
        _isSystemOverlayRunning.value = running
    }

    fun toggleWordByWordSync() {
        _isWordByWordSync.value = !_isWordByWordSync.value
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setWordByWordSync(enabled: Boolean) {
        _isWordByWordSync.value = enabled
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun toggleUseNativeScript() {
        val next = !_useNativeScript.value
        _useNativeScript.value = next
        if (_lyrics.value.isNotEmpty()) {
            _lyrics.value = _lyrics.value.map { com.example.data.SyncedLyricLine.fromTimedLine(it).toTimedLine(next) }
        }
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setUseNativeScript(useNative: Boolean) {
        _useNativeScript.value = useNative
        if (_lyrics.value.isNotEmpty()) {
            _lyrics.value = _lyrics.value.map { com.example.data.SyncedLyricLine.fromTimedLine(it).toTimedLine(useNative) }
        }
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun toggleShowMeaning() {
        _showMeaning.value = !_showMeaning.value
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setShowMeaning(show: Boolean) {
        _showMeaning.value = show
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun toggleShowTranslation() {
        _showTranslation.value = !_showTranslation.value
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setShowTranslation(show: Boolean) {
        _showTranslation.value = show
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setListenerConnectionState(connected: Boolean, activeSessions: Int = _activeSessionCount.value) {
        _isListenerConnected.value = connected
        _activeSessionCount.value = activeSessions
    }

    fun setActiveSessionCount(count: Int) {
        _activeSessionCount.value = count
    }

    fun applyDynamicPalette(palette: com.example.util.DynamicAlbumPalette) {
        _extractedColor.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
        _dynamicPrimaryColor.value = palette.vibrantPrimary
        _dynamicSecondaryColor.value = palette.lightVibrantSecondary
        _auraColors.value = palette.auraMeshColors
    }

    private val standaloneSourceNames = setOf(
        "Manual Search",
        "External Source",
        "External Live Sync",
        "Song Identifier",
        "Demo Player"
    )

    fun isExternalStandaloneMode(): Boolean {
        val src = _sourceAppName.value
        return src in standaloneSourceNames || onPlayPauseAction == null
    }

    fun isExternalAudioSessionActive(): Boolean {
        return _currentTitle.value.isNotBlank() && _sourceAppName.value in standaloneSourceNames
    }

    fun ensureDurationCoversLyrics(lines: List<TimedLine>) {
        val lastLineEndMs = lines.lastOrNull()?.let { it.timeMs + it.durationMs.coerceAtLeast(4000L) } ?: 0L
        if (lastLineEndMs > 0L) {
            synchronized(stateLock) {
                val targetDur = maxOf(_duration.value, lastLineEndMs + 8000L)
                if (targetDur > _duration.value) {
                    _duration.value = targetDur
                }
            }
        }
    }

    fun updatePlayback(
        title: String,
        artist: String,
        lengthMs: Long = 180000L,
        sourceLabel: String = "Manual Search",
        preloadedLyrics: List<TimedLine> = emptyList()
    ) {
        val cleanTitle = title.trim()
        val cleanArtist = LrcLibClient.sanitizeMetadataToken(artist.trim())
        val hasPreloaded = preloadedLyrics.isNotEmpty()
        synchronized(stateLock) {
            trackEpoch++
            lastProcessedArtKey = ""
            lyricsFetchJob?.cancel()
            lyricsFetchJob = null
            coverFetchJob?.cancel()
            auraJob?.cancel()
            _currentTitle.value = cleanTitle
            _currentArtist.value = cleanArtist
            _currentAlbum.value = ""
            _duration.value = if (lengthMs > 0L) lengthMs else 180000L
            _playbackProgress.value = 0L
            basePositionMs = 0L
            lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
            _lyricsOffset.value = 0L
            if (hasPreloaded) {
                val enriched = preloadedLyrics.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
                _lyrics.value = enriched
                _isLoadingLyrics.value = false
                lastFailedFetchSignature = ""
            } else {
                _lyrics.value = emptyList()
                _isLoadingLyrics.value = cleanTitle.isNotBlank()
            }
            _sourceAppName.value = sourceLabel
            _sourcePackageName.value = ""
            _albumArtBitmap.value = null
            _albumArtUrl.value = ""
            _lastMetadataUpdateTime.value = System.currentTimeMillis()
            _extractedColor.value = generateColorFromText("$cleanTitle $cleanArtist")
            generateAuraColorsFromText("$cleanTitle $cleanArtist")
            com.example.ui.theme.AlbumArtThemeManager.onTrackMetadataChanged(cleanTitle, cleanArtist)
        }
        if (hasPreloaded) {
            ensureDurationCoversLyrics(_lyrics.value)
        }
        setPlaying(true)
        if (!hasPreloaded) {
            fetchLyricsForCurrentTrack(cleanArtist, cleanTitle, _duration.value / 1000L)
        }
        SessionStateStorage.scheduleSave(immediate = true)
    }

    private fun generateColorFromText(text: String): Long {
        if (text.isBlank()) return 0xFF8B93FF
        val hash = text.hashCode()
        val r = (abs((hash and 0xFF0000) shr 16) % 180) + 40
        val g = (abs((hash and 0x00FF00) shr 8) % 180) + 40
        val b = (abs(hash and 0x0000FF) % 180) + 40
        return (0xFF000000 or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())
    }

    fun setLyricsOffset(offsetMs: Long) {
        _lyricsOffset.value = offsetMs.coerceIn(-15000L, 15000L)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        _lyricsOffset.value = (_lyricsOffset.value + deltaMs).coerceIn(-15000L, 15000L)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun resetLyricsOffset() {
        _lyricsOffset.value = 0L
        SessionStateStorage.scheduleSave(immediate = true)
    }

    /**
     * Jumps standalone/external playback directly to [targetTimeMs] and starts playing in sync,
     * ideal when matching lyrics to a song already partway through on a TV, PC, or speaker.
     */
    fun alignToLineAndPlay(targetTimeMs: Long) {
        val safeTarget = targetTimeMs.coerceAtLeast(0L)
        synchronized(stateLock) {
            _lyricsOffset.value = 0L
            if (_duration.value <= safeTarget) {
                _duration.value = safeTarget + 30000L
            }
            _playbackProgress.value = safeTarget
            basePositionMs = safeTarget
            lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
        }
        setPlaying(true)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun syncToLine(targetTimeMs: Long) {
        if (isExternalStandaloneMode()) {
            alignToLineAndPlay(targetTimeMs)
        } else {
            val currentProgress = playbackProgress.value
            val offset = targetTimeMs - currentProgress
            setLyricsOffset(offset)
        }
    }

    // Transport control callbacks registered by MediaNotificationListener
    @Volatile var onPlayPauseAction: (() -> Unit)? = null
    @Volatile var onNextTrackAction: (() -> Unit)? = null
    @Volatile var onPreviousTrackAction: (() -> Unit)? = null
    @Volatile var onSeekToAction: ((Long) -> Unit)? = null
    @Volatile var onRefreshSessionsAction: (() -> Unit)? = null

    fun triggerRefreshActiveSessions() {
        try {
            onRefreshSessionsAction?.invoke()
        } catch (_: Throwable) {}
    }

    fun triggerPlayPause() {
        if (isExternalStandaloneMode()) {
            if (_currentTitle.value.isNotEmpty()) {
                setPlaying(!_isPlaying.value)
            } else {
                triggerRefreshActiveSessions()
            }
            return
        }
        val action = onPlayPauseAction
        if (action != null) {
            try {
                action.invoke()
            } catch (_: Throwable) {
                triggerRefreshActiveSessions()
            }
        } else {
            triggerRefreshActiveSessions()
        }
    }

    fun triggerNextTrack() {
        if (_sourceAppName.value == "Demo Player" && _currentTitle.value.isNotEmpty()) {
            loadNextDemoTrack()
            return
        }
        if (isExternalAudioSessionActive()) {
            nudgePlaybackProgress(5000L)
            return
        }
        val action = onNextTrackAction
        if (action != null) {
            try {
                action.invoke()
            } catch (_: Throwable) {
                triggerRefreshActiveSessions()
            }
        } else {
            triggerRefreshActiveSessions()
        }
    }

    fun triggerPreviousTrack() {
        if (_sourceAppName.value == "Demo Player" && _currentTitle.value.isNotEmpty()) {
            loadPrevDemoTrack()
            return
        }
        if (isExternalAudioSessionActive()) {
            nudgePlaybackProgress(-5000L)
            return
        }
        val action = onPreviousTrackAction
        if (action != null) {
            try {
                action.invoke()
            } catch (_: Throwable) {
                triggerRefreshActiveSessions()
            }
        } else {
            triggerRefreshActiveSessions()
        }
    }

    fun triggerSeekTo(posMs: Long) {
        val maxDuration = if (_duration.value > 0L) _duration.value else Long.MAX_VALUE
        val clampedPos = posMs.coerceIn(0L, maxDuration)
        if (!isExternalStandaloneMode()) {
            try {
                onSeekToAction?.invoke(clampedPos)
            } catch (_: Throwable) {}
        }
        setProgress(clampedPos)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun nudgePlaybackProgress(deltaMs: Long) {
        val current = _playbackProgress.value
        val maxDur = if (_duration.value > 0L) _duration.value else Long.MAX_VALUE
        val target = (current + deltaMs).coerceIn(0L, maxDur)
        triggerSeekTo(target)
    }

    fun restartExternalPlayback() {
        setProgress(0L)
        setPlaying(true)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun setPlaying(playing: Boolean) {
        synchronized(stateLock) {
            _isPlaying.value = playing
            if (playing) {
                lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
                basePositionMs = _playbackProgress.value
                startProgressTickerLocked()
            } else {
                tickerJob?.cancel()
                tickerJob = null
            }
        }
        if (!playing) {
            SessionStateStorage.scheduleSave(immediate = true)
        }
    }

    fun setProgress(progress: Long) {
        synchronized(stateLock) {
            val maxDuration = if (_duration.value > 0L) _duration.value else Long.MAX_VALUE
            val clamped = progress.coerceIn(0L, maxDuration)
            _playbackProgress.value = clamped
            basePositionMs = clamped
            lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
        }
    }

    fun setLyricsList(list: List<TimedLine>) {
        synchronized(stateLock) {
            if (list.isNotEmpty()) {
                lyricsFetchJob?.cancel()
                lyricsFetchJob = null
                _isLoadingLyrics.value = false
                lastFailedFetchSignature = ""
            }
            _lyrics.value = list
        }
        ensureDurationCoversLyrics(list)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    fun updateFromNotification(
        title: String,
        artist: String,
        album: String = "",
        position: Long = 0L,
        isPlaying: Boolean = false,
        receivedDuration: Long = 0L,
        artBitmap: Bitmap? = null,
        artUrl: String = "",
        speed: Float = 1.0f,
        sourceApp: String = "",
        sourcePackage: String = ""
    ) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val safePosition = position.coerceAtLeast(0L)

        if (cleanTitle.isBlank()) {
            synchronized(stateLock) {
                trackEpoch++
                lastProcessedArtKey = ""
                lyricsFetchJob?.cancel()
                coverFetchJob?.cancel()
                auraJob?.cancel()
                _currentTitle.value = ""
                _currentArtist.value = ""
                _currentAlbum.value = ""
                _lyrics.value = emptyList()
                _isLoadingLyrics.value = false
                _albumArtBitmap.value = null
                _albumArtUrl.value = ""
            }
            setPlaying(false)
            return
        }

        val isNewTrack: Boolean
        val isReplayed: Boolean
        val effectiveDuration: Long
        val expectedEpoch: Long
        val shouldFetchLyrics: Boolean
        val shouldFetchCoverUrl: Boolean
        val hasArtUrlChanged: Boolean

        synchronized(stateLock) {
            isNewTrack = !(_currentTitle.value.trim().equals(cleanTitle, ignoreCase = true) &&
                _currentArtist.value.trim().equals(cleanArtist, ignoreCase = true))

            val currentProgress = _playbackProgress.value
            isReplayed = (safePosition < 2000L && currentProgress > 15000L)

            if (isNewTrack) {
                trackEpoch++
                lastProcessedArtKey = ""
                lyricsFetchJob?.cancel()
                coverFetchJob?.cancel()
                auraJob?.cancel()
                _lyricsOffset.value = 0L
                _lyrics.value = emptyList()
                _isLoadingLyrics.value = true
            } else if (isReplayed) {
                _lyricsOffset.value = 0L
            }

            expectedEpoch = trackEpoch
            _currentTitle.value = cleanTitle
            _currentArtist.value = cleanArtist
            if (album.isNotEmpty() || isNewTrack) {
                _currentAlbum.value = album.trim()
            }
            if (sourceApp.isNotEmpty()) {
                _sourceAppName.value = sourceApp
            }
            if (sourcePackage.isNotEmpty()) {
                _sourcePackageName.value = sourcePackage
            }
            effectiveDuration = when {
                receivedDuration > 0L -> receivedDuration
                !isNewTrack && _duration.value > 0L -> _duration.value
                else -> 180000L
            }
            _duration.value = effectiveDuration
            _playbackSpeed.value = if (speed.isFinite() && speed > 0f) speed else 1.0f
            _lastMetadataUpdateTime.value = System.currentTimeMillis()

            val cleanArtUrl = sanitizeHttpArtUrl(artUrl)
            hasArtUrlChanged = cleanArtUrl.isNotEmpty() && cleanArtUrl != _albumArtUrl.value
            if (isNewTrack) {
                lastCoverFetchSignature = ""
                lastFailedCoverUrlKey = ""
            }
            if (isNewTrack && artBitmap == null) {
                _albumArtBitmap.value = null
                _albumArtUrl.value = cleanArtUrl
            } else if (hasArtUrlChanged) {
                _albumArtUrl.value = cleanArtUrl
            }

            // Sync position if changed noticeably
            if (abs(_playbackProgress.value - safePosition) > 800L || isNewTrack || isReplayed) {
                val clamped = safePosition.coerceIn(0L, effectiveDuration)
                _playbackProgress.value = clamped
                basePositionMs = clamped
                lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
            }

            shouldFetchLyrics = (isNewTrack || _lyrics.value.isEmpty()) && cleanTitle.isNotEmpty()
            val hasUsableBitmap = artBitmap != null ||
                (_albumArtBitmap.value != null && _albumArtBitmap.value?.isRecycled == false)
            val hasValidHttpArtUrl = sanitizeHttpArtUrl(_albumArtUrl.value).isNotEmpty()
            val coverSig = "$cleanArtist::$cleanTitle"
            val nowElapsed = SystemClock.elapsedRealtime()
            val canAttemptCoverFetch = !lastCoverFetchSignature.equals(coverSig, ignoreCase = true) ||
                (nowElapsed - lastCoverFetchTime > 20_000L)
            shouldFetchCoverUrl = cleanTitle.isNotEmpty() && !hasUsableBitmap && !hasValidHttpArtUrl && canAttemptCoverFetch
            if (shouldFetchCoverUrl) {
                lastCoverFetchSignature = coverSig
                lastCoverFetchTime = nowElapsed
            }
        }

        val cleanArtUrl = sanitizeHttpArtUrl(artUrl)
        if (artBitmap != null) {
            processAlbumArtBitmap(artBitmap)
        } else if (hasArtUrlChanged || (isNewTrack && cleanArtUrl.isNotBlank())) {
            generateAuraColorsFromText("$cleanTitle $cleanArtist")
            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                albumArtUrl = cleanArtUrl,
                title = cleanTitle,
                artist = cleanArtist,
                onBitmapLoaded = { loadedBmp ->
                    if (expectedEpoch == trackEpoch) {
                        processAlbumArtBitmap(loadedBmp)
                    }
                },
                onLoadFailed = {
                    if (expectedEpoch == trackEpoch) {
                        refreshTrackCoverArtIfFailed(cleanArtUrl)
                    }
                }
            )
        } else if (isNewTrack) {
            generateAuraColorsFromText("$cleanTitle $cleanArtist")
            com.example.ui.theme.AlbumArtThemeManager.onTrackMetadataChanged(cleanTitle, cleanArtist)
        }

        setPlaying(isPlaying)

        if (shouldFetchLyrics) {
            fetchLyricsForCurrentTrack(cleanArtist, cleanTitle, effectiveDuration / 1000L)
        }
        if (shouldFetchCoverUrl) {
            synchronized(stateLock) {
                coverFetchJob?.cancel()
                coverFetchJob = scope.launch(Dispatchers.IO) {
                    val cover = sanitizeHttpArtUrl(
                        try { LrcLibClient.fetchTrackCoverArt(cleanArtist, cleanTitle) } catch (_: Throwable) { "" }
                    )
                    if (expectedEpoch == trackEpoch && cover.isNotEmpty()) {
                        _albumArtUrl.value = cover
                        SessionStateStorage.scheduleSave(immediate = true)
                        com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                            albumArtUrl = cover,
                            title = cleanTitle,
                            artist = cleanArtist,
                            onBitmapLoaded = { loadedBmp ->
                                if (expectedEpoch == trackEpoch) {
                                    processAlbumArtBitmap(loadedBmp)
                                }
                            }
                        )
                    }
                }
            }
        }
        if (isNewTrack || isReplayed) {
            SessionStateStorage.scheduleSave(immediate = true)
        }
    }

    @Volatile
    private var lastCoverFetchSignature: String = ""
    @Volatile
    private var lastCoverFetchTime: Long = 0L
    @Volatile
    private var lastFailedCoverUrlKey: String = ""

    private fun sanitizeHttpArtUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            ""
        }
    }

    /**
     * Automatically recovers when an album cover URL (e.g., an expired CDN URL) fails to load,
     * fetching a fresh cover image URL from iTunes/Deezer and decoding its bitmap.
     */
    fun refreshTrackCoverArtIfFailed(failedUrl: String) {
        val title = _currentTitle.value.trim()
        val artist = _currentArtist.value.trim()
        if (title.isBlank()) return
        val expectedEpoch = trackEpoch
        val failureKey = "$expectedEpoch::${failedUrl.trim()}"
        synchronized(stateLock) {
            if (lastFailedCoverUrlKey == failureKey) return
            lastFailedCoverUrlKey = failureKey
            coverFetchJob?.cancel()
            coverFetchJob = scope.launch(Dispatchers.IO) {
                val freshCover = sanitizeHttpArtUrl(
                    try { LrcLibClient.fetchTrackCoverArt(artist, title) } catch (_: Throwable) { "" }
                )
                if (expectedEpoch == trackEpoch && freshCover.isNotEmpty() && freshCover != failedUrl.trim()) {
                    _albumArtUrl.value = freshCover
                    SessionStateStorage.scheduleSave(immediate = true)
                    com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                        albumArtUrl = freshCover,
                        title = title,
                        artist = artist,
                        onBitmapLoaded = { loadedBmp ->
                            if (expectedEpoch == trackEpoch) {
                                processAlbumArtBitmap(loadedBmp)
                            }
                        }
                    )
                }
            }
        }
    }

    @Volatile
    private var lyricsFetchJob: Job? = null
    @Volatile
    private var currentFetchingSignature: String = ""
    @Volatile
    private var lastFailedFetchSignature: String = ""
    @Volatile
    private var lastFailedFetchTime: Long = 0L

    fun fetchLyricsForCurrentTrack(
        artist: String,
        title: String,
        durationSecs: Long? = null,
        force: Boolean = false,
        onComplete: (() -> Unit)? = null
    ) {
        val targetTitle = title.trim()
        val targetArtist = LrcLibClient.sanitizeMetadataToken(artist.trim())
        if (targetTitle.isBlank()) {
            synchronized(stateLock) {
                lyricsFetchJob?.cancel()
                _lyrics.value = emptyList()
                _isLoadingLyrics.value = false
                currentFetchingSignature = ""
            }
            if (onComplete != null) {
                scope.launch(Dispatchers.Main) {
                    try { onComplete() } catch (_: Throwable) {}
                }
            }
            return
        }

        val sig = "$targetArtist::$targetTitle"
        val expectedEpoch = trackEpoch
        synchronized(stateLock) {
            if (!force) {
                if (lyricsFetchJob?.isActive == true && currentFetchingSignature.equals(sig, ignoreCase = true)) {
                    return
                }
                if (lastFailedFetchSignature.equals(sig, ignoreCase = true) &&
                    SystemClock.elapsedRealtime() - lastFailedFetchTime < 15000L
                ) {
                    return
                }
            }

            lyricsFetchJob?.cancel()
            currentFetchingSignature = sig
            if (force) {
                lastFailedFetchSignature = ""
                _lyrics.value = emptyList()
            }
            _isLoadingLyrics.value = true
            lyricsFetchJob = scope.launch(Dispatchers.IO) {
                try {
                    val catalogMatch = AudioRecognitionEngine.DEFAULT_CATALOG.firstOrNull {
                        matchesBuiltInCatalog(it.title, it.artist, targetTitle, targetArtist)
                    }
                    if (catalogMatch != null) {
                        if (expectedEpoch == trackEpoch || _currentTitle.value.isBlank()) {
                            val lines = catalogMatch.multiScriptLyrics.map { it.toTimedLine(_useNativeScript.value) }
                            _lyrics.value = lines
                            ensureDurationCoversLyrics(lines)
                            if (_currentArtist.value.isBlank() && catalogMatch.artist.isNotBlank()) {
                                _currentArtist.value = catalogMatch.artist
                            }
                            lastFailedFetchSignature = ""
                            SessionStateStorage.scheduleSave(immediate = true)
                        }
                        return@launch
                    }

                    val metaResult = LrcLibClient.fetchLyricsWithMetadata(targetArtist, targetTitle, durationSecs)
                    val finalList = when {
                        metaResult != null && metaResult.lyrics.isNotEmpty() -> metaResult.lyrics
                        else -> com.example.api.GeminiClient.fetchLyricsFromGemini(targetArtist, targetTitle)
                    }
                    if (expectedEpoch == trackEpoch) {
                        if (finalList.isNotEmpty()) {
                            val enriched = finalList.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
                            _lyrics.value = enriched
                            ensureDurationCoversLyrics(enriched)
                            if (metaResult != null) {
                                if (_currentArtist.value.isBlank() && metaResult.artist.isNotBlank()) {
                                    _currentArtist.value = metaResult.artist
                                }
                                if (_currentAlbum.value.isBlank() && metaResult.album.isNotBlank()) {
                                    _currentAlbum.value = metaResult.album
                                }
                                if (metaResult.durationSecs * 1000L > _duration.value) {
                                    _duration.value = metaResult.durationSecs * 1000L
                                }
                                val metaCover = sanitizeHttpArtUrl(metaResult.albumArtUrl)
                                if (sanitizeHttpArtUrl(_albumArtUrl.value).isBlank() && metaCover.isNotBlank()) {
                                    _albumArtUrl.value = metaCover
                                    if (_albumArtBitmap.value == null || _albumArtBitmap.value?.isRecycled == true) {
                                        com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                                            albumArtUrl = metaCover,
                                            title = targetTitle,
                                            artist = targetArtist,
                                            onBitmapLoaded = { loadedBmp ->
                                                if (expectedEpoch == trackEpoch) {
                                                    processAlbumArtBitmap(loadedBmp)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            lastFailedFetchSignature = ""
                            SessionStateStorage.scheduleSave(immediate = true)
                        } else {
                            _lyrics.value = emptyList()
                            lastFailedFetchSignature = sig
                            lastFailedFetchTime = SystemClock.elapsedRealtime()
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (expectedEpoch == trackEpoch) {
                        lastFailedFetchSignature = sig
                        lastFailedFetchTime = SystemClock.elapsedRealtime()
                    }
                } finally {
                    if (expectedEpoch == trackEpoch) {
                        _isLoadingLyrics.value = false
                    }
                    if (onComplete != null) {
                        withContext(Dispatchers.Main) {
                            try { onComplete() } catch (_: Throwable) {}
                        }
                    }
                }
            }
        }
    }

    internal fun matchesBuiltInCatalog(
        catalogTitle: String,
        catalogArtist: String,
        queryTitle: String,
        queryArtist: String
    ): Boolean {
        val normCatalogTitle = catalogTitle.trim().lowercase().replace(Regex("\\s+"), " ")
        val normQueryTitle = queryTitle.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normCatalogTitle.isEmpty() || normCatalogTitle != normQueryTitle) return false

        val normCatalogArtist = catalogArtist.trim().lowercase()
        val normQueryArtist = queryArtist.trim().lowercase()
        if (normQueryArtist.isEmpty() || normCatalogArtist.isEmpty()) return true
        return normCatalogArtist == normQueryArtist ||
            normCatalogArtist.contains(normQueryArtist) ||
            normQueryArtist.contains(normCatalogArtist)
    }

    fun applyCandidateLyrics(lines: List<TimedLine>) {
        if (lines.isNotEmpty()) {
            val enriched = lines.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
            synchronized(stateLock) {
                lyricsFetchJob?.cancel()
                lyricsFetchJob = null
                _isLoadingLyrics.value = false
                lastFailedFetchSignature = ""
                _lyrics.value = enriched
            }
            ensureDurationCoversLyrics(enriched)
            SessionStateStorage.scheduleSave(immediate = true)
        }
    }

    /**
     * Re-searches synchronized lyrics for current playing track, sanitizing remix/feature tags
     * to resolve short, truncated, or out-of-sync lyrics.
     */
    fun reSearchLyrics() {
        val title = _currentTitle.value
        val artist = _currentArtist.value
        if (title.isBlank()) {
            triggerRefreshActiveSessions()
            return
        }
        val cleanedTitle = title
            .replace(Regex("(?i)\\s*\\(feat.*?\\)"), "")
            .replace(Regex("(?i)\\s*\\[.*?remix.*?\\]"), "")
            .replace(Regex("(?i)\\s*\\(.*?remix.*?\\)"), "")
            .replace(Regex("(?i)\\s*\\(.*?version.*?\\)"), "")
            .replace(Regex("(?i)\\s*-\\s*remastered.*"), "")
            .replace(Regex("(?i)\\s*\\(bonus track.*?\\)"), "")
            .trim()
        val cleanedArtist = artist.replace(Regex("(?i)\\s*feat\\..*"), "").trim()

        lastFailedFetchSignature = ""
        fetchLyricsForCurrentTrack(
            artist = cleanedArtist.ifBlank { artist },
            title = cleanedTitle.ifBlank { title },
            durationSecs = _duration.value / 1000L
        )
    }

    /**
     * Invalidate current lyric state and force an immediate re-fetch from the API for the current track.
     */
    fun forceRefreshLyrics(onComplete: (() -> Unit)? = null) {
        val title = _currentTitle.value.trim()
        val artist = _currentArtist.value.trim()
        val expectedEpoch = trackEpoch
        lastFailedFetchSignature = ""
        currentFetchingSignature = ""
        if (title.isBlank()) {
            triggerRefreshActiveSessions()
            if (onComplete != null) {
                scope.launch(Dispatchers.Main) {
                    try { onComplete() } catch (_: Throwable) {}
                }
            }
            return
        }
        synchronized(stateLock) {
            coverFetchJob?.cancel()
            coverFetchJob = scope.launch(Dispatchers.IO) {
                val cover = sanitizeHttpArtUrl(
                    try { LrcLibClient.fetchTrackCoverArt(artist, title) } catch (_: Throwable) { "" }
                )
                if (expectedEpoch == trackEpoch && cover.isNotEmpty()) {
                    _albumArtUrl.value = cover
                    SessionStateStorage.scheduleSave(immediate = true)
                    com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                        albumArtUrl = cover,
                        title = title,
                        artist = artist,
                        onBitmapLoaded = { loadedBmp ->
                            if (expectedEpoch == trackEpoch) {
                                processAlbumArtBitmap(loadedBmp)
                            }
                        }
                    )
                }
            }
        }
        fetchLyricsForCurrentTrack(
            artist = artist,
            title = title,
            durationSecs = _duration.value / 1000L,
            force = true,
            onComplete = onComplete
        )
    }

    private fun startProgressTickerLocked() {
        tickerJob?.cancel()
        if (!_isPlaying.value || _duration.value <= 0L) {
            tickerJob = null
            return
        }
        val expectedEpoch = trackEpoch
        tickerJob = scope.launch {
            while (isActive && _isPlaying.value && expectedEpoch == trackEpoch) {
                delay(30) // 30ms high frequency smooth update
                try {
                    var reachedEnd = false
                    synchronized(stateLock) {
                        if (!_isPlaying.value || expectedEpoch != trackEpoch) return@synchronized
                        val speed = if (_playbackSpeed.value.isFinite() && _playbackSpeed.value > 0f) _playbackSpeed.value else 1.0f
                        val elapsed = (SystemClock.elapsedRealtime() - lastPlaybackUpdateTime).coerceAtLeast(0L)
                        val newPos = basePositionMs + (elapsed * speed).toLong()
                        val dur = _duration.value
                        if (dur > 0L && newPos <= dur) {
                            _playbackProgress.value = newPos.coerceAtLeast(0L)
                        } else if (dur > 0L && newPos > dur) {
                            _playbackProgress.value = dur
                            _isPlaying.value = false
                            tickerJob = null
                            reachedEnd = true
                        }
                    }
                    if (reachedEnd) {
                        SessionStateStorage.scheduleSave(immediate = true)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastAutoRefreshMs >= 2500L) {
                            lastAutoRefreshMs = now
                            triggerRefreshActiveSessions()
                        }
                        break
                    } else {
                        SessionStateStorage.scheduleSave(immediate = false)
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    @Volatile
    private var auraJob: Job? = null

    fun processAlbumArtBitmap(bitmap: Bitmap) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val trackSignature: String
        val expectedEpoch: Long
        val artKey: String
        val existingBmp: Bitmap?
        synchronized(stateLock) {
            trackSignature = "${_currentTitle.value.trim()} ${_currentArtist.value.trim()}".trim()
            expectedEpoch = trackEpoch
            artKey = "$trackSignature::${bitmap.width}x${bitmap.height}_${bitmap.generationId}"
            existingBmp = _albumArtBitmap.value
            if (artKey == lastProcessedArtKey && existingBmp != null && !existingBmp.isRecycled) {
                return
            }
        }

        try {
            var tempSoftware: Bitmap? = null
            val workSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                bitmap.config == Bitmap.Config.HARDWARE
            ) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)?.also { tempSoftware = it }
            } else {
                bitmap
            }
            if (workSource == null || workSource.isRecycled) return

            var safeBitmap: Bitmap? = null
            try {
                safeBitmap = if (workSource.width > 256 || workSource.height > 256) {
                    val scale = 256f / maxOf(workSource.width, workSource.height).toFloat()
                    val targetW = (workSource.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (workSource.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(workSource, targetW, targetH, true)
                } else {
                    workSource.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (_: Throwable) {
                safeBitmap = null
            } finally {
                if (tempSoftware != null && tempSoftware !== bitmap && tempSoftware !== safeBitmap && tempSoftware?.isRecycled == false) {
                    try { tempSoftware?.recycle() } catch (_: Throwable) {}
                }
            }
            if (safeBitmap == null) return

            val accepted = synchronized(stateLock) {
                if (safeBitmap.isRecycled || expectedEpoch != trackEpoch) {
                    false
                } else {
                    lastProcessedArtKey = artKey
                    _albumArtBitmap.value = safeBitmap
                    true
                }
            }
            if (!accepted) {
                if (!safeBitmap.isRecycled && safeBitmap !== existingBmp) {
                    try { safeBitmap.recycle() } catch (_: Throwable) {}
                }
                return
            }
            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtBitmapChanged(
                bitmap = safeBitmap,
                trackSignature = trackSignature,
                onPaletteExtracted = { palette ->
                    if (expectedEpoch == trackEpoch) {
                        _extractedColor.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
                        _dynamicPrimaryColor.value = palette.vibrantPrimary
                        _dynamicSecondaryColor.value = palette.lightVibrantSecondary
                        _auraColors.value = palette.auraMeshColors
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    private fun generateAuraColorsFromText(text: String) {
        if (text.isBlank()) return
        val palette = com.example.util.DominantColorExtractor.extractFromText(text)
        _extractedColor.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
        _dynamicPrimaryColor.value = palette.vibrantPrimary
        _dynamicSecondaryColor.value = palette.lightVibrantSecondary
        _auraColors.value = palette.auraMeshColors
    }

    private fun generateAuraColorsFromBitmap(bitmap: Bitmap, expectedEpoch: Long) {
        if (bitmap.isRecycled) return
        val expectedSig = "${_currentTitle.value.trim()} ${_currentArtist.value.trim()}".trim()
        auraJob?.cancel()
        auraJob = scope.launch(Dispatchers.Default) {
            try {
                val palette = com.example.util.DominantColorExtractor.extractFromBitmap(bitmap)
                if (expectedEpoch == trackEpoch) {
                    _extractedColor.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
                    _dynamicPrimaryColor.value = palette.vibrantPrimary
                    _dynamicSecondaryColor.value = palette.lightVibrantSecondary
                    _auraColors.value = palette.auraMeshColors
                }
            } catch (_: Throwable) {
                if (expectedEpoch == trackEpoch && expectedSig.isNotBlank()) {
                    generateAuraColorsFromText(expectedSig)
                }
            }
        }
    }

    fun captureSessionSnapshot(): PersistedSessionSnapshot {
        return synchronized(stateLock) {
            PersistedSessionSnapshot(
                title = _currentTitle.value,
                artist = _currentArtist.value,
                album = _currentAlbum.value,
                albumArtUrl = _albumArtUrl.value,
                durationMs = _duration.value,
                progressMs = _playbackProgress.value,
                lyricsOffsetMs = _lyricsOffset.value,
                sourceAppName = _sourceAppName.value,
                sourcePackageName = _sourcePackageName.value,
                useNativeScript = _useNativeScript.value,
                showMeaning = _showMeaning.value,
                showTranslation = _showTranslation.value,
                isWordByWordSync = _isWordByWordSync.value,
                demoIndex = currentDemoIndex,
                lyrics = _lyrics.value
            )
        }
    }

    fun restorePersistedSession(snapshot: PersistedSessionSnapshot) {
        synchronized(stateLock) {
            trackEpoch++
            lastProcessedArtKey = ""
            tickerJob?.cancel()
            tickerJob = null
            _isPlaying.value = false
            _useNativeScript.value = snapshot.useNativeScript
            _showMeaning.value = snapshot.showMeaning
            _showTranslation.value = snapshot.showTranslation
            _isWordByWordSync.value = snapshot.isWordByWordSync
            currentDemoIndex = snapshot.demoIndex.coerceIn(0, (DEMO_TRACKS.size - 1).coerceAtLeast(0))

            if (snapshot.title.isNotBlank()) {
                val restoredDur = if (snapshot.durationMs > 0L) snapshot.durationMs else 180000L
                val restoredProg = snapshot.progressMs.coerceIn(0L, restoredDur)
                _currentTitle.value = snapshot.title
                _currentArtist.value = snapshot.artist
                _currentAlbum.value = snapshot.album
                _albumArtUrl.value = snapshot.albumArtUrl
                _duration.value = restoredDur
                _playbackProgress.value = restoredProg
                basePositionMs = restoredProg
                lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
                _lyricsOffset.value = snapshot.lyricsOffsetMs.coerceIn(-15000L, 15000L)
                _sourceAppName.value = snapshot.sourceAppName
                _sourcePackageName.value = snapshot.sourcePackageName
                _lyrics.value = snapshot.lyrics
                _isLoadingLyrics.value = false
                _extractedColor.value = generateColorFromText("${snapshot.title} ${snapshot.artist}")
                generateAuraColorsFromText("${snapshot.title} ${snapshot.artist}")
                val restoredCoverUrl = sanitizeHttpArtUrl(snapshot.albumArtUrl)
                _albumArtUrl.value = restoredCoverUrl
                if (restoredCoverUrl.isNotBlank()) {
                    val expectedEpoch = trackEpoch
                    com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                        albumArtUrl = restoredCoverUrl,
                        title = snapshot.title,
                        artist = snapshot.artist,
                        onBitmapLoaded = { bmp ->
                            if (expectedEpoch == trackEpoch) processAlbumArtBitmap(bmp)
                        },
                        onLoadFailed = {
                            if (expectedEpoch == trackEpoch) refreshTrackCoverArtIfFailed(restoredCoverUrl)
                        }
                    )
                } else {
                    com.example.ui.theme.AlbumArtThemeManager.onTrackMetadataChanged(snapshot.title, snapshot.artist)
                    val expectedEpoch = trackEpoch
                    coverFetchJob?.cancel()
                    coverFetchJob = scope.launch(Dispatchers.IO) {
                        val cover = sanitizeHttpArtUrl(
                            try { LrcLibClient.fetchTrackCoverArt(snapshot.artist, snapshot.title) } catch (_: Throwable) { "" }
                        )
                        if (expectedEpoch == trackEpoch && cover.isNotEmpty()) {
                            _albumArtUrl.value = cover
                            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                                albumArtUrl = cover,
                                title = snapshot.title,
                                artist = snapshot.artist,
                                onBitmapLoaded = { bmp ->
                                    if (expectedEpoch == trackEpoch) processAlbumArtBitmap(bmp)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    fun resetForTest() {
        synchronized(stateLock) {
            trackEpoch++
            lastProcessedArtKey = ""
            lastCoverFetchSignature = ""
            lastCoverFetchTime = 0L
            lastFailedCoverUrlKey = ""
            tickerJob?.cancel()
            tickerJob = null
            lyricsFetchJob?.cancel()
            lyricsFetchJob = null
            coverFetchJob?.cancel()
            coverFetchJob = null
            auraJob?.cancel()
            auraJob = null
            _isPlaying.value = false
            _currentTitle.value = ""
            _currentArtist.value = ""
            _currentAlbum.value = ""
            _albumArtUrl.value = ""
            _albumArtBitmap.value = null
            _playbackProgress.value = 0L
            _duration.value = 0L
            _lyrics.value = emptyList()
            _isLoadingLyrics.value = false
            _lyricsOffset.value = 0L
            _sourceAppName.value = ""
            _sourcePackageName.value = ""
            _isPremiumActive.value = false
            onPlayPauseAction = null
            onNextTrackAction = null
            onPreviousTrackAction = null
            onSeekToAction = null
            onRefreshSessionsAction = null
        }
    }

    // ==========================================
    // BUILT-IN DEMO TRACKS FOR INSTANT TESTING
    // ==========================================

    val DEMO_TRACKS = listOf(
        DemoTrack(
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(0),
            durationMs = 200000L,
            rawLrc = """
                [00:00.00] <00:00.00>♪ <00:04.00>Synthwave <00:08.50>Intro <00:12.00>♪
                [00:13.50] <00:13.50>Yeah
                [00:15.80] <00:15.80>I've <00:16.40>been <00:17.10>tryna <00:18.00>call
                [00:19.40] <00:19.40>I've <00:19.90>been <00:20.40>on <00:20.90>my <00:21.50>own <00:22.10>for <00:22.60>long <00:23.10>enough
                [00:23.70] <00:23.70>Maybe <00:24.40>you <00:25.00>can <00:25.60>show <00:26.20>me <00:26.90>how <00:27.50>to <00:28.10>love, <00:28.90>maybe
                [00:29.80] <00:29.80>I'm <00:30.50>going <00:31.30>through <00:32.20>withdrawals
                [00:33.90] <00:33.90>You <00:34.40>don't <00:34.90>even <00:35.50>have <00:36.10>to <00:36.70>do <00:37.20>too <00:37.70>much
                [00:38.20] <00:38.20>You <00:38.70>can <00:39.30>turn <00:39.90>me <00:40.50>on <00:41.10>with <00:41.70>just <00:42.30>a <00:42.80>touch, <00:43.60>baby
                [00:44.50] <00:44.50>I <00:45.00>look <00:45.60>around <00:46.50>and <00:47.10>Sin <00:47.80>City's <00:48.70>cold <00:49.40>and <00:50.00>empty
                [00:50.90] <00:50.90>No <00:51.40>one's <00:52.00>around <00:52.70>to <00:53.20>judge <00:53.60>me
                [00:53.90] <00:53.90>I <00:54.40>can't <00:55.00>see <00:55.70>clearly <00:56.50>when <00:57.10>you're <00:57.70>gone
                [00:58.20] <00:58.20>I <00:58.80>said, <00:59.60>ooh, <01:01.00>I'm <01:01.70>blinded <01:02.80>by <01:03.60>the <01:04.40>lights
                [01:05.60] <01:05.60>No, <01:06.40>I <01:07.00>can't <01:07.80>sleep <01:08.80>until <01:09.70>I <01:10.40>feel <01:11.20>your <01:12.00>touch
                [01:12.80] <01:12.80>I <01:13.40>said, <01:14.20>ooh, <01:15.50>I'm <01:16.30>drowning <01:17.40>in <01:18.20>the <01:19.00>night
                [01:20.10] <01:20.10>Oh, <01:20.90>when <01:21.60>I'm <01:22.30>like <01:23.10>this, <01:24.00>you're <01:24.80>the <01:25.50>one <01:26.20>I <01:26.80>trust
                [01:27.40] <01:27.40>Hey, <01:29.50>hey, <01:31.80>hey
                [01:34.80] <01:34.80>I'm <01:35.60>running <01:36.50>out <01:37.30>of <01:38.00>time
                [01:38.90] <01:38.90>'Cause <01:39.50>I <01:40.00>can <01:40.60>see <01:41.20>the <01:41.70>sun <01:42.20>light <01:42.60>up <01:42.90>the <01:43.10>sky
                [01:43.20] <01:43.20>So <01:43.70>I <01:44.30>hit <01:44.90>the <01:45.50>road <01:46.20>in <01:46.90>overdrive, <01:48.20>baby
                [01:49.50] <01:49.50>The <01:50.20>city's <01:51.30>cold <01:52.50>and <01:53.60>empty
                [01:55.90] <01:55.90>No <01:56.40>one's <01:57.00>around <01:57.70>to <01:58.20>judge <01:58.60>me
                [01:58.90] <01:58.90>I <01:59.10>can't <01:59.30>see <01:59.50>clearly <01:59.70>when <01:59.85>you're <01:59.95>gone
            """.trimIndent()
        ),
        DemoTrack(
            title = "Stay",
            artist = "The Kid LAROI & Justin Bieber",
            album = "F*CK LOVE 3: OVER YOU",
            coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(1),
            durationMs = 141000L,
            rawLrc = """
                [00:00.00] ♪ Upbeat Pop Intro ♪
                [00:04.20]I do the same thing I told you that I never would
                [00:08.50]I told you I'd change, even when I knew I never could
                [00:13.10]Know that I can't find nobody else as good as you
                [00:17.80]I need you to stay, need you to stay, hey
                [00:22.40]I get drunk, wake up, I'm wasted still
                [00:26.70]I realize the time that I wasted here
                [00:31.00]I feel like you can't feel the way I feel
                [00:35.40]Oh, I'll be fucked up if you can't be right here
                [00:40.20]Oh, ooh-woah (oh, ooh-woah, ooh-woah)
                [00:44.50]Oh, ooh-woah (oh, ooh-woah, ooh-woah)
                [00:48.80]Oh, ooh-woah (oh, ooh-woah, ooh-woah)
                [00:53.20]Oh, I'll be fucked up if you can't be right here
                [00:58.10]When I'm away from you, I miss your touch (ooh)
                [01:02.50]You're the reason I believe in love
                [01:06.80]It's been difficult for me to trust (ooh)
                [01:11.20]And I'm afraid that I'ma fuck it up
            """.trimIndent()
        ),
        DemoTrack(
            title = "As It Was",
            artist = "Harry Styles",
            album = "Harry's House",
            coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(2),
            durationMs = 167000L,
            rawLrc = """
                [00:00.00]Come on, Harry, we wanna say goodnight to you
                [00:06.50]Holdin' me back
                [00:09.80]Gravity's holdin' me back
                [00:13.40]I want you to hold out the palm of your hand
                [00:17.20]Why don't we leave it at that?
                [00:20.50]Nothin' to say
                [00:23.80]When everything gets in the way
                [00:27.40]Seems you cannot be replaced
                [00:30.80]And I'm the one who will stay, oh-oh-oh
                [00:35.00]You know it's not the same as it was
                [00:41.80]In this world, it's just us
                [00:45.40]You know it's not the same as it was
                [00:52.20]In this world, it's just us
                [00:55.80]You know it's not the same as it was
                [00:59.50]As it was, as it was
                [01:03.20]You know it's not the same
            """.trimIndent()
        )
    )

    @Volatile
    private var currentDemoIndex = 0

    fun loadDemoTrack(index: Int) {
        val track = DEMO_TRACKS.getOrNull(index) ?: return
        synchronized(stateLock) {
            trackEpoch++
            lastProcessedArtKey = ""
            lyricsFetchJob?.cancel()
            coverFetchJob?.cancel()
            auraJob?.cancel()
            currentDemoIndex = index
            _sourceAppName.value = "Demo Player"
            _sourcePackageName.value = "com.example.demo"
            _albumArtBitmap.value = null
            _currentTitle.value = track.title
            _currentArtist.value = track.artist
            _currentAlbum.value = track.album
            _albumArtUrl.value = track.coverUrl
            _duration.value = track.durationMs
            _lyricsOffset.value = 0L
            _isLoadingLyrics.value = false
            _lyrics.value = LrcLibClient.parseLrcText(track.rawLrc).map {
                com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value)
            }
            _lastMetadataUpdateTime.value = System.currentTimeMillis()
            _extractedColor.value = generateColorFromText("${track.title} ${track.artist}")
            generateAuraColorsFromText("${track.title} ${track.artist}")
        }
        val expectedEpoch = trackEpoch
        val initialDemoCover = sanitizeHttpArtUrl(track.coverUrl)
        _albumArtUrl.value = initialDemoCover
        if (initialDemoCover.isNotBlank()) {
            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                albumArtUrl = initialDemoCover,
                title = track.title,
                artist = track.artist,
                onBitmapLoaded = { loadedBmp ->
                    if (expectedEpoch == trackEpoch) processAlbumArtBitmap(loadedBmp)
                },
                onLoadFailed = {
                    if (expectedEpoch == trackEpoch) refreshTrackCoverArtIfFailed(initialDemoCover)
                }
            )
        } else {
            refreshTrackCoverArtIfFailed("")
        }
        setProgress(0L)
        setPlaying(true)
        SessionStateStorage.scheduleSave(immediate = true)
    }

    private fun loadNextDemoTrack() {
        val next = (currentDemoIndex + 1) % DEMO_TRACKS.size
        loadDemoTrack(next)
    }

    private fun loadPrevDemoTrack() {
        val prev = if (currentDemoIndex - 1 < 0) DEMO_TRACKS.size - 1 else currentDemoIndex - 1
        loadDemoTrack(prev)
    }
}
