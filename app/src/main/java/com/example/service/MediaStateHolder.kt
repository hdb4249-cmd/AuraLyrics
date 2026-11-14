package com.example.service

import android.graphics.Bitmap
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
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("MediaStateHolder", "Handled coroutine error: ${throwable.message}")
    }
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + exceptionHandler)
    private var tickerJob: Job? = null
    private var lastPlaybackUpdateTime: Long = SystemClock.elapsedRealtime()
    private var basePositionMs: Long = 0L
    @Volatile
    private var lastAutoRefreshMs: Long = 0L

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

    fun setSystemOverlayRunning(running: Boolean) {
        _isSystemOverlayRunning.value = running
    }

    fun toggleWordByWordSync() {
        _isWordByWordSync.value = !_isWordByWordSync.value
    }

    fun setWordByWordSync(enabled: Boolean) {
        _isWordByWordSync.value = enabled
    }

    fun toggleUseNativeScript() {
        val next = !_useNativeScript.value
        _useNativeScript.value = next
        if (_lyrics.value.isNotEmpty()) {
            _lyrics.value = _lyrics.value.map { com.example.data.SyncedLyricLine.fromTimedLine(it).toTimedLine(next) }
        }
    }

    fun setUseNativeScript(useNative: Boolean) {
        _useNativeScript.value = useNative
        if (_lyrics.value.isNotEmpty()) {
            _lyrics.value = _lyrics.value.map { com.example.data.SyncedLyricLine.fromTimedLine(it).toTimedLine(useNative) }
        }
    }

    fun toggleShowMeaning() {
        _showMeaning.value = !_showMeaning.value
    }

    fun setShowMeaning(show: Boolean) {
        _showMeaning.value = show
    }

    fun toggleShowTranslation() {
        _showTranslation.value = !_showTranslation.value
    }

    fun setShowTranslation(show: Boolean) {
        _showTranslation.value = show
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

    fun updatePlayback(title: String, artist: String, lengthMs: Long = 180000L) {
        _currentTitle.value = title
        _currentArtist.value = artist
        _duration.value = lengthMs
        _playbackProgress.value = 0L
        _sourceAppName.value = "Manual Search"
        _sourcePackageName.value = ""
        _albumArtBitmap.value = null
        _albumArtUrl.value = ""
        _lastMetadataUpdateTime.value = System.currentTimeMillis()
        _extractedColor.value = generateColorFromText("$title $artist")
        generateAuraColorsFromText("$title $artist")
        com.example.ui.theme.AlbumArtThemeManager.onTrackMetadataChanged(title, artist)
        setPlaying(true)
        fetchLyricsForCurrentTrack(artist, title, lengthMs / 1000L)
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
        _lyricsOffset.value = offsetMs.coerceIn(-10000L, 10000L)
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        _lyricsOffset.value = (_lyricsOffset.value + deltaMs).coerceIn(-10000L, 10000L)
    }

    fun resetLyricsOffset() {
        _lyricsOffset.value = 0L
    }

    fun syncToLine(targetTimeMs: Long) {
        val currentProgress = playbackProgress.value
        val offset = targetTimeMs - currentProgress
        setLyricsOffset(offset)
    }

    // Transport control callbacks registered by MediaNotificationListener
    var onPlayPauseAction: (() -> Unit)? = null
    var onNextTrackAction: (() -> Unit)? = null
    var onPreviousTrackAction: (() -> Unit)? = null
    var onSeekToAction: ((Long) -> Unit)? = null
    var onRefreshSessionsAction: (() -> Unit)? = null

    fun triggerRefreshActiveSessions() {
        onRefreshSessionsAction?.invoke()
    }

    fun triggerPlayPause() {
        if (onPlayPauseAction != null) {
            onPlayPauseAction?.invoke()
        } else if (_sourceAppName.value == "Demo Player" && _currentTitle.value.isNotEmpty()) {
            setPlaying(!_isPlaying.value)
        } else {
            onRefreshSessionsAction?.invoke()
        }
    }

    fun triggerNextTrack() {
        if (onNextTrackAction != null) {
            onNextTrackAction?.invoke()
        } else if (_sourceAppName.value == "Demo Player" && _currentTitle.value.isNotEmpty() && _isPlaying.value) {
            loadNextDemoTrack()
        } else {
            // Verify and refresh active media sessions instead of injecting fake songs
            onRefreshSessionsAction?.invoke()
        }
    }

    fun triggerPreviousTrack() {
        if (onPreviousTrackAction != null) {
            onPreviousTrackAction?.invoke()
        } else if (_sourceAppName.value == "Demo Player" && _currentTitle.value.isNotEmpty() && _isPlaying.value) {
            loadPrevDemoTrack()
        } else {
            // Verify and refresh active media sessions instead of injecting fake songs
            onRefreshSessionsAction?.invoke()
        }
    }

    fun triggerSeekTo(posMs: Long) {
        try {
            onSeekToAction?.invoke(posMs)
        } catch (_: Throwable) {}
        setProgress(posMs)
    }

    fun setPlaying(playing: Boolean) {
        _isPlaying.value = playing
        if (playing) {
            lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
            basePositionMs = _playbackProgress.value
            startProgressTicker()
        } else {
            tickerJob?.cancel()
        }
    }

    fun setProgress(progress: Long) {
        val maxDuration = if (_duration.value > 0) _duration.value else Long.MAX_VALUE
        val clamped = progress.coerceIn(0L, maxDuration)
        _playbackProgress.value = clamped
        basePositionMs = clamped
        lastPlaybackUpdateTime = SystemClock.elapsedRealtime()
    }

    fun setLyricsList(list: List<TimedLine>) {
        _lyrics.value = list
    }

    fun updateFromNotification(
        title: String,
        artist: String,
        album: String = "",
        position: Long = 0L,
        isPlaying: Boolean = false,
        receivedDuration: Long = 180000L,
        artBitmap: Bitmap? = null,
        artUrl: String = "",
        speed: Float = 1.0f,
        sourceApp: String = "",
        sourcePackage: String = ""
    ) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()

        if (cleanTitle.isBlank()) {
            _currentTitle.value = ""
            _currentArtist.value = ""
            _lyrics.value = emptyList()
            _isLoadingLyrics.value = false
            setPlaying(false)
            return
        }

        val isNewTrack = !(_currentTitle.value.trim().equals(cleanTitle, ignoreCase = true) &&
                          _currentArtist.value.trim().equals(cleanArtist, ignoreCase = true))

        val currentProgress = _playbackProgress.value
        // Detect genuine song restart (seeking back to under 2s after playing substantially)
        val isReplayed = (position < 2000L && currentProgress > 15000L)

        if (isNewTrack) {
            _lyricsOffset.value = 0L
            _lyrics.value = emptyList()
            _isLoadingLyrics.value = true
        } else if (isReplayed) {
            _lyricsOffset.value = 0L
        }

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
        _duration.value = if (receivedDuration > 0) receivedDuration else 180000L
        _playbackSpeed.value = if (speed > 0f) speed else 1.0f
        _lastMetadataUpdateTime.value = System.currentTimeMillis()

        if (artBitmap != null) {
            processAlbumArtBitmap(artBitmap)
        } else if (artUrl.isNotEmpty()) {
            if (isNewTrack) _albumArtBitmap.value = null
            _albumArtUrl.value = artUrl
            generateAuraColorsFromText("$cleanTitle $cleanArtist")
            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                albumArtUrl = artUrl,
                title = cleanTitle,
                artist = cleanArtist,
                onBitmapLoaded = { loadedBmp -> processAlbumArtBitmap(loadedBmp) }
            )
        } else if (isNewTrack) {
            _albumArtBitmap.value = null
            _albumArtUrl.value = ""
            generateAuraColorsFromText("$cleanTitle $cleanArtist")
            com.example.ui.theme.AlbumArtThemeManager.onTrackMetadataChanged(cleanTitle, cleanArtist)
        }

        // Sync position if changed noticeably
        if (abs(_playbackProgress.value - position) > 800 || isNewTrack || isReplayed) {
            setProgress(position)
        }

        setPlaying(isPlaying)

        // Automatically fetch lyrics for a new track or if lyrics list is currently empty
        if ((isNewTrack || _lyrics.value.isEmpty()) && cleanTitle.isNotEmpty()) {
            fetchLyricsForCurrentTrack(cleanArtist, cleanTitle, _duration.value / 1000L)
            if (artBitmap == null && artUrl.isEmpty()) {
                val trackSig = "$cleanArtist::$cleanTitle"
                scope.launch(Dispatchers.IO) {
                    val cover = try { LrcLibClient.fetchTrackCoverArt(cleanArtist, cleanTitle) } catch (_: Throwable) { "" }
                    val stillSameTrack = "${_currentArtist.value.trim()}::${_currentTitle.value.trim()}".equals(trackSig, ignoreCase = true)
                    if (cover.isNotEmpty() && stillSameTrack) {
                        _albumArtUrl.value = cover
                        com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
                            albumArtUrl = cover,
                            title = cleanTitle,
                            artist = cleanArtist,
                            onBitmapLoaded = { loadedBmp ->
                                val nowSame = "${_currentArtist.value.trim()}::${_currentTitle.value.trim()}".equals(trackSig, ignoreCase = true)
                                if (nowSame) processAlbumArtBitmap(loadedBmp)
                            }
                        )
                    }
                }
            }
        }
    }

    private var lyricsFetchJob: Job? = null
    @Volatile
    private var currentFetchingSignature: String = ""
    @Volatile
    private var lastFailedFetchSignature: String = ""
    @Volatile
    private var lastFailedFetchTime: Long = 0L

    fun fetchLyricsForCurrentTrack(artist: String, title: String, durationSecs: Long? = null) {
        val targetTitle = title.trim()
        val targetArtist = artist.trim()
        if (targetTitle.isBlank()) {
            _lyrics.value = emptyList()
            _isLoadingLyrics.value = false
            currentFetchingSignature = ""
            return
        }

        val sig = "$targetArtist::$targetTitle"
        // If an in-flight network request is already running for this exact track, let it complete
        // instead of repeatedly aborting and restarting on every 100ms playback position tick!
        if (lyricsFetchJob?.isActive == true && currentFetchingSignature.equals(sig, ignoreCase = true)) {
            return
        }
        // If this song recently failed and returned empty within the last 15s, avoid thrashing on every tick
        if (lastFailedFetchSignature.equals(sig, ignoreCase = true) &&
            SystemClock.elapsedRealtime() - lastFailedFetchTime < 15000L) {
            return
        }

        lyricsFetchJob?.cancel()
        currentFetchingSignature = sig
        lyricsFetchJob = scope.launch(Dispatchers.IO) {
            _isLoadingLyrics.value = true
            try {
                val catalogMatch = AudioRecognitionEngine.DEFAULT_CATALOG.firstOrNull {
                    it.title.equals(targetTitle, ignoreCase = true) ||
                    (it.title.lowercase().contains(targetTitle.lowercase()) && targetTitle.length > 3)
                }
                if (catalogMatch != null) {
                    if (_currentTitle.value.trim().equals(targetTitle, ignoreCase = true) || _currentTitle.value.isBlank()) {
                        _lyrics.value = catalogMatch.multiScriptLyrics.map { it.toTimedLine(_useNativeScript.value) }
                        lastFailedFetchSignature = ""
                    }
                    return@launch
                }

                val list = LrcLibClient.fetchLyrics(targetArtist, targetTitle, durationSecs)
                val finalList = if (list.isEmpty()) {
                    val apiKey = try { com.example.BuildConfig.GEMINI_API_KEY } catch (_: Throwable) { "" }
                    if (apiKey.isNotBlank() && apiKey != "MY_GEMINI_API_KEY") {
                        com.example.api.GeminiClient.fetchLyricsFromGemini(targetArtist, targetTitle, apiKey)
                    } else {
                        emptyList()
                    }
                } else {
                    list
                }
                if (_currentTitle.value.trim().equals(targetTitle, ignoreCase = true) || _currentTitle.value.isBlank()) {
                    if (finalList.isNotEmpty()) {
                        _lyrics.value = finalList.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
                        lastFailedFetchSignature = ""
                    } else {
                        _lyrics.value = emptyList()
                        lastFailedFetchSignature = sig
                        lastFailedFetchTime = SystemClock.elapsedRealtime()
                    }
                }
            } catch (e: Throwable) {
                lastFailedFetchSignature = sig
                lastFailedFetchTime = SystemClock.elapsedRealtime()
            } finally {
                if (_currentTitle.value.trim().equals(targetTitle, ignoreCase = true)) {
                    _isLoadingLyrics.value = false
                }
            }
        }
    }

    fun applyCandidateLyrics(lines: List<TimedLine>) {
        if (lines.isNotEmpty()) {
            _lyrics.value = lines.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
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
            onRefreshSessionsAction?.invoke()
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
        val targetSig = "$artist::$title"
        lastFailedFetchSignature = ""
        currentFetchingSignature = ""
        if (title.isBlank()) {
            triggerRefreshActiveSessions()
            onComplete?.invoke()
            return
        }
        lyricsFetchJob?.cancel()
        currentFetchingSignature = targetSig
        _lyrics.value = emptyList()
        _isLoadingLyrics.value = true
        lyricsFetchJob = scope.launch(Dispatchers.IO) {
            try {
                val cover = try { LrcLibClient.fetchTrackCoverArt(artist, title) } catch (_: Throwable) { "" }
                val stillSameTrackForCover = "${_currentArtist.value.trim()}::${_currentTitle.value.trim()}".equals(targetSig, ignoreCase = true)
                if (cover.isNotEmpty() && stillSameTrackForCover) {
                    _albumArtUrl.value = cover
                }
                val list = LrcLibClient.fetchLyrics(artist, title, _duration.value / 1000L)
                val stillSameTrack = "${_currentArtist.value.trim()}::${_currentTitle.value.trim()}".equals(targetSig, ignoreCase = true)
                if (stillSameTrack && list.isNotEmpty()) {
                    _lyrics.value = list.map { com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value) }
                }
            } catch (e: Exception) {
                android.util.Log.e("MediaStateHolder", "forceRefreshLyrics failed: ${e.message}", e)
            } finally {
                if ("${_currentArtist.value.trim()}::${_currentTitle.value.trim()}".equals(targetSig, ignoreCase = true)) {
                    _isLoadingLyrics.value = false
                }
                onComplete?.invoke()
            }
        }
    }

    private fun startProgressTicker() {
        tickerJob?.cancel()
        if (!_isPlaying.value || _duration.value <= 0L) return
        tickerJob = scope.launch {
            while (isActive && _isPlaying.value) {
                delay(30) // 30ms high frequency smooth update
                try {
                    val speed = if (_playbackSpeed.value.isFinite() && _playbackSpeed.value > 0f) _playbackSpeed.value else 1.0f
                    val elapsed = (SystemClock.elapsedRealtime() - lastPlaybackUpdateTime)
                    val newPos = basePositionMs + (elapsed * speed).toLong()
                    if (_duration.value > 0 && newPos <= _duration.value) {
                        _playbackProgress.value = newPos.coerceAtLeast(0L)
                    } else if (_duration.value > 0 && newPos > _duration.value) {
                        _playbackProgress.value = _duration.value
                        setPlaying(false)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastAutoRefreshMs >= 2500L) {
                            lastAutoRefreshMs = now
                            scope.launch { triggerRefreshActiveSessions() }
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
    }

    private var auraJob: Job? = null

    fun processAlbumArtBitmap(bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val trackSignature = "${_currentTitle.value} ${_currentArtist.value}"
        try {
            val safeBitmap = try {
                if (bitmap.isRecycled) null
                else if (bitmap.width > 256 || bitmap.height > 256) {
                    Bitmap.createScaledBitmap(bitmap, 256, 256, true)
                } else {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (_: Throwable) {
                null
            } ?: return

            if (safeBitmap.isRecycled) return
            _albumArtBitmap.value = safeBitmap
            com.example.ui.theme.AlbumArtThemeManager.onAlbumArtBitmapChanged(
                bitmap = safeBitmap,
                trackSignature = trackSignature
            )
            generateAuraColorsFromBitmap(safeBitmap, trackSignature)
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

    private fun generateAuraColorsFromBitmap(bitmap: Bitmap, expectedTrackSignature: String) {
        if (bitmap.isRecycled) return
        auraJob?.cancel()
        auraJob = scope.launch(Dispatchers.Default) {
            try {
                val palette = com.example.util.DominantColorExtractor.extractFromBitmap(bitmap)
                val currentTrackSig = "${_currentTitle.value} ${_currentArtist.value}"
                if (currentTrackSig == expectedTrackSignature || expectedTrackSignature.isBlank()) {
                    _extractedColor.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
                    _dynamicPrimaryColor.value = palette.vibrantPrimary
                    _dynamicSecondaryColor.value = palette.lightVibrantSecondary
                    _auraColors.value = palette.auraMeshColors
                }
            } catch (_: Throwable) {
                val currentTrackSig = "${_currentTitle.value} ${_currentArtist.value}"
                if (currentTrackSig == expectedTrackSignature) {
                    generateAuraColorsFromText(currentTrackSig)
                }
            }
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
                [00:00.00] ♪ Synthwave Intro ♪
                [00:13.50]Yeah
                [00:15.80]I've been tryna call
                [00:19.40]I've been on my own for long enough
                [00:23.70]Maybe you can show me how to love, maybe
                [00:29.80]I'm going through withdrawals
                [00:33.90]You don't even have to do too much
                [00:38.20]You can turn me on with just a touch, baby
                [00:44.50]I look around and Sin City's cold and empty
                [00:50.90]No one's around to judge me
                [00:53.90]I can't see clearly when you're gone
                [00:58.20]I said, ooh, I'm blinded by the lights
                [01:05.60]No, I can't sleep until I feel your touch
                [01:12.80]I said, ooh, I'm drowning in the night
                [01:20.10]Oh, when I'm like this, you're the one I trust
                [01:27.40]Hey, hey, hey
                [01:34.80]I'm running out of time
                [01:38.90]'Cause I can see the sun light up the sky
                [01:43.20]So I hit the road in overdrive, baby
                [01:49.50]The city's cold and empty
                [01:55.90]No one's around to judge me
                [01:58.90]I can't see clearly when you're gone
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

    private var currentDemoIndex = 0

    fun loadDemoTrack(index: Int) {
        val track = DEMO_TRACKS.getOrNull(index) ?: return
        currentDemoIndex = index
        _sourceAppName.value = "Demo Player"
        _sourcePackageName.value = "com.example.demo"
        _albumArtBitmap.value = null
        _currentTitle.value = track.title
        _currentArtist.value = track.artist
        _currentAlbum.value = track.album
        _albumArtUrl.value = track.coverUrl
        _duration.value = track.durationMs
        _lyrics.value = LrcLibClient.parseLrcText(track.rawLrc).map {
            com.example.data.SyncedLyricLine.enrichTimedLine(it, _useNativeScript.value)
        }
        _lastMetadataUpdateTime.value = System.currentTimeMillis()
        generateAuraColorsFromText("${track.title} ${track.artist}")
        com.example.ui.theme.AlbumArtThemeManager.onAlbumArtUrlChanged(
            albumArtUrl = track.coverUrl,
            title = track.title,
            artist = track.artist,
            onBitmapLoaded = { loadedBmp -> processAlbumArtBitmap(loadedBmp) }
        )
        setProgress(0L)
        setPlaying(true)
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
