package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SyncedLyricLine
import com.example.service.MediaStateHolder
import com.example.service.RecognitionState
import com.example.ui.LyricsViewModel

/**
 * Spotify-Inspired High-Contrast Lyrics Stage
 *
 * Implements:
 * 1. Deep Burgundy / Rich Crimson Stage Canvas (#5A0808 to #3A1C1A) matching user's Spotify screenshots.
 * 2. Multi-Script Lyrics display (Devanagari Native vs. Romanized English) with one-tap toggle pill.
 * 3. 5 Animated Deterministic Karaoke Stage Themes (Galaxy Stars, Blossom Petals, Sunset Breeze, Retro Vinyl, Neon Arena).
 * 4. Active lyric line auto-centering with smooth Compose Animatable offset interpolation.
 * 5. Persistent "Music Changed? Hear Again" ambient audio recognition radar pill.
 * 6. Bold ExtraBold typography (28sp–32sp, lineHeight = 38sp, 100% white active, 45% white unsung).
 */
@Composable
fun SpotifyLyricsStage(
    viewModel: LyricsViewModel,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
    isPremiumActive: Boolean = false,
    onRequireUnlock: ((String) -> Unit)? = null,
    onRequestSongIdentifier: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null
) {
    BackHandler {
        onClose?.invoke()
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val title by viewModel.currentTitle.collectAsState()
    val artist by viewModel.currentArtist.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val progress by viewModel.playbackProgress.collectAsState()
    val offsetState by viewModel.lyricsOffset.collectAsState()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsState()
    val duration by viewModel.duration.collectAsState()
    val multiScriptLyrics by viewModel.multiScriptLyrics.collectAsState()
    val useNativeScript by viewModel.useNativeScriptLyrics.collectAsState()
    val recognitionState by viewModel.recognitionState.collectAsState()
    val isListening by viewModel.isListeningToAmbient.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    val showMeaning by viewModel.showMeaning.collectAsState()
    val isWordSyncEnabled by viewModel.isWordByWordSync.collectAsState()
    val hasSongWordSync = remember(multiScriptLyrics) { multiScriptLyrics.any { it.words.isNotEmpty() } }
    val isWordSyncUnavailableForSong = multiScriptLyrics.isNotEmpty() && !hasSongWordSync
    val effectiveWordSync = isWordSyncEnabled && isPremiumActive && hasSongWordSync
    val showWordSyncLock = !isPremiumActive || isWordSyncUnavailableForSong
    val dynamicPrimaryColor by viewModel.dynamicPrimaryColor.collectAsState()
    val dynamicSecondaryColor by viewModel.dynamicSecondaryColor.collectAsState()
    val auraColors by viewModel.auraColors.collectAsState()

    var wordSyncLockTapCount by remember(title, artist) { mutableStateOf(0) }
    var lastWordSyncLockTapMs by remember(title, artist) { mutableStateOf(0L) }
    var showWordSyncUnavailableLine by remember(title, artist) { mutableStateOf(false) }
    var wordSyncUnavailableTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(wordSyncUnavailableTrigger, showWordSyncUnavailableLine) {
        if (showWordSyncUnavailableLine) {
            kotlinx.coroutines.delay(3800L)
            showWordSyncUnavailableLine = false
            wordSyncLockTapCount = 0
        }
    }

    val handleWordSyncTap: () -> Unit = {
        if (isWordSyncUnavailableForSong || multiScriptLyrics.isEmpty()) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastWordSyncLockTapMs <= 1800L) {
                wordSyncLockTapCount += 1
            } else {
                wordSyncLockTapCount = 1
            }
            lastWordSyncLockTapMs = now
            if (wordSyncLockTapCount >= 2) {
                showWordSyncUnavailableLine = true
                wordSyncUnavailableTrigger += 1
            }
        } else if (!isPremiumActive && onRequireUnlock != null) {
            onRequireUnlock(com.example.firebase.PremiumCatalog.FEATURE_WORD_BY_WORD)
        } else {
            viewModel.toggleWordByWordSync()
        }
    }

    var showOutOfSyncHint by remember(title, artist) { mutableStateOf(true) }
    var highlightSearchButton by remember(title, artist) { mutableStateOf(false) }

    LaunchedEffect(title, artist, multiScriptLyrics.isNotEmpty()) {
        if (title.isNotBlank() && multiScriptLyrics.isNotEmpty()) {
            showOutOfSyncHint = true
            highlightSearchButton = false
            kotlinx.coroutines.delay(4000L)
            showOutOfSyncHint = false
            highlightSearchButton = true
            kotlinx.coroutines.delay(2400L)
            highlightSearchButton = false
        }
    }

    val adjustedProgress = (progress + offsetState).coerceAtLeast(0L)

    val effectiveThemeName = if (isPremiumActive || com.example.firebase.PremiumCatalog.isThemeFree(userSettings.selectedTheme)) {
        userSettings.selectedTheme
    } else {
        "Obsidian Cyber"
    }
    val effectiveScreenSaver = if (isPremiumActive || com.example.firebase.PremiumCatalog.isVisualizerFree(userSettings.screenSaver)) {
        userSettings.screenSaver
    } else {
        "Neon Audio Waveform"
    }
    val effectivePanelEffect = if (isPremiumActive || com.example.firebase.PremiumCatalog.isPanelEffectFree(userSettings.panelBackgroundEffect)) {
        userSettings.panelBackgroundEffect
    } else {
        "Pulse"
    }

    val resolvedTheme = com.example.ui.theme.AlbumArtThemeManager.rememberAnimatedDynamicTheme(
        selectedThemeName = effectiveThemeName,
        isDynamicTheme = userSettings.isDynamicTheme
    )

    val stageAccent = resolvedTheme.primaryColor
    val stageSecondary = resolvedTheme.secondaryColor

    // Determine Karaoke Stage Theme from current track
    val stageTheme = remember(title, artist) {
        KaraokeStageTheme.resolveFromTrack(title, artist)
    }

    // Active lyric index calculation with safe bounds and offset compensation
    val activeIndex = remember(multiScriptLyrics, adjustedProgress) {
        if (multiScriptLyrics.isEmpty()) -1
        else {
            val idx = multiScriptLyrics.indexOfLast { it.timeMs <= adjustedProgress }
            if (idx == -1) 0 else idx.coerceIn(0, multiScriptLyrics.lastIndex)
        }
    }

    // LazyColumn scroll state for automatic smooth centering (pauses only on user drag)
    val listState = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var isUserInteracting by remember { mutableStateOf(false) }

    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> isUserInteracting = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    kotlinx.coroutines.delay(3000)
                    isUserInteracting = false
                }
            }
        }
    }

    val activeItemSizePx by remember(activeIndex) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.find { it.index == activeIndex }?.size ?: 0
        }
    }
    val viewportHeightPx by remember {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    val beforePaddingPx by remember {
        derivedStateOf { listState.layoutInfo.beforeContentPadding }
    }

    LaunchedEffect(
        activeIndex,
        multiScriptLyrics.size,
        isUserInteracting,
        activeItemSizePx,
        viewportHeightPx,
        beforePaddingPx,
        userSettings.showTranslation,
        showMeaning,
        userSettings.lyricsLayout,
        useNativeScript,
        effectiveWordSync
    ) {
        if (multiScriptLyrics.isNotEmpty() && activeIndex in multiScriptLyrics.indices && !isUserInteracting && viewportHeightPx > 0) {
            try {
                val maxIdx = (multiScriptLyrics.size - 1).coerceAtLeast(0)
                val targetIndex = activeIndex.coerceIn(0, maxIdx)
                val itemInfo = listState.layoutInfo.visibleItemsInfo.find { it.index == targetIndex }
                val itemSizePx = itemInfo?.size ?: with(density) { 84.dp.roundToPx() }
                val resolvedBeforePad = if (beforePaddingPx > 0) beforePaddingPx else viewportHeightPx / 2
                val scrollOffset = computeCenterScrollOffsetPx(
                    viewportHeightPx = viewportHeightPx,
                    beforeContentPaddingPx = resolvedBeforePad,
                    itemSizePx = itemSizePx
                )
                val firstVisible = listState.firstVisibleItemIndex
                if (kotlin.math.abs(targetIndex - firstVisible) > 6) {
                    listState.scrollToItem(targetIndex, scrollOffset)
                } else {
                    listState.animateScrollToItem(
                        index = targetIndex,
                        scrollOffset = scrollOffset
                    )
                }
            } catch (_: Throwable) {}
        }
    }

    var showReSearchDialog by remember { mutableStateOf(false) }

    val rotationController = rememberLyricsRotationController()
    val isLandscape = rotationController.isLandscape
    val externalTvDisplay = rememberExternalTvDisplay()
    var isTvCastEnabled by remember { mutableStateOf(true) }

    // True edge-to-edge immersive fullscreen when rotated horizontally or mirroring to TV
    ImmersiveFullscreenEffect(
        hideSystemBars = isLandscape || externalTvDisplay != null,
        keepScreenOn = true
    )

    val effectiveStageAuraColors = if (userSettings.isDynamicTheme) auraColors else emptyList()
    val tvTimedLines = remember(multiScriptLyrics, useNativeScript) {
        multiScriptLyrics.map { it.toTimedLine(useNativeScript) }
    }
    val tvResolvedWeight = remember(userSettings.lyricsFontWeight) {
        com.example.ui.theme.OverlayThemeConfig.resolveFontWeight(userSettings.lyricsFontWeight)
    }

    BindTvLyricsPresentation(
        externalDisplay = externalTvDisplay,
        enabled = isTvCastEnabled,
        state = TvLyricsDisplayState(
            theme = resolvedTheme,
            title = title,
            artist = artist,
            progress = progress,
            duration = duration,
            offsetMs = offsetState,
            isPlaying = isPlaying,
            lyricsList = tvTimedLines,
            fontFamily = fontFamily,
            baseFontSize = userSettings.lyricsFontSize,
            fontWeight = tvResolvedWeight,
            isAllCaps = userSettings.isAllCapsLyrics,
            isWordSyncEnabled = effectiveWordSync,
            showTranslation = userSettings.showTranslation,
            useNativeScript = useNativeScript,
            screenSaverType = effectiveScreenSaver,
            panelBackgroundEffect = effectivePanelEffect,
            auraColors = effectiveStageAuraColors
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(resolvedTheme.backgroundColor)
    ) {
        // 1. Dynamic Animated Karaoke Stage Canvas tinted with User Theme or Album Cover Palette
        KaraokeStageCanvas(
            theme = stageTheme,
            isPlaying = isPlaying,
            dynamicPrimary = stageAccent,
            dynamicSecondary = stageSecondary,
            auraColors = effectiveStageAuraColors,
            modifier = Modifier.fillMaxSize()
        )

        // 1b. User-configured Visualizer & Ambient Effects routed to In-App Lyrics Stage (entitlement-enforced)
        if (effectiveScreenSaver != "None") {
            CanvasScreensaver(
                saverType = effectiveScreenSaver,
                theme = resolvedTheme,
                isDimmedAod = false,
                modifier = Modifier.fillMaxSize(),
                isPlaying = isPlaying,
                auraColors = effectiveStageAuraColors,
                activeLineIndex = activeIndex
            )
        }
        if (effectivePanelEffect != "None" &&
            (effectiveScreenSaver == "None" || !effectivePanelEffect.equals("Pulse", ignoreCase = true))
        ) {
            AmbientBackgroundEffect(
                effectName = effectivePanelEffect,
                primaryColor = stageAccent,
                secondaryColor = stageSecondary,
                isAodMode = false,
                modifier = Modifier.fillMaxSize(),
                isPlaying = isPlaying,
                auraColors = effectiveStageAuraColors,
                activeLineIndex = activeIndex
            )
        }

        // 2. Main High-Craft Spotify Lyrics Layout (Adapts cleanly to Portrait & Landscape / TV)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(
                    horizontal = if (isLandscape) 24.dp else 20.dp,
                    vertical = if (isLandscape) 8.dp else 12.dp
                )
        ) {
            // Top Stage Header: Close • (TV Cast when connected) • Rotate
            val headerActions: @Composable () -> Unit = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (externalTvDisplay != null) {
                        IconButton(
                            onClick = { isTvCastEnabled = !isTvCastEnabled },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (isTvCastEnabled) stageAccent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                                .border(
                                    1.dp,
                                    if (isTvCastEnabled) stageAccent else stageAccent.copy(alpha = 0.4f),
                                    CircleShape
                                )
                                .testTag("lyrics_stage_tv_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = if (isTvCastEnabled) Icons.Default.CastConnected else Icons.Default.Cast,
                                contentDescription = if (isTvCastEnabled) "TV Fullscreen Active" else "Show Fullscreen on TV",
                                tint = if (isTvCastEnabled) stageAccent else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = rotationController.toggleRotation,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (isLandscape) stageAccent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f),
                                CircleShape
                            )
                            .border(
                                1.dp,
                                if (isLandscape) stageAccent else stageAccent.copy(alpha = 0.4f),
                                CircleShape
                            )
                            .testTag("lyrics_stage_rotate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ScreenRotation,
                            contentDescription = if (isLandscape) "Switch to Portrait" else "Rotate to Landscape",
                            tint = if (isLandscape) stageAccent else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (!isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onClose != null) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .border(1.dp, stageAccent.copy(alpha = 0.4f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Lyrics Stage",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    headerActions()
                }
            }

            // Scrollable Shortcut Pills Row: (Close in landscape) • Romanize • Translate • Context • Word • (TV/Rotate in landscape)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (isLandscape) 6.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLandscape && onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .border(1.dp, stageAccent.copy(alpha = 0.4f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Lyrics Stage",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                // 1. Native vs Romanized Script Switch Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (!useNativeScript) stageAccent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, if (!useNativeScript) stageAccent else stageAccent.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .clickable { viewModel.toggleScriptLyrics() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("script_toggle_pill")
                ) {
                    Text(
                        text = if (useNativeScript) "देव" else "Eng",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = stageAccent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (useNativeScript) "Romanize" else "Romanized",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 2. Translate Shortcut Pill
                val isTranslateActive = userSettings.showTranslation
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isTranslateActive) stageSecondary.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, if (isTranslateActive) stageSecondary else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .clickable { viewModel.toggleTranslation() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("translate_toggle_pill")
                ) {
                    Icon(
                        imageVector = Icons.Default.Translate,
                        contentDescription = "Toggle Translation",
                        tint = if (isTranslateActive) stageSecondary else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Translate",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isTranslateActive) stageSecondary else Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 3. Context / Meaning Shortcut Pill
                val isMeaningActive = showMeaning
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isMeaningActive) stageAccent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, if (isMeaningActive) stageAccent else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .clickable { viewModel.toggleMeaning() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("context_toggle_pill")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Toggle Context",
                        tint = if (isMeaningActive) stageAccent else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Context",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isMeaningActive) stageAccent else Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 4. Word-by-Word Sync Shortcut Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (effectiveWordSync) stageAccent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, if (effectiveWordSync) stageAccent else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .clickable { handleWordSyncTap() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("word_sync_toggle_pill")
                ) {
                    Icon(
                        imageVector = if (showWordSyncLock) Icons.Default.Lock else Icons.Default.SpatialAudio,
                        contentDescription = "Word by Word Sync",
                        tint = if (effectiveWordSync) stageAccent else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (effectiveWordSync) "Word Sync" else "Line Sync",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (effectiveWordSync) stageAccent else Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                }
                if (isLandscape) {
                    headerActions()
                }
            }

            // Lyrics Scroll Stage (Generous vertical rhythm, 28sp–32sp ExtraBold, Spotify style with Dynamic Cover Highlight)
            val showMeaningState = showMeaning
            val userSettingsState = userSettings

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (multiScriptLyrics.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isLoadingLyrics) {
                            CircularProgressIndicator(
                                color = stageAccent,
                                modifier = Modifier.size(36.dp),
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (title.isNotBlank()) "Loading synchronized lyrics for \"$title\"..." else "Searching lyrics...",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Auto-detecting and synchronizing track timestamps",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, stageAccent.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .padding(vertical = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicOff,
                                        contentDescription = "No Lyrics Found",
                                        tint = stageAccent.copy(alpha = 0.85f),
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = if (title.isBlank()) "Play a track to view synchronized lyrics" else "No lyrics found for \"$title\"",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    if (title.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Verified synchronized lyrics are unavailable for this exact title.",
                                            color = Color.White.copy(alpha = 0.60f),
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        val stageBtnFg = if (0.299f * stageAccent.red + 0.587f * stageAccent.green + 0.114f * stageAccent.blue > 0.52f) Color.Black else Color.White
                                        Button(
                                            onClick = {
                                                showReSearchDialog = true
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = stageAccent,
                                                contentColor = stageBtnFg
                                            ),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                            modifier = Modifier.heightIn(min = 44.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.Search,
                                                    contentDescription = "Search Alternate Lyrics",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Search & Select Alternate Lyrics",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val baseFontSize = userSettings.lyricsFontSize.coerceIn(14f, 36f)
                val resolvedWeight = remember(userSettings.lyricsFontWeight) {
                    com.example.ui.theme.OverlayThemeConfig.resolveFontWeight(userSettings.lyricsFontWeight)
                }
                val inactiveWeight = when {
                    resolvedWeight.weight >= FontWeight.ExtraBold.weight -> FontWeight.Bold
                    resolvedWeight.weight >= FontWeight.Bold.weight -> FontWeight.SemiBold
                    else -> FontWeight.Normal
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val verticalCenterPad = computeLyricsCenterContentPaddingDp(maxHeight)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = verticalCenterPad),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                    itemsIndexed(
                        items = multiScriptLyrics,
                        key = { index, line -> "${index}_${line.timeMs}_${line.nativeText.hashCode()}" }
                    ) { index, line ->
                        val isActive = index == activeIndex
                        val displayText = line.getDisplayText(useNativeScript)

                        // Spotify Active vs Inactive Styling
                        val lineAlpha by animateFloatAsState(
                            targetValue = if (isActive) 1.0f else 0.42f,
                            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                            label = "lyric_alpha"
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = if (isActive) 1.02f else 1.0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                            label = "lyric_scale"
                        )

                        val lineBackground by animateColorAsState(
                            targetValue = if (isActive) stageAccent.copy(alpha = 0.16f) else Color.Transparent,
                            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                            label = "lyric_bg"
                        )
                        val lineBorder by animateColorAsState(
                            targetValue = if (isActive) stageAccent.copy(alpha = 0.38f) else Color.Transparent,
                            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                            label = "lyric_border"
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(scaleX = lineScale, scaleY = lineScale, alpha = lineAlpha)
                                .clip(RoundedCornerShape(16.dp))
                                .background(lineBackground)
                                .border(
                                    width = if (isActive) 1.dp else 0.dp,
                                    color = lineBorder,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    isUserInteracting = false
                                    val isExt = MediaStateHolder.isExternalStandaloneMode()
                                    viewModel.syncToLine(line.timeMs)
                                    val secs = line.timeMs / 1000L
                                    val timeFmt = "%d:%02d".format(secs / 60L, secs % 60L)
                                    val msg = if (isExt) "Jumped & playing from $timeFmt" else "Synced lyrics to line ($timeFmt)"
                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = if (isActive) 14.dp else 4.dp, vertical = 8.dp)
                        ) {
                            val timedLine = remember(line, useNativeScript) { line.toTimedLine(useNativeScript) }
                            WordByWordLyricLine(
                                line = timedLine,
                                displayText = displayText,
                                currentProgressMs = adjustedProgress,
                                isActive = isActive,
                                isWordSyncEnabled = effectiveWordSync,
                                primaryColor = stageAccent,
                                secondaryColor = stageSecondary,
                                fontSize = if (isActive) (baseFontSize + 4f).sp else baseFontSize.sp,
                                fontWeight = if (isActive) resolvedWeight else inactiveWeight,
                                fontFamily = fontFamily,
                                lineHeight = if (isActive) (baseFontSize + 12f).sp else (baseFontSize + 8f).sp,
                                textAlign = TextAlign.Start,
                                shadow = if (isActive) androidx.compose.ui.graphics.Shadow(
                                    color = stageAccent.copy(alpha = 0.55f),
                                    blurRadius = 18f
                                ) else null,
                                isAllCaps = userSettings.isAllCapsLyrics,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Translation subtitle (strictly when enabled, active, and present) with smooth cross-fade animation
                            AnimatedVisibility(
                                visible = userSettingsState.showTranslation && isActive && line.translation.isNotBlank(),
                                enter = fadeIn(animationSpec = tween(400)) + expandVertically(animationSpec = tween(350)),
                                exit = fadeOut(animationSpec = tween(300)) + shrinkVertically(animationSpec = tween(250))
                            ) {
                                Column {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val formattedTrans = if (userSettings.isAllCapsLyrics) line.translation.uppercase(java.util.Locale.getDefault()) else line.translation
                                    Text(
                                        text = "“$formattedTrans”",
                                        color = stageSecondary.copy(alpha = 0.95f),
                                        fontSize = (baseFontSize * 0.72f).coerceIn(11f, 22f).sp,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = fontFamily,
                                        textAlign = TextAlign.Start
                                    )
                                }
                            }

                            // If in Romanized mode and native is different, display subtle native counterpart with cross-fade
                            AnimatedVisibility(
                                visible = !useNativeScript && line.nativeText != line.romanizedText && line.nativeText.isNotBlank() && isActive,
                                enter = fadeIn(animationSpec = tween(400)) + expandVertically(animationSpec = tween(350)),
                                exit = fadeOut(animationSpec = tween(300)) + shrinkVertically(animationSpec = tween(250))
                            ) {
                                Column {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = line.nativeText,
                                        color = stageAccent.copy(alpha = 0.85f),
                                        fontSize = (baseFontSize * 0.68f).coerceIn(11f, 20f).sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = fontFamily,
                                        textAlign = TextAlign.Start
                                    )
                                }
                            }

                            // Expandable Poetic Meaning & Nuance Card under active line (strictly when enabled, active, and present)
                            AnimatedVisibility(
                                visible = showMeaningState && isActive && line.meaning.isNotBlank(),
                                enter = fadeIn(animationSpec = tween(400)) + expandVertically(animationSpec = tween(350)),
                                exit = fadeOut(animationSpec = tween(300)) + shrinkVertically(animationSpec = tween(250))
                            ) {
                                Column {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0x45000000),
                                        border = BorderStroke(1.dp, stageAccent.copy(alpha = 0.55f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = "MEANING & POETIC NUANCE",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = stageAccent,
                                                letterSpacing = 1.sp
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            val formattedMeaning = if (userSettings.isAllCapsLyrics) line.meaning.uppercase(java.util.Locale.getDefault()) else line.meaning
                                            Text(
                                                text = formattedMeaning,
                                                fontSize = (baseFontSize * 0.62f).coerceIn(10.5f, 18f).sp,
                                                color = Color.White.copy(alpha = 0.92f),
                                                lineHeight = (baseFontSize * 0.85f).coerceIn(14f, 24f).sp,
                                                fontFamily = fontFamily
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }

            // Bottom Lyrics Stage Action Bar with Sleek Round Buttons:
            // 1. Round Acoustic Audio Radar Button (distinct soundwave radar styling)
            // 2. Round Re-Search Lyrics Button (find alternate synced versions / fix short lyrics)
            if (showReSearchDialog) {
                ReSearchLyricsDialog(
                    initialQuery = "$title $artist".trim(),
                    viewModel = viewModel,
                    theme = resolvedTheme,
                    onDismiss = { showReSearchDialog = false }
                )
            }

            // Collapsible explanation line when user taps the locked Word Sync button 2 times
            AnimatedVisibility(
                visible = showWordSyncUnavailableLine,
                enter = fadeIn(animationSpec = tween(220)) + expandVertically(animationSpec = tween(220)),
                exit = fadeOut(animationSpec = tween(240)) + shrinkVertically(animationSpec = tween(240))
            ) {
                Surface(
                    onClick = {
                        showWordSyncUnavailableLine = false
                        wordSyncLockTapCount = 0
                    },
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.2.dp, stageSecondary.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = 38.dp)
                        .testTag("stage_word_sync_unavailable_line")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Word sync unavailable",
                            tint = stageSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Word sync unavailable for this song • Playing in Line Sync",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.94f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Auto-collapsing suggestion when lyrics are out of sync or a different mix/remix is playing
            AnimatedVisibility(
                visible = title.isNotBlank() && multiScriptLyrics.isNotEmpty() && showOutOfSyncHint && !showWordSyncUnavailableLine,
                enter = fadeIn(animationSpec = tween(240)) + expandVertically(animationSpec = tween(240)),
                exit = fadeOut(animationSpec = tween(320)) + shrinkVertically(animationSpec = tween(320))
            ) {
                Surface(
                    onClick = {
                        showOutOfSyncHint = false
                        showReSearchDialog = true
                    },
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.58f),
                    border = BorderStroke(1.dp, stageAccent.copy(alpha = 0.42f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = 38.dp)
                        .testTag("stage_wrong_version_search_hint")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search exact version",
                            tint = stageAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Out of sync or wrong mix? Tap Search below",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = stageAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // External Source (TV / PC / Speaker) Live Sync Transport & Calibration Strip
            val sourceApp by viewModel.sourceAppName.collectAsState()
            val isExternalMode = title.isNotBlank() && MediaStateHolder.isExternalStandaloneMode()
            if (isExternalMode) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("stage_external_live_sync_bar"),
                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.62f)),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, stageAccent.copy(alpha = 0.38f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EXTERNAL LIVE SYNC • ${sourceApp.ifBlank { "TV / PC / SPEAKER" }.uppercase()}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                color = stageAccent
                            )
                            Text(
                                text = "Tap any lyric line to align",
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                        val safeDur = duration.coerceAtLeast(1000L)
                        Slider(
                            value = progress.toFloat().coerceIn(0f, safeDur.toFloat()),
                            onValueChange = { viewModel.seekTo(it.toLong()) },
                            valueRange = 0f..safeDur.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = stageAccent,
                                activeTrackColor = stageAccent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stage_external_seek_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.nudgePlayback(-5000L) },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f))
                            ) { Text("-5s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false) }
                            OutlinedButton(
                                onClick = { viewModel.nudgePlayback(-1000L) },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f))
                            ) { Text("-1s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false) }
                            val playFg = if (0.299f * stageAccent.red + 0.587f * stageAccent.green + 0.114f * stageAccent.blue > 0.52f) Color.Black else Color.White
                            Button(
                                onClick = { viewModel.togglePlayPause() },
                                modifier = Modifier.weight(1.35f).heightIn(min = 44.dp).testTag("stage_external_play_pause_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = stageAccent, contentColor = playFg),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause Sync" else "Play Sync",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isPlaying) "Pause" else "Play", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { viewModel.nudgePlayback(1000L) },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f))
                            ) { Text("+1s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false) }
                            OutlinedButton(
                                onClick = { viewModel.nudgePlayback(5000L) },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f))
                            ) { Text("+5s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.70f)),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.2.dp, stageAccent.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = title.ifEmpty { "No Track Active" },
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artist.ifEmpty { "Play music or tap Song Identifier" },
                            fontSize = 11.5.sp,
                            color = stageSecondary.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Two Round Action Buttons in Lyrics Page only
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Round Button 1: Song Identifier Button (ambient song identification & instant sync)
                        val radarPulse = rememberInfiniteTransition(label = "stage_radar_pulse")
                        val radarBorderAlpha by radarPulse.animateFloat(
                            initialValue = 0.4f,
                            targetValue = 1.0f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(900, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "radar_alpha"
                        )
                        val roundBtnFg = if (0.299f * stageAccent.red + 0.587f * stageAccent.green + 0.114f * stageAccent.blue > 0.52f) Color.Black else Color.White
                        Surface(
                            onClick = {
                                if (isListening) {
                                    viewModel.stopAmbientAudioRecognition()
                                } else if (onRequestSongIdentifier != null) {
                                    onRequestSongIdentifier()
                                } else {
                                    viewModel.startAmbientAudioRecognition()
                                }
                            },
                            shape = CircleShape,
                            color = if (isListening) stageAccent else stageAccent.copy(alpha = 0.22f),
                            border = BorderStroke(
                                width = 1.8.dp,
                                color = if (isListening) Color.White else stageAccent.copy(alpha = radarBorderAlpha)
                            ),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_stage_song_identifier_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = "Song Identifier",
                                    tint = if (isListening) roundBtnFg else stageAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // Round Button 2: Bitchord-style Word-by-Word Sync Karaoke Button
                        Surface(
                            onClick = { handleWordSyncTap() },
                            shape = CircleShape,
                            color = if (effectiveWordSync) stageAccent else Color(0x33FFFFFF),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (effectiveWordSync) Color.White else if (showWordSyncUnavailableLine) stageSecondary else stageAccent.copy(alpha = 0.45f)
                            ),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_stage_round_word_sync_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (showWordSyncLock) Icons.Default.Lock else Icons.Default.SpatialAudio,
                                    contentDescription = "Word by Word Karaoke Sync",
                                    tint = if (effectiveWordSync) roundBtnFg else if (showWordSyncUnavailableLine) stageSecondary else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Round Button 3: Re-search Lyrics Button ("Incorrect lyrics? Search again")
                        val isSearchHighlighted = highlightSearchButton || isUserInteracting
                        Surface(
                            onClick = {
                                showOutOfSyncHint = false
                                highlightSearchButton = false
                                showReSearchDialog = true
                            },
                            shape = CircleShape,
                            color = stageAccent,
                            border = BorderStroke(
                                width = if (isSearchHighlighted) 2.4.dp else 1.5.dp,
                                color = if (isSearchHighlighted) Color.White else Color.White.copy(alpha = 0.5f)
                            ),
                            shadowElevation = if (isSearchHighlighted) 12.dp else 8.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_stage_round_research_lyrics_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Re-Search Lyrics / Fix Timing",
                                    tint = roundBtnFg,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Round Button 4: Refresh Lyrics Button (Manually re-fetch)
                        Surface(
                            onClick = {
                                viewModel.refreshLyrics()
                                android.widget.Toast.makeText(context, "Refreshing synchronized lyrics...", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            color = Color(0x33FFFFFF),
                            border = BorderStroke(1.5.dp, stageAccent.copy(alpha = 0.5f)),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("lyrics_stage_round_refresh_lyrics_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Lyrics",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

            // 3. Listening & Song Identification Modal Overlay (keeps Error state visible with Retry + Search Song)
            val isErrorState = recognitionState is RecognitionState.Error
            val captureStatus by com.example.service.AudioCaptureService.captureStatusText.collectAsState()
            AnimatedVisibility(
                visible = isListening || isErrorState,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                val listeningAmps = (recognitionState as? RecognitionState.Listening)?.waveformAmplitudes ?: emptyList()
                val errorMsg = (recognitionState as? RecognitionState.Error)?.message ?: ""

                Card(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 350.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xF50D0E17)),
                    border = BorderStroke(1.5.dp, if (isErrorState) Color(0xFFFF8A65) else stageAccent)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .background(
                                    (if (isErrorState) Color(0xFFFF8A65) else stageAccent).copy(alpha = 0.18f),
                                    CircleShape
                                )
                                .border(2.dp, if (isErrorState) Color(0xFFFF8A65) else stageAccent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isErrorState) Icons.Default.MusicOff else Icons.Default.Mic,
                                contentDescription = if (isErrorState) "Recognition Failed" else "Listening",
                                tint = if (isErrorState) Color(0xFFFF8A65) else stageAccent,
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = if (isErrorState) "COULD NOT IDENTIFY SONG" else "LISTENING TO MUSIC AROUND YOU",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isErrorState) Color(0xFFFF8A65) else stageAccent,
                            letterSpacing = 1.3.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isErrorState) errorMsg else captureStatus.ifBlank { "Analyzing microphone & active device playback..." },
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        if (isErrorState) {
                            val btnFg = if (0.299f * stageAccent.red + 0.587f * stageAccent.green + 0.114f * stageAccent.blue > 0.52f) Color.Black else Color.White
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.clearRecognitionError()
                                        if (onRequestSongIdentifier != null) {
                                            onRequestSongIdentifier()
                                        } else {
                                            viewModel.startAmbientAudioRecognition()
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = stageAccent, contentColor = btnFg),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text("Try Again", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.clearRecognitionError()
                                        showReSearchDialog = true
                                    },
                                    modifier = Modifier.weight(1.2f).heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, stageAccent.copy(alpha = 0.65f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text("Search Lyric", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = { viewModel.clearRecognitionError() },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text("Dismiss", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                            }
                        } else {
                            // Live Waveform Visualizer
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (listeningAmps.isNotEmpty()) {
                                    listeningAmps.forEach { amp ->
                                        Box(
                                            modifier = Modifier
                                                .width(5.dp)
                                                .height((amp * 36f).coerceIn(4f, 36f).dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(stageAccent)
                                        )
                                    }
                                } else {
                                    for (i in 1..12) {
                                        Box(
                                            modifier = Modifier
                                                .width(5.dp)
                                                .height((6 + (i % 4) * 4).dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(stageAccent.copy(alpha = 0.45f))
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            OutlinedButton(
                                onClick = { viewModel.stopAmbientAudioRecognition() },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                            ) {
                                Text("Cancel", color = Color.White, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
