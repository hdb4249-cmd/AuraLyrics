package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.LyricsDatabase
import com.example.data.Repository
import com.example.data.TimedLine
import com.example.data.UserSettingsEntity
import com.example.service.MediaStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class LyricsViewModel(application: Application) : AndroidViewModel(application) {

    private val database = LyricsDatabase.getDatabase(application)
    private val repository = Repository(database.lyricsDao())

    // UI Preferences from Room Database
    val userSettings = repository.userSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettingsEntity()
    )

    // Lyrics Synchronization & Feature Preferences
    private val sharedPrefs = application.getSharedPreferences("lyrics_premium_prefs", Context.MODE_PRIVATE)

    val isPremiumActive = MutableStateFlow(true).asStateFlow()

    // Lyrics Catalog Preferences
    private val _isPublicAsianEndpointsEnabled = MutableStateFlow(
        sharedPrefs.getBoolean("provider_asian_endpoints_enabled", true)
    )
    val isPublicAsianEndpointsEnabled = _isPublicAsianEndpointsEnabled.asStateFlow()

    private val _isCommunityResolversEnabled = MutableStateFlow(
        sharedPrefs.getBoolean("provider_community_resolvers_enabled", true)
    )
    val isCommunityResolversEnabled = _isCommunityResolversEnabled.asStateFlow()

    fun togglePublicAsianEndpoints(enabled: Boolean) {
        _isPublicAsianEndpointsEnabled.value = enabled
        com.example.api.LrcLibClient.isPublicAsianEndpointsEnabled = enabled
        sharedPrefs.edit().putBoolean("provider_asian_endpoints_enabled", enabled).apply()
    }

    fun toggleCommunityResolvers(enabled: Boolean) {
        _isCommunityResolversEnabled.value = enabled
        com.example.api.LrcLibClient.isCommunityResolversEnabled = enabled
        sharedPrefs.edit().putBoolean("provider_community_resolvers_enabled", enabled).apply()
    }

    // Player State flows from MediaStateHolder
    val currentTitle = MediaStateHolder.currentTitle
    val currentArtist = MediaStateHolder.currentArtist
    val currentAlbum = MediaStateHolder.currentAlbum
    val albumArtUrl = MediaStateHolder.albumArtUrl
    val albumArtBitmap = MediaStateHolder.albumArtBitmap
    val isPlaying = MediaStateHolder.isPlaying
    val playbackProgress = MediaStateHolder.playbackProgress
    val duration = MediaStateHolder.duration
    val lyrics = MediaStateHolder.lyrics
    val extractedColor = MediaStateHolder.extractedColor
    val dynamicPrimaryColor = MediaStateHolder.dynamicPrimaryColor
    val dynamicSecondaryColor = MediaStateHolder.dynamicSecondaryColor
    val auraColors = MediaStateHolder.auraColors
    val lyricsOffset = MediaStateHolder.lyricsOffset
    val demoTracks = MediaStateHolder.DEMO_TRACKS

    // Third-party MediaController & NotificationListener telemetry flows
    val sourceAppName = MediaStateHolder.sourceAppName
    val sourcePackageName = MediaStateHolder.sourcePackageName
    val isListenerConnected = MediaStateHolder.isListenerConnected
    val activeSessionCount = MediaStateHolder.activeSessionCount
    val lastMetadataUpdateTime = MediaStateHolder.lastMetadataUpdateTime

    // Dedicated Real-time AuraLyrics Synchronization Engine & State
    private val syncService = com.example.service.LyricsSyncService.getInstance(application)
    val syncRepository = syncService.repository
    val activeLyricState = syncService.activeLyricState

    // Candidate Lyrics for re-searching & selecting alternative synced versions
    private val _lyricsCandidates = MutableStateFlow<List<com.example.api.LyricsCandidate>>(emptyList())
    val lyricsCandidates = _lyricsCandidates.asStateFlow()

    private val _isSearchingCandidates = MutableStateFlow(false)
    val isSearchingCandidates = _isSearchingCandidates.asStateFlow()

    private val _candidateSearchQuery = MutableStateFlow("")
    val candidateSearchQuery = _candidateSearchQuery.asStateFlow()

    // Ambient Song Audio Fingerprinting & Recognition Engine
    private val recognitionEngine = com.example.service.AudioRecognitionEngine(application)
    val recognitionState = recognitionEngine.state
    val isListeningToAmbient = recognitionEngine.isRecording

    // Multi-Script Native (Devanagari/Authentic) vs Romanized (English) Lyric State
    val useNativeScriptLyrics = MediaStateHolder.useNativeScript

    fun toggleScriptLyrics() {
        MediaStateHolder.toggleUseNativeScript()
    }

    fun setUseNativeScriptLyrics(useNative: Boolean) {
        MediaStateHolder.setUseNativeScript(useNative)
    }

    val showMeaning = MediaStateHolder.showMeaning

    fun startAmbientAudioRecognition() {
        recognitionEngine.startListening()
    }

    fun stopAmbientAudioRecognition() {
        recognitionEngine.stopListening()
    }

    // Current Multi-Script Synced Lyrics list
    private val _multiScriptLyrics = MutableStateFlow<List<com.example.data.SyncedLyricLine>>(
        emptyList()
    )
    val multiScriptLyrics = _multiScriptLyrics.asStateFlow()
    val recognizedCatalog = recognitionEngine.recognizedCatalog

    init {
        com.example.service.SystemAodSyncManager.init(application)
        viewModelScope.launch {
            recognitionEngine.state.collect { state ->
                if (state is com.example.service.RecognitionState.Success) {
                    _multiScriptLyrics.value = state.song.multiScriptLyrics
                    MediaStateHolder.setLyricsList(
                        state.song.multiScriptLyrics.map { it.toTimedLine(useNativeScriptLyrics.value) }
                    )
                }
            }
        }
        viewModelScope.launch {
            MediaStateHolder.currentTitle.collect { title ->
                _lyricsCandidates.value = emptyList()
                _isSearchingCandidates.value = false
            }
        }
        viewModelScope.launch {
            MediaStateHolder.lyrics.collect { liveLines ->
                if (liveLines.isEmpty()) {
                    _multiScriptLyrics.value = emptyList()
                } else {
                    _multiScriptLyrics.value = liveLines.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
                }
            }
        }
        viewModelScope.launch {
            useNativeScriptLyrics.drop(1).collect { useNative ->
                val lines = _multiScriptLyrics.value
                if (lines.isNotEmpty() && MediaStateHolder.currentTitle.value.isNotBlank()) {
                    MediaStateHolder.setLyricsList(lines.map { it.toTimedLine(useNative) })
                }
            }
        }
    }

    fun matchSpecificRecognizedSong(index: Int) {
        recognitionEngine.matchSpecificSong(index)
    }

    fun setMultiScriptLyrics(lines: List<com.example.data.SyncedLyricLine>) {
        _multiScriptLyrics.value = lines
        MediaStateHolder.setLyricsList(lines.map { it.toTimedLine(useNativeScriptLyrics.value) })
    }

    fun loadDemoTrack(index: Int) {
        MediaStateHolder.loadDemoTrack(index)
    }

    fun refreshActiveMediaSessions() {
        com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(getApplication())
        MediaStateHolder.triggerRefreshActiveSessions()
    }

    fun refreshLyrics(onComplete: (() -> Unit)? = null) {
        val title = currentTitle.value
        val artist = currentArtist.value
        viewModelScope.launch(Dispatchers.IO) {
            val songKey = "${artist.trim().lowercase()} - ${title.trim().lowercase()}"
            try {
                database.lyricsDao().deleteCachedLyrics(songKey)
                repository.invalidateLyricsCache(artist, title)
            } catch (e: Exception) {
                android.util.Log.w("LyricsViewModel", "Cache invalidation error: ${e.message}")
            }
            MediaStateHolder.forceRefreshLyrics(onComplete)
        }
    }

    fun syncToLine(targetTimeMs: Long) {
        MediaStateHolder.syncToLine(targetTimeMs)
    }

    val showTranslation: StateFlow<Boolean> = repository.userSettingsFlow.map { it.showTranslation }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    fun toggleTranslation() {
        val next = !userSettings.value.showTranslation
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(showTranslation = next))
        }
        MediaStateHolder.setShowTranslation(next)
    }

    fun toggleMeaning() {
        val next = !userSettings.value.showMeaning
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(showMeaning = next))
        }
        MediaStateHolder.setShowMeaning(next)
    }

    fun toggleTranslationInAod() {
        val next = !userSettings.value.showTranslationInAod
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(showTranslationInAod = next))
        }
    }

    fun toggleMeaningInAod() {
        val next = !userSettings.value.showMeaningInAod
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(showMeaningInAod = next))
        }
    }

    val isWordByWordSync: StateFlow<Boolean> = MediaStateHolder.isWordByWordSync

    fun toggleWordByWordSync() {
        val next = !MediaStateHolder.isWordByWordSync.value
        MediaStateHolder.setWordByWordSync(next)
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isWordByWordSyncEnabled = next))
        }
    }

    fun setWordByWordSync(enabled: Boolean) {
        MediaStateHolder.setWordByWordSync(enabled)
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isWordByWordSyncEnabled = enabled))
        }
    }

    // Offline Favorites setup
    val favoriteSongs = repository.allFavorites.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val isCurrentFavorite: StateFlow<Boolean> = combine(currentArtist, currentTitle) { artist, title ->
        Pair(artist, title)
    }.flatMapLatest { (artist, title) ->
        repository.isSongFavorite(artist, title)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Toggle current song in favorites
    fun toggleCurrentFavorite() {
        viewModelScope.launch {
            val artist = currentArtist.value
            val title = currentTitle.value
            if (artist.isNotEmpty() && title.isNotEmpty()) {
                repository.toggleFavorite(artist, title, lyrics.value)
            }
        }
    }

    // Toggle custom song in favorites
    fun toggleFavorite(artist: String, title: String, timedLines: List<TimedLine>) {
        viewModelScope.launch {
            repository.toggleFavorite(artist, title, timedLines)
        }
    }

    // Instantly simulate playing a favorite song locally with fully saved synced lyrics
    fun playFavoriteLocally(artist: String, title: String, rawTimedLyrics: String) {
        viewModelScope.launch {
            val list = mutableListOf<TimedLine>()
            rawTimedLyrics.lines().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.split("|", limit = 2)
                if (parts.size == 2) {
                    val timeMs = parts[0].toLongOrNull() ?: 0L
                    val text = parts[1]
                    list.add(TimedLine(timeMs, text))
                }
            }
            val sorted = list.sortedBy { it.timeMs }
            val lengthMs = if (sorted.isNotEmpty()) sorted.last().timeMs + 5000L else 180000L
            
            MediaStateHolder.updatePlayback(title, artist, lengthMs)
            MediaStateHolder.setLyricsList(sorted)
        }
    }

    // Lyrics Fetch states backed directly by unified MediaStateHolder pipeline
    val isLoadingLyrics: StateFlow<Boolean> = MediaStateHolder.isLoadingLyrics

    private val _apiError = MutableStateFlow<String?>(null)
    val apiError = _apiError.asStateFlow()

    private var fetchLyricsJob: Job? = null

    fun fetchLyrics(artist: String, title: String) {
        val targetTitle = title.trim()
        val targetArtist = artist.trim()
        if (targetTitle.isBlank()) return

        fetchLyricsJob?.cancel()
        fetchLyricsJob = viewModelScope.launch {
            _apiError.value = null
            try {
                // 1. Check if song matches our rich multi-script recognized catalog first
                val catalogMatch = recognizedCatalog.firstOrNull {
                    it.title.equals(targetTitle, ignoreCase = true) ||
                    (it.title.lowercase().contains(targetTitle.lowercase()) && targetTitle.length > 3)
                }
                if (catalogMatch != null) {
                    if (MediaStateHolder.currentTitle.value.trim().equals(targetTitle, ignoreCase = true)) {
                        _multiScriptLyrics.value = catalogMatch.multiScriptLyrics
                        MediaStateHolder.setLyricsList(
                            catalogMatch.multiScriptLyrics.map { it.toTimedLine(useNativeScriptLyrics.value) }
                        )
                    }
                    return@launch
                }

                // 2. Delegate through unified repository pipeline and verify track did not change mid-flight
                val durationMs = MediaStateHolder.duration.value
                val durationSecs = if (durationMs > 0L) durationMs / 1000L else 180L
                val rawList = repository.getLyrics(targetArtist, targetTitle)
                    .ifEmpty { com.example.api.LrcLibClient.fetchLyrics(targetArtist, targetTitle, durationSecs) }

                val stillSameTrack = MediaStateHolder.currentTitle.value.trim().equals(targetTitle, ignoreCase = true)
                if (stillSameTrack && rawList.isNotEmpty()) {
                    val syncedMulti = rawList.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
                    _multiScriptLyrics.value = syncedMulti
                    MediaStateHolder.setLyricsList(
                        syncedMulti.map { it.toTimedLine(useNativeScriptLyrics.value) }
                    )
                }
            } catch (_: Exception) {
                _apiError.value = "Unable to fetch synchronized lyrics right now. Try Re-Search Lyrics."
            }
        }
    }

    // Toggle Play/Pause on active media session
    fun togglePlayPause() {
        MediaStateHolder.triggerPlayPause()
    }

    fun skipToNext() {
        MediaStateHolder.triggerNextTrack()
    }

    fun skipToPrevious() {
        MediaStateHolder.triggerPreviousTrack()
    }

    // Seek Playback position
    fun seekTo(progressMs: Long) {
        MediaStateHolder.triggerSeekTo(progressMs)
    }

    // Change song simulation or manual search
    fun simulatePlaybackChange(title: String, artist: String, lengthMs: Long) {
        MediaStateHolder.updatePlayback(title, artist, lengthMs)
    }

    // Re-search lyrics & retrieve candidates to fix short, missing, or out-of-sync lyrics
    fun searchLyricsCandidates(query: String) {
        val trimmed = query.trim()
        _candidateSearchQuery.value = trimmed
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSearchingCandidates.value = true
            try {
                val results = com.example.api.LrcLibClient.searchLyricsCandidates(trimmed)
                _lyricsCandidates.value = results
            } catch (_: Throwable) {
                _lyricsCandidates.value = emptyList()
            } finally {
                _isSearchingCandidates.value = false
            }
        }
    }

    fun reSearchCurrentTrack(customQuery: String? = null) {
        val q = if (!customQuery.isNullOrBlank()) {
            customQuery.trim()
        } else {
            val t = currentTitle.value.trim()
            val a = currentArtist.value.trim()
            "$t $a".trim()
        }
        if (q.isNotBlank()) {
            searchLyricsCandidates(q)
        }
    }

    fun applySelectedCandidate(candidate: com.example.api.LyricsCandidate) {
        if (candidate.lyrics.isNotEmpty()) {
            val syncedMulti = candidate.lyrics.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
            _multiScriptLyrics.value = syncedMulti
            MediaStateHolder.setLyricsList(
                syncedMulti.map { it.toTimedLine(useNativeScriptLyrics.value) }
            )
            // Update title/artist if candidate metadata is richer
            if (candidate.title.isNotBlank() && currentTitle.value.isBlank()) {
                MediaStateHolder.updatePlayback(candidate.title, candidate.artist, candidate.durationSecs * 1000L)
            }
        }
    }

    // Update settings in Room database
    fun updateTheme(themeName: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(selectedTheme = themeName, isDynamicTheme = false))
        }
    }

    fun toggleDynamicTheme(enabled: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isDynamicTheme = enabled))
        }
    }

    fun toggleHapticEngine(enabled: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isHapticEngineEnabled = enabled))
        }
    }

    fun updateFont(fontName: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(selectedFont = fontName))
        }
    }

    fun updateScreenSaver(saverName: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(screenSaver = saverName))
        }
    }

    fun updateLyricsLayout(layout: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(lyricsLayout = layout))
        }
    }

    fun updateDisplayStyle(style: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(displayStyle = style))
        }
    }

    fun updateOverlayOpacity(opacity: Float) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayOpacity = opacity))
        }
    }

    fun updateAodStyle(style: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodStyle = style))
        }
    }

    fun updateTouchLocked(locked: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isTouchLocked = locked))
        }
    }

    fun updateGhostLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isGhostLockEnabled = enabled))
        }
    }

    fun updateOverlayHexColor(hex: String) {
        viewModelScope.launch {
            val current = userSettings.value
            val formatted = if (!hex.startsWith("#") && hex.isNotBlank()) "#$hex" else hex
            repository.saveUserSettings(current.copy(overlayHexColor = formatted))
        }
    }

    fun updateLyricsFontSize(size: Float) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(lyricsFontSize = size))
        }
    }

    fun updateLyricsFontWeight(weight: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(lyricsFontWeight = weight))
        }
    }

    fun updateOverlayFontSize(size: Float) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayFontSize = size))
        }
    }

    fun updateOverlayFontWeight(weight: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayFontWeight = weight))
        }
    }

    fun updateOverlayColorPalette(palette: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayColorPalette = palette))
        }
    }

    fun updateOverlayBackgroundStyle(style: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayBackgroundStyle = style))
        }
    }

    fun updateOverlayShowShadow(show: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(overlayShowShadow = show))
        }
    }

    fun toggleKeepScreenAwakeOnLyrics(enabled: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(keepScreenAwakeOnLyrics = enabled))
        }
    }

    fun resetOverlayToDefaults() {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(
                current.copy(
                    overlayFontSize = 22f,
                    overlayFontWeight = "Bold",
                    overlayColorPalette = "Dynamic Neon",
                    overlayBackgroundStyle = "Frosted Glass",
                    overlayOpacity = 0.75f,
                    overlayShowShadow = true
                )
            )
        }
    }

    fun updateLyricsDisplayStyle(style: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(lyricsDisplayStyle = style, displayStyle = style))
        }
    }

    fun updateFloatingAlignment(alignment: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(floatingAlignment = alignment))
        }
    }

    fun updateFloatingLineMode(lineMode: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(floatingLineMode = lineMode))
        }
    }

    fun updateAodLyricsAlignment(alignment: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodLyricsAlignment = alignment))
        }
    }

    fun updateAodLyricsLineMode(lineMode: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodLyricsLineMode = lineMode))
        }
    }

    fun updateAodBackgroundEffect(effect: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodBackgroundEffect = effect))
        }
    }

    fun updatePanelBackgroundEffect(effect: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(panelBackgroundEffect = effect))
        }
    }

    fun setLyricsDisplayStyle(style: String) = updateLyricsDisplayStyle(style)
    fun setFloatingAlignment(alignment: String) = updateFloatingAlignment(alignment)
    fun setFloatingLineMode(lineMode: String) = updateFloatingLineMode(lineMode)
    fun setAodLyricsAlignment(alignment: String) = updateAodLyricsAlignment(alignment)
    fun setAodLyricsLineMode(lineMode: String) = updateAodLyricsLineMode(lineMode)
    fun setAodBackgroundEffect(effect: String) = updateAodBackgroundEffect(effect)
    fun setPanelBackgroundEffect(effect: String) = updatePanelBackgroundEffect(effect)
    fun updateSelectedFont(fontName: String) = updateFont(fontName)

    val deviceAodCapability = com.example.service.SystemAodSyncManager.deviceAodCapabilityFlow
    val isBatterySaverActive = com.example.service.SystemAodSyncManager.batterySaverActiveFlow
    val ambientLux = com.example.service.SystemAodSyncManager.currentAmbientLuxFlow

    fun updateAodBrightnessMode(mode: String) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodBrightnessMode = mode))
        }
    }

    fun updateAodManualBrightness(brightness: Float) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodManualBrightness = brightness.coerceIn(0.01f, 1.0f)))
        }
    }

    fun updateAodRespectBatterySaver(respect: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodRespectBatterySaver = respect))
        }
    }

    fun updateAodRespectSystemAod(respect: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodRespectSystemAod = respect))
        }
    }

    fun updateAodForceWhenNoSystemAod(force: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(aodForceWhenNoSystemAod = force))
        }
    }

    fun updateAllCapsLyrics(enabled: Boolean) {
        viewModelScope.launch {
            val current = userSettings.value
            repository.saveUserSettings(current.copy(isAllCapsLyrics = enabled))
        }
    }

    fun clearCachedHistory() {
        viewModelScope.launch {
            database.lyricsDao().clearCachedLyrics()
            // Force reload current
            fetchLyrics(currentArtist.value, currentTitle.value)
        }
    }
}
