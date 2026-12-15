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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LyricsViewModel(application: Application) : AndroidViewModel(application) {

    private val database = LyricsDatabase.getDatabase(application)
    private val repository = Repository(database.lyricsDao())
    private val settingsMutex = Mutex()

    // UI Preferences from Room Database — Eagerly shared so backgrounding never drops/resets active state
    val userSettings = repository.userSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettingsEntity()
    )

    // Lyrics Synchronization & Feature Preferences (lazily initialized off the main thread)
    private val sharedPrefs by lazy {
        application.getSharedPreferences("lyrics_premium_prefs", Context.MODE_PRIVATE)
    }
    private val accountRepository = com.example.firebase.AccountRepository(application)

    val authUser: StateFlow<com.example.firebase.AuthUserInfo?> = accountRepository.observeAuthState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val entitlementState: StateFlow<com.example.firebase.AccountEntitlementState> = authUser
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(com.example.firebase.AccountEntitlementState.SignedOut)
            } else {
                accountRepository.observeUserAccount(user.uid)
                    .onStart { emit(com.example.firebase.AccountEntitlementState.Loading) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = com.example.firebase.AccountEntitlementState.SignedOut
        )

    private val _testPremiumOverride = MutableStateFlow(false)
    val testPremiumOverride = _testPremiumOverride.asStateFlow()

    val isCloudPremium: StateFlow<Boolean> = entitlementState
        .map { (it as? com.example.firebase.AccountEntitlementState.Loaded)?.account?.premiumActive == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val isPremiumActive: StateFlow<Boolean> = combine(isCloudPremium, testPremiumOverride) { cloudPro, testOverride ->
        cloudPro || (BuildConfig.DEBUG && testOverride)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false
    )

    private val _isAuthBusy = MutableStateFlow(false)
    val isAuthBusy = _isAuthBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError = _authError.asStateFlow()

    fun setTestPremiumOverride(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
        _testPremiumOverride.value = enabled
        sharedPrefs.edit().putBoolean("qa_test_premium_override", enabled).apply()
        MediaStateHolder.setPremiumActive(isCloudPremium.value || enabled)
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun signInWithGoogle(activity: android.app.Activity) {
        launchSignInFlow { com.example.auth.AuthCoordinator.signInWithGoogle(activity) }
    }

    fun signInWithMicrosoft(activity: android.app.Activity) {
        launchSignInFlow { com.example.auth.AuthCoordinator.signInWithMicrosoft(activity) }
    }

    fun signInWithFacebook(activity: android.app.Activity) {
        launchSignInFlow { com.example.auth.AuthCoordinator.signInWithFacebook(activity) }
    }

    private fun launchSignInFlow(
        block: suspend () -> com.example.auth.AuthSignInOutcome
    ) {
        if (_isAuthBusy.value) return
        viewModelScope.launch {
            _isAuthBusy.value = true
            _authError.value = null
            try {
                when (val outcome = block()) {
                    is com.example.auth.AuthSignInOutcome.Success -> {
                        val syncResult = accountRepository.syncUserProfileOnSignIn(
                            firebaseUser = outcome.user,
                            preferredProviderId = outcome.provider.providerId
                        )
                        syncResult.onFailure { err ->
                            _authError.value = err.message ?: "Signed in, but failed to sync cloud account."
                        }
                    }
                    is com.example.auth.AuthSignInOutcome.Cancelled -> Unit
                    is com.example.auth.AuthSignInOutcome.Error -> {
                        _authError.value = outcome.message
                    }
                }
            } finally {
                _isAuthBusy.value = false
            }
        }
    }

    fun refreshCloudEntitlement() {
        val uid = authUser.value?.uid ?: return
        if (_isAuthBusy.value) return
        viewModelScope.launch {
            _isAuthBusy.value = true
            _authError.value = null
            try {
                val res = accountRepository.refreshUserAccount(uid)
                res.onFailure { err ->
                    _authError.value = err.message ?: "Could not refresh cloud status."
                }
            } finally {
                _isAuthBusy.value = false
            }
        }
    }

    fun signOutAccount() {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _authError.value = null
            try {
                com.example.auth.AuthCoordinator.signOut(getApplication())
            } finally {
                _isAuthBusy.value = false
            }
        }
    }

    // Lyrics Catalog Preferences (hydrated asynchronously on IO)
    private val _isPublicAsianEndpointsEnabled = MutableStateFlow(true)
    val isPublicAsianEndpointsEnabled = _isPublicAsianEndpointsEnabled.asStateFlow()

    private val _isCommunityResolversEnabled = MutableStateFlow(true)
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

    fun clearRecognitionError() {
        recognitionEngine.clearError()
    }

    fun consumeRecognitionSuccess() {
        recognitionEngine.dismissSuccess()
    }

    // Current Multi-Script Synced Lyrics list
    private val _multiScriptLyrics = MutableStateFlow<List<com.example.data.SyncedLyricLine>>(
        emptyList()
    )
    val multiScriptLyrics = _multiScriptLyrics.asStateFlow()
    val recognizedCatalog = recognitionEngine.recognizedCatalog

    init {
        com.example.service.SessionStateStorage.attachContext(application)
        viewModelScope.launch(Dispatchers.IO) {
            fun safeReadBoolPref(key: String, default: Boolean): Boolean {
                return try {
                    sharedPrefs.getBoolean(key, default)
                } catch (_: ClassCastException) {
                    try { sharedPrefs.edit().remove(key).apply() } catch (_: Throwable) {}
                    default
                } catch (_: Throwable) {
                    default
                }
            }
            if (BuildConfig.DEBUG) {
                _testPremiumOverride.value = safeReadBoolPref("qa_test_premium_override", false)
            }
            val asianEnabled = safeReadBoolPref("provider_asian_endpoints_enabled", true)
            val communityEnabled = safeReadBoolPref("provider_community_resolvers_enabled", true)
            _isPublicAsianEndpointsEnabled.value = asianEnabled
            _isCommunityResolversEnabled.value = communityEnabled
            com.example.api.LrcLibClient.isPublicAsianEndpointsEnabled = asianEnabled
            com.example.api.LrcLibClient.isCommunityResolversEnabled = communityEnabled
            try {
                com.example.service.SystemAodSyncManager.init(application)
            } catch (_: Throwable) {}
        }
        viewModelScope.launch {
            isPremiumActive.collect { active ->
                MediaStateHolder.setPremiumActive(active)
            }
        }
        viewModelScope.launch {
            var hasRestoredInitialFlags = false
            repository.userSettingsFlow.collect { latestSettings ->
                com.example.service.SessionStateStorage.saveAodQuickSettings(application, latestSettings)
                if (!hasRestoredInitialFlags) {
                    hasRestoredInitialFlags = true
                    MediaStateHolder.setWordByWordSync(latestSettings.isWordByWordSyncEnabled)
                    MediaStateHolder.setShowTranslation(latestSettings.showTranslation)
                    MediaStateHolder.setShowMeaning(latestSettings.showMeaning)
                }
            }
        }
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
            MediaStateHolder.currentTitle.collect { _ ->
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

    fun alignToLine(targetTimeMs: Long) {
        MediaStateHolder.alignToLineAndPlay(targetTimeMs)
    }

    fun nudgePlayback(deltaMs: Long) {
        MediaStateHolder.nudgePlaybackProgress(deltaMs)
    }

    fun restartPlayback() {
        MediaStateHolder.restartExternalPlayback()
    }

    val showTranslation: StateFlow<Boolean> = repository.userSettingsFlow.map { it.showTranslation }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false
    )

    private fun updateSettingsSafely(transform: (UserSettingsEntity) -> UserSettingsEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsMutex.withLock {
                val current = try {
                    repository.userSettingsFlow.first()
                } catch (_: Throwable) {
                    userSettings.value
                }
                val updated = transform(current)
                repository.saveUserSettings(updated)
                com.example.service.SessionStateStorage.saveAodQuickSettings(getApplication(), updated)
            }
        }
    }

    fun toggleTranslation() {
        val next = !MediaStateHolder.showTranslation.value
        MediaStateHolder.setShowTranslation(next)
        updateSettingsSafely { it.copy(showTranslation = next) }
    }

    fun toggleMeaning() {
        val next = !MediaStateHolder.showMeaning.value
        MediaStateHolder.setShowMeaning(next)
        updateSettingsSafely { it.copy(showMeaning = next) }
    }

    fun toggleTranslationInAod() {
        updateSettingsSafely { it.copy(showTranslationInAod = !it.showTranslationInAod) }
    }

    fun toggleMeaningInAod() {
        updateSettingsSafely { it.copy(showMeaningInAod = !it.showMeaningInAod) }
    }

    val isWordByWordSync: StateFlow<Boolean> = MediaStateHolder.isWordByWordSync

    fun toggleWordByWordSync() {
        val next = !MediaStateHolder.isWordByWordSync.value
        MediaStateHolder.setWordByWordSync(next)
        updateSettingsSafely { it.copy(isWordByWordSyncEnabled = next) }
    }

    fun setWordByWordSync(enabled: Boolean) {
        MediaStateHolder.setWordByWordSync(enabled)
        updateSettingsSafely { it.copy(isWordByWordSyncEnabled = enabled) }
    }

    // Offline Favorites setup
    val favoriteSongs = repository.allFavorites.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val isCurrentFavorite: StateFlow<Boolean> = combine(currentArtist, currentTitle) { artist, title ->
        Pair(artist, title)
    }.flatMapLatest { (artist, title) ->
        repository.isSongFavorite(artist, title)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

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

    // Instantly play a favorite song locally with fully saved synced lyrics (JSON or legacy pipe format)
    fun playFavoriteLocally(artist: String, title: String, rawTimedLyrics: String) {
        viewModelScope.launch {
            val sorted = com.example.data.LyricsCodec.deserialize(rawTimedLyrics)
            val lengthMs = if (sorted.isNotEmpty()) {
                sorted.last().let { it.timeMs + it.durationMs.coerceAtLeast(5000L) }
            } else {
                180000L
            }

            MediaStateHolder.updatePlayback(
                title = title,
                artist = artist,
                lengthMs = lengthMs,
                sourceLabel = "Saved Favorite",
                preloadedLyrics = sorted
            )
            if (sorted.isNotEmpty()) {
                _multiScriptLyrics.value = sorted.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
            }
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
                    MediaStateHolder.matchesBuiltInCatalog(it.title, it.artist, targetTitle, targetArtist)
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

    private var candidateSearchJob: Job? = null

    // Re-search lyrics & retrieve candidates to fix short, missing, or out-of-sync lyrics
    fun searchLyricsCandidates(query: String) {
        val trimmed = query.trim()
        _candidateSearchQuery.value = trimmed
        if (trimmed.isEmpty()) return
        val prefDurSecs = duration.value.takeIf { it > 0L }?.div(1000L)
        candidateSearchJob?.cancel()
        val thisJob = viewModelScope.launch {
            _isSearchingCandidates.value = true
            try {
                val results = com.example.api.LrcLibClient.searchLyricsCandidates(
                    query = trimmed,
                    preferredDurationSecs = prefDurSecs
                )
                _lyricsCandidates.value = results
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _lyricsCandidates.value = emptyList()
            } finally {
                if (candidateSearchJob === coroutineContext[Job]) {
                    _isSearchingCandidates.value = false
                }
            }
        }
        candidateSearchJob = thisJob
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
            val mappedLines = syncedMulti.map { it.toTimedLine(useNativeScriptLyrics.value) }
            val lastLineEndMs = mappedLines.lastOrNull()?.let { it.timeMs + it.durationMs.coerceAtLeast(4000L) } ?: 0L
            val targetDurationMs = maxOf(candidate.durationSecs * 1000L, lastLineEndMs + 8000L, 180000L)
            val currentT = currentTitle.value.trim()
            val shouldLoadAsNewExternalTrack = currentT.isBlank() ||
                (MediaStateHolder.isExternalStandaloneMode() && !candidate.title.trim().equals(currentT, ignoreCase = true))

            if (shouldLoadAsNewExternalTrack && candidate.title.isNotBlank()) {
                MediaStateHolder.updateFromNotification(
                    title = candidate.title.trim(),
                    artist = candidate.artist.trim(),
                    album = candidate.album.trim(),
                    position = 0L,
                    isPlaying = true,
                    receivedDuration = targetDurationMs,
                    sourceApp = "Manual Search",
                    sourcePackage = ""
                )
            }
            _multiScriptLyrics.value = syncedMulti
            MediaStateHolder.applyCandidateLyrics(mappedLines)
            if (MediaStateHolder.isExternalStandaloneMode()) {
                MediaStateHolder.setPlaying(true)
            }
        }
    }

    // Update settings in Room database cleanly via Mutex lock
    fun updateTheme(themeName: String) = updateSettingsSafely { it.copy(selectedTheme = themeName, isDynamicTheme = false) }

    fun toggleDynamicTheme(enabled: Boolean) = updateSettingsSafely { it.copy(isDynamicTheme = enabled) }

    fun toggleHapticEngine(enabled: Boolean) = updateSettingsSafely { it.copy(isHapticEngineEnabled = enabled) }

    fun updateFont(fontName: String) = updateSettingsSafely { it.copy(selectedFont = fontName) }

    fun updateScreenSaver(saverName: String) = updateSettingsSafely { it.copy(screenSaver = saverName) }

    fun updateLyricsLayout(layout: String) = updateSettingsSafely { it.copy(lyricsLayout = layout) }

    fun updateDisplayStyle(style: String) = updateSettingsSafely { it.copy(displayStyle = style) }

    fun updateOverlayOpacity(opacity: Float) = updateSettingsSafely { it.copy(overlayOpacity = opacity) }

    fun updateAodStyle(style: String) = updateSettingsSafely { it.copy(aodStyle = style) }

    fun updateTouchLocked(locked: Boolean) = updateSettingsSafely { it.copy(isTouchLocked = locked) }

    fun updateGhostLockEnabled(enabled: Boolean) = updateSettingsSafely { it.copy(isGhostLockEnabled = enabled) }

    fun updateOverlayHexColor(hex: String) {
        val formatted = if (!hex.startsWith("#") && hex.isNotBlank()) "#$hex" else hex
        updateSettingsSafely { it.copy(overlayHexColor = formatted) }
    }

    fun updateLyricsFontSize(size: Float) = updateSettingsSafely { it.copy(lyricsFontSize = size) }

    fun updateLyricsFontWeight(weight: String) = updateSettingsSafely { it.copy(lyricsFontWeight = weight) }

    fun updateOverlayFontSize(size: Float) = updateSettingsSafely { it.copy(overlayFontSize = size) }

    fun updateOverlayFontWeight(weight: String) = updateSettingsSafely { it.copy(overlayFontWeight = weight) }

    fun updateOverlayColorPalette(palette: String) = updateSettingsSafely { it.copy(overlayColorPalette = palette) }

    fun updateOverlayBackgroundStyle(style: String) = updateSettingsSafely { it.copy(overlayBackgroundStyle = style) }

    fun updateOverlayShowShadow(show: Boolean) = updateSettingsSafely { it.copy(overlayShowShadow = show) }

    fun toggleKeepScreenAwakeOnLyrics(enabled: Boolean) = updateSettingsSafely { it.copy(keepScreenAwakeOnLyrics = enabled) }

    fun resetOverlayToDefaults() = updateSettingsSafely {
        it.copy(
            overlayFontSize = 22f,
            overlayFontWeight = "Bold",
            overlayColorPalette = "Dynamic Neon",
            overlayBackgroundStyle = "Frosted Glass",
            overlayOpacity = 0.75f,
            overlayShowShadow = true
        )
    }

    fun updateLyricsDisplayStyle(style: String) = updateSettingsSafely { it.copy(lyricsDisplayStyle = style, displayStyle = style) }

    fun updateFloatingAlignment(alignment: String) = updateSettingsSafely { it.copy(floatingAlignment = alignment) }

    fun updateFloatingLineMode(lineMode: String) = updateSettingsSafely { it.copy(floatingLineMode = lineMode) }

    fun updateAodLyricsAlignment(alignment: String) = updateSettingsSafely { it.copy(aodLyricsAlignment = alignment) }

    fun updateAodLyricsLineMode(lineMode: String) = updateSettingsSafely { it.copy(aodLyricsLineMode = lineMode) }

    fun updateAodBackgroundEffect(effect: String) = updateSettingsSafely { it.copy(aodBackgroundEffect = effect) }

    fun updateAodEffectsEnabled(enabled: Boolean) = updateSettingsSafely { it.copy(aodEffectsEnabled = enabled) }

    fun updateAodOledPowerSaver(enabled: Boolean) = updateSettingsSafely { it.copy(aodOledPowerSaver = enabled) }

    fun updatePanelBackgroundEffect(effect: String) = updateSettingsSafely { it.copy(panelBackgroundEffect = effect) }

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
    val isDeviceStationary = com.example.service.SystemAodSyncManager.isDeviceStationaryFlow
    val hasMotionSensor = com.example.service.SystemAodSyncManager.hasMotionSensorFlow

    fun updateAodBrightnessMode(mode: String) = updateSettingsSafely { it.copy(aodBrightnessMode = mode) }

    fun updateAodManualBrightness(brightness: Float) =
        updateSettingsSafely { it.copy(aodManualBrightness = brightness.coerceIn(0.01f, 1.0f)) }

    fun updateAodRespectBatterySaver(respect: Boolean) = updateSettingsSafely { it.copy(aodRespectBatterySaver = respect) }

    fun updateAodRespectSystemAod(respect: Boolean) = updateSettingsSafely { it.copy(aodRespectSystemAod = respect) }

    fun updateAodForceWhenNoSystemAod(force: Boolean) = updateSettingsSafely { it.copy(aodForceWhenNoSystemAod = force) }

    fun updateAllCapsLyrics(enabled: Boolean) = updateSettingsSafely { it.copy(isAllCapsLyrics = enabled) }

    fun clearCachedHistory() {
        viewModelScope.launch {
            database.lyricsDao().clearCachedLyrics()
            // Force reload current
            fetchLyrics(currentArtist.value, currentTitle.value)
        }
    }

    override fun onCleared() {
        recognitionEngine.release()
        super.onCleared()
    }
}
