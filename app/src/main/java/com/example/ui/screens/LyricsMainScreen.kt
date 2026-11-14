package com.example.ui.screens

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.cos
import kotlin.math.sin
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.ui.theme.LYRICS_THEMES
import com.example.ui.theme.LyricsFontSpecs
import com.example.ui.theme.OverlayThemeConfig
import com.example.ui.theme.VisualThemePreset
import com.example.data.TimedLine
import com.example.data.UserSettingsEntity
import com.example.ui.LyricsViewModel
import com.example.ui.components.AodClockDisplay
import com.example.ui.components.AodClockStyleRegistry
import com.example.ui.components.CanvasScreensaver
import com.example.ui.components.FluidAuraBackground
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.WaveformVisualizerStyle
import com.example.ui.components.OffsetSyncController
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.roundToInt
import com.example.service.MediaStateHolder
import java.text.SimpleDateFormat
import java.util.Date
fun android.graphics.Bitmap?.toSafeImageBitmap(): androidx.compose.ui.graphics.ImageBitmap? {
    if (this == null || this.isRecycled) return null
    return try {
        this.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

private fun Color.contrastForeground(): Color {
    val luminance = 0.299f * red + 0.587f * green + 0.114f * blue
    return if (luminance > 0.52f) Color.Black else Color.White
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun LyricsMainScreen(
    viewModel: LyricsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // ViewModel State bindings
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val title by viewModel.currentTitle.collectAsStateWithLifecycle()
    val artist by viewModel.currentArtist.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val progress by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val lyricsList by viewModel.lyrics.collectAsStateWithLifecycle()
    val extractedColorLong by viewModel.extractedColor.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingLyrics.collectAsStateWithLifecycle()
    val apiError by viewModel.apiError.collectAsStateWithLifecycle()

    // Ad-unlocked Premium states collected dynamically
    // Premium active state
    val isPremiumActive by viewModel.isPremiumActive.collectAsStateWithLifecycle()

    val dynamicPrimaryColor by viewModel.dynamicPrimaryColor.collectAsStateWithLifecycle()
    val dynamicSecondaryColor by viewModel.dynamicSecondaryColor.collectAsStateWithLifecycle()

    // Resolve Dynamic colors smoothly animated and extracted from album art dominant hues
    val currentTheme = com.example.ui.theme.AlbumArtThemeManager.rememberAnimatedDynamicTheme(
        selectedThemeName = settings.selectedTheme,
        isDynamicTheme = settings.isDynamicTheme
    )

    val customFontFamily = remember(settings.selectedFont) {
        LyricsFontSpecs.getFontFamily(settings.selectedFont)
    }

    // Active screen navigation
    // "sync" -> Main dashboard / scrolling player
    // "themes" -> Presets, layouts and font customization
    // "overlay" -> Locked transparent window mockup simulation
    // "aod" -> Immersive OLED Always on Display simulation preview
    // "settings" -> API inputs, permission controls, and local history cache
    var selectedTab by remember { mutableStateOf("sync") }
    
    // Quick full immersion screensaver states toggled by testing actions
    var showFullscreenSaverDemo by remember { mutableStateOf(false) }

    // Floating Overlay HUD state
    var isSimulatedOverlayActive by remember { mutableStateOf(false) }

    // Spotify-Style Multi-Script Karaoke Stage Modal
    var showSpotifyLyricsStage by remember { mutableStateOf(false) }
    var showReSearchLyricsDialog by remember { mutableStateOf(false) }
    val recognitionState by viewModel.recognitionState.collectAsStateWithLifecycle()
    LaunchedEffect(recognitionState) {
        if (recognitionState is com.example.service.RecognitionState.Success) {
            showSpotifyLyricsStage = true
        }
    }

    // Word Sync Unavailable Top Banner Pill (auto-dismisses after 3 seconds on new song)
    var showWordSyncUnavailableBanner by remember { mutableStateOf(false) }
    var lastSongKeyForBanner by remember { mutableStateOf("") }
    LaunchedEffect(title, artist, lyricsList) {
        val currentKey = "${title.trim()} - ${artist.trim()}".trim()
        val isValidSong = currentKey.isNotBlank() &&
                !title.contains("Waiting", ignoreCase = true) &&
                !title.contains("No Track", ignoreCase = true)

        if (isValidSong && lyricsList.isNotEmpty()) {
            if (currentKey != lastSongKeyForBanner) {
                lastSongKeyForBanner = currentKey
                val hasWordSync = lyricsList.any { it.words.isNotEmpty() }
                if (!hasWordSync) {
                    showWordSyncUnavailableBanner = true
                    kotlinx.coroutines.delay(3000)
                    showWordSyncUnavailableBanner = false
                } else {
                    showWordSyncUnavailableBanner = false
                }
            }
        }
    }

    // Android System Back Navigation: step-by-step back navigation before exiting app
    BackHandler(
        enabled = showSpotifyLyricsStage || showFullscreenSaverDemo || isSimulatedOverlayActive || selectedTab != "sync"
    ) {
        when {
            showSpotifyLyricsStage -> showSpotifyLyricsStage = false
            showFullscreenSaverDemo -> showFullscreenSaverDemo = false
            isSimulatedOverlayActive -> isSimulatedOverlayActive = false
            selectedTab != "sync" -> selectedTab = "sync"
        }
    }

    // Keep Screen Awake on Lyrics Page (bypassed if AOD is enabled or configured)
    val autoAodEnabled by com.example.service.AodLockscreenManager.isAutoAodTriggerEnabled.collectAsStateWithLifecycle()
    val isDreamingActive by com.example.service.AodLockscreenManager.isDreamServiceActive.collectAsStateWithLifecycle()
    val keepAwakeOnLyrics = settings.keepScreenAwakeOnLyrics &&
            selectedTab == "sync" &&
            !autoAodEnabled &&
            !isDreamingActive &&
            settings.aodStyle == "Disabled"
    DisposableEffect(keepAwakeOnLyrics) {
        val window = (context as? android.app.Activity)?.window
        if (keepAwakeOnLyrics) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var hasOverlayPerm by remember {
        mutableStateOf(android.provider.Settings.canDrawOverlays(context))
    }
    var hasNotifListenerPerm by remember {
        mutableStateOf(com.example.service.MediaNotificationListener.isNotificationServiceEnabled(context))
    }
    var hasMicPerm by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    var hasPostNotifPerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    // Track pending feature action waiting on Android system permission grant
    var pendingFeatureAfterPermission by remember { mutableStateOf<String?>(null) }
    var permissionPromptFeatureReason by remember { mutableStateOf<String?>(null) }
    var micPromptLaunchedAtMs by remember { mutableStateOf(0L) }
    // In-memory set tracking permissions skipped/ignored during the current app session (resets automatically when app process restarts)
    var ignoredPermissionsThisSession by remember { mutableStateOf(setOf<String>()) }

    val onboardingPrefs = remember(context) {
        context.getSharedPreferences("lyrics_permission_onboarding", Context.MODE_PRIVATE)
    }
    var showPermissionSetupDialog by remember {
        val allCoreGranted = hasOverlayPerm && hasNotifListenerPerm && hasMicPerm
        val alreadyShownOnce = onboardingPrefs.getBoolean("shown_initial_prompt", false)
        mutableStateOf(!allCoreGranted && !alreadyShownOnce)
    }

    fun startFloatingOverlayServiceCleanly() {
        try {
            val intent = android.content.Intent(context, com.example.service.FloatingOverlayService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
            isSimulatedOverlayActive = false
            Toast.makeText(context, "Floating Lyrics Bubble Launched! Tap the bubble to expand.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            try {
                val intent = android.content.Intent(context, com.example.service.FloatingOverlayService::class.java)
                context.startService(intent)
                isSimulatedOverlayActive = false
                Toast.makeText(context, "Floating Lyrics Bubble Launched! Tap the bubble to expand.", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                isSimulatedOverlayActive = true
            }
        }
    }

    fun refreshAllPermissions() {
        val prevOverlay = hasOverlayPerm
        val prevNotif = hasNotifListenerPerm
        hasOverlayPerm = android.provider.Settings.canDrawOverlays(context)
        hasNotifListenerPerm = com.example.service.MediaNotificationListener.isNotificationServiceEnabled(context)
        hasMicPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        hasPostNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true

        if (hasNotifListenerPerm) {
            com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(context)
        }

        // Handle returning from Android System Settings for pending permission prompts
        when (pendingFeatureAfterPermission) {
            "overlay" -> {
                pendingFeatureAfterPermission = null
                if (hasOverlayPerm) {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession - "overlay"
                    showPermissionSetupDialog = false
                    if (!prevOverlay || !com.example.service.MediaStateHolder.isSystemOverlayRunning.value) {
                        startFloatingOverlayServiceCleanly()
                    }
                } else {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession + "overlay"
                }
            }
            "notification" -> {
                pendingFeatureAfterPermission = null
                if (hasNotifListenerPerm) {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession - "notification"
                    showPermissionSetupDialog = false
                    if (!prevNotif) {
                        com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(context)
                    }
                    viewModel.refreshActiveMediaSessions()
                    Toast.makeText(context, "Live Media Notification Auto-Detect Active!", Toast.LENGTH_SHORT).show()
                } else {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession + "notification"
                }
            }
            "mic_settings" -> {
                pendingFeatureAfterPermission = null
                if (hasMicPerm) {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession - "mic"
                    showPermissionSetupDialog = false
                    viewModel.startAmbientAudioRecognition()
                    Toast.makeText(context, "Listening to nearby & device audio...", Toast.LENGTH_SHORT).show()
                } else {
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession + "mic"
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                refreshAllPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val globalMicPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        if (granted) {
            ignoredPermissionsThisSession = ignoredPermissionsThisSession - "mic"
            if (pendingFeatureAfterPermission == "mic" || pendingFeatureAfterPermission == "mic_settings") {
                pendingFeatureAfterPermission = null
                showPermissionSetupDialog = false
                viewModel.startAmbientAudioRecognition()
                Toast.makeText(context, "Listening to nearby & device audio...", Toast.LENGTH_SHORT).show()
            }
        } else {
            val elapsed = System.currentTimeMillis() - micPromptLaunchedAtMs
            val activity = context as? android.app.Activity
            val canShowRationale = activity != null && androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                android.Manifest.permission.RECORD_AUDIO
            )
            if (pendingFeatureAfterPermission == "mic" && elapsed < 350L && !canShowRationale && !ignoredPermissionsThisSession.contains("mic")) {
                pendingFeatureAfterPermission = "mic_settings"
                try {
                    val intent = android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                    Toast.makeText(context, "Allow Microphone permission in App Settings to use Song Identifier.", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    pendingFeatureAfterPermission = null
                    ignoredPermissionsThisSession = ignoredPermissionsThisSession + "mic"
                }
            } else {
                pendingFeatureAfterPermission = null
                ignoredPermissionsThisSession = ignoredPermissionsThisSession + "mic"
            }
        }
    }

    val globalPostNotifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPostNotifPerm = granted
    }

    // Request POST_NOTIFICATIONS on Android 13+ so Foreground Services (Floating Bubble & Audio Capture) stay visible
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPostNotifPerm) {
            globalPostNotifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(context)
    }

    // Direct system permission openers (bypassSessionIgnore = true for explicit Settings/Setup buttons)
    val openOverlaySystemSettings: (Boolean) -> Unit = { bypassSessionIgnore ->
        if (bypassSessionIgnore) {
            ignoredPermissionsThisSession = ignoredPermissionsThisSession - "overlay"
        }
        if (bypassSessionIgnore || !ignoredPermissionsThisSession.contains("overlay")) {
            pendingFeatureAfterPermission = "overlay"
            try {
                val intent = android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + context.packageName)
                )
                context.startActivity(intent)
                Toast.makeText(context, "Allow 'Display over other apps', then press Back.", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                pendingFeatureAfterPermission = null
            }
        }
    }

    val openNotificationSystemSettings: (Boolean) -> Unit = { bypassSessionIgnore ->
        if (bypassSessionIgnore) {
            ignoredPermissionsThisSession = ignoredPermissionsThisSession - "notification"
        }
        if (bypassSessionIgnore || !ignoredPermissionsThisSession.contains("notification")) {
            pendingFeatureAfterPermission = "notification"
            try {
                val intent = android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                context.startActivity(intent)
                Toast.makeText(context, "Enable 'AuraLyrics' in Notification Access, then press Back.", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                try {
                    val intent = android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    context.startActivity(intent)
                    Toast.makeText(context, "Enable 'AuraLyrics' in Notification Access, then press Back.", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    pendingFeatureAfterPermission = null
                }
            }
        }
    }

    val requestMicSystemPermission: (Boolean) -> Unit = { bypassSessionIgnore ->
        if (bypassSessionIgnore) {
            ignoredPermissionsThisSession = ignoredPermissionsThisSession - "mic"
        }
        if (bypassSessionIgnore || !ignoredPermissionsThisSession.contains("mic")) {
            pendingFeatureAfterPermission = "mic"
            micPromptLaunchedAtMs = System.currentTimeMillis()
            globalMicPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    // Feature launchers: request missing Android system permission once per session; if ignored, do not ask again until next session
    val launchFloatingOverlayWithCheck: () -> Unit = {
        refreshAllPermissions()
        if (hasOverlayPerm) {
            startFloatingOverlayServiceCleanly()
        } else {
            openOverlaySystemSettings(false)
        }
    }

    val launchAmbientListeningWithCheck: () -> Unit = {
        refreshAllPermissions()
        if (hasMicPerm) {
            viewModel.startAmbientAudioRecognition()
            Toast.makeText(context, "Listening to nearby & device audio...", Toast.LENGTH_SHORT).show()
        } else {
            requestMicSystemPermission(false)
        }
    }

    val launchNotificationDetectWithCheck: () -> Unit = {
        refreshAllPermissions()
        if (hasNotifListenerPerm) {
            com.example.service.MediaNotificationListener.ensureConnectedAndRefresh(context)
            viewModel.refreshActiveMediaSessions()
            Toast.makeText(context, "Scanning active music notifications & MediaSessions...", Toast.LENGTH_SHORT).show()
        } else {
            openNotificationSystemSettings(false)
        }
    }

    // Fullscreen Multi-Script Karaoke Stage
    if (showSpotifyLyricsStage) {
        com.example.ui.components.SpotifyLyricsStage(
            viewModel = viewModel,
            fontFamily = customFontFamily,
            onClose = { showSpotifyLyricsStage = false },
            onRequestSongIdentifier = launchAmbientListeningWithCheck
        )
        return
    }

    // Immersive screensaver wrappers
    if (showFullscreenSaverDemo) {
        FullscreenSaverScreen(
            theme = currentTheme,
            saverType = settings.screenSaver,
            title = title,
            artist = artist,
            progress = progress,
            duration = duration,
            lyricsList = lyricsList,
            fontFamily = customFontFamily,
            lyricsFontSize = settings.lyricsFontSize,
            lyricsFontWeight = settings.lyricsFontWeight,
            lyricsLayout = settings.lyricsLayout,
            isPlaying = isPlaying,
            onClose = { showFullscreenSaverDemo = false },
            onTogglePlay = { viewModel.togglePlayPause() },
            isHapticEnabled = settings.isHapticEngineEnabled && isPremiumActive,
            displayStyle = settings.displayStyle,
            isAllCaps = settings.isAllCapsLyrics
        )
        return
    }

    val auraColors by viewModel.auraColors.collectAsStateWithLifecycle()

    if (showPermissionSetupDialog) {
        PermissionOnboardingDialog(
            theme = currentTheme,
            featureReason = permissionPromptFeatureReason,
            hasNotificationAccess = hasNotifListenerPerm,
            hasOverlayPermission = hasOverlayPerm,
            hasMicPermission = hasMicPerm,
            onRequestNotificationAccess = { openNotificationSystemSettings(true) },
            onRequestOverlayPermission = { openOverlaySystemSettings(true) },
            onRequestMicPermission = { requestMicSystemPermission(true) },
            onDismiss = {
                onboardingPrefs.edit().putBoolean("shown_initial_prompt", true).apply()
                pendingFeatureAfterPermission = null
                permissionPromptFeatureReason = null
                showPermissionSetupDialog = false
            }
        )
    }

    if (showReSearchLyricsDialog) {
        com.example.ui.components.ReSearchLyricsDialog(
            initialQuery = "${title.trim()} ${artist.trim()}".trim(),
            viewModel = viewModel,
            theme = currentTheme,
            onDismiss = { showReSearchLyricsDialog = false }
        )
    }

    // Standard Scaffold with clean edge-to-edge support
    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (!settings.isTouchLocked) {
                NavigationBar(
                    containerColor = Color(0xFF06151E),
                    tonalElevation = 8.dp,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    val tabsList = listOf(
                        Triple("sync", "Lyrics", Icons.Default.Home),
                        Triple("themes", "Aesthetics", Icons.Default.Star),
                        Triple("overlay", "Overlay", Icons.Default.Menu),
                        Triple("aod", "AOD", Icons.Default.Favorite),
                        Triple("settings", "Settings", Icons.Default.Settings)
                    )
                    tabsList.forEach { (route, label, icon) ->
                        val active = selectedTab == route
                        NavigationBarItem(
                            selected = active,
                            onClick = { selectedTab = route },
                            modifier = Modifier.testTag("nav_${route}"),
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color(0xFF00E5FF),
                                selectedTextColor = Color(0xFF00E5FF),
                                indicatorColor = Color(0xFF00E5FF).copy(alpha = 0.22f),
                                unselectedIconColor = Color(0xFF5A849B),
                                unselectedTextColor = Color(0xFF5A849B)
                            )
                        )
                    }
                }
            }
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        // Custom background visual overlay with dynamic Fluid Aura
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Dynamic harmonic Lissajous aura background
            FluidAuraBackground(
                auraColors = auraColors,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize()
            )

            // Word Sync Unavailable Top Banner Pill (auto-dismisses after 3 seconds on new song)
            AnimatedVisibility(
                visible = showWordSyncUnavailableBanner,
                enter = fadeIn(animationSpec = tween(300)) + slideInVertically(initialOffsetY = { -it }),
                exit = fadeOut(animationSpec = tween(300)) + slideOutVertically(targetOffsetY = { -it }),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .zIndex(150f)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xEE12121E),
                    border = BorderStroke(1.dp, currentTheme.primaryColor.copy(alpha = 0.65f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.clickable { showWordSyncUnavailableBanner = false }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = currentTheme.primaryColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = "Line-by-line sync • Word sync unavailable",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
            // Background Canvas Screen saver behind UI
            if (settings.screenSaver != "None" && selectedTab != "aod") {
                CanvasScreensaver(
                    saverType = settings.screenSaver,
                    theme = currentTheme,
                    isDimmedAod = false,
                    modifier = Modifier.fillMaxSize(),
                    isPlaying = isPlaying,
                    auraColors = auraColors
                )
            }

            // Smooth animated screen switching
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = tween(220)).togetherWith(fadeOut(animationSpec = tween(220)))
                },
                label = "tabs_nav"
            ) { targetTab ->
                when (targetTab) {
                    "sync" -> DashboardTab(
                        viewModel = viewModel,
                        theme = currentTheme,
                        settings = settings,
                        title = title,
                        artist = artist,
                        isPlaying = isPlaying,
                        progress = progress,
                        duration = duration,
                        lyricsList = lyricsList,
                        customFontFamily = customFontFamily,
                        isLoading = isLoading,
                        apiError = apiError,
                        isPremiumActive = isPremiumActive,
                        hasOverlayPermission = hasOverlayPerm,
                        hasNotificationAccess = hasNotifListenerPerm,
                        hasMicPermission = hasMicPerm,
                        onPromptPermissions = { reason ->
                            permissionPromptFeatureReason = reason.ifEmpty { null }
                            showPermissionSetupDialog = true
                        },
                        onLaunchFloatingBubble = {
                            launchFloatingOverlayWithCheck()
                        },
                        onRequireUnlock = { },
                        onLaunchSaver = {
                            showFullscreenSaverDemo = true
                        },
                        onOpenSpotifyStage = {
                            showSpotifyLyricsStage = true
                        },
                        onLaunchAmbientListening = launchAmbientListeningWithCheck,
                        onLaunchNotificationDetect = launchNotificationDetectWithCheck,
                        onRequestNotificationDirectly = { openNotificationSystemSettings(true) },
                        onRequestOverlayDirectly = { openOverlaySystemSettings(true) },
                        onRequestMicDirectly = { requestMicSystemPermission(true) }
                    )
                    "themes" -> AestheticsTab(
                        viewModel = viewModel,
                        theme = currentTheme,
                        settings = settings,
                        customFontFamily = customFontFamily,
                        isPremiumActive = isPremiumActive,
                        onRequireUnlock = { }
                    )
                    "overlay" -> OverlayTab(
                        viewModel = viewModel,
                        theme = currentTheme,
                        settings = settings,
                        title = title,
                        artist = artist,
                        progress = progress,
                        duration = duration,
                        lyricsList = lyricsList,
                        fontFamily = customFontFamily,
                        isSimulatedActive = isSimulatedOverlayActive,
                        onToggleSimulated = { isSimulatedOverlayActive = it },
                        hasOverlayPermission = hasOverlayPerm,
                        onLaunchFloatingBubble = launchFloatingOverlayWithCheck,
                        onRequestOverlayDirectly = { openOverlaySystemSettings(true) }
                    )
                    "aod" -> AodTab(
                        viewModel = viewModel,
                        theme = currentTheme,
                        settings = settings,
                        onLaunchAod = {
                            try {
                                val intent = android.content.Intent(context, com.example.LockScreenAodActivity::class.java).apply {
                                    putExtra("EXTRA_MANUAL_PREVIEW", true)
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                android.widget.Toast.makeText(context, "Could not open AOD: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    "settings" -> SettingsTab(
                        viewModel = viewModel,
                        theme = currentTheme,
                        settings = settings,
                        isPremiumActive = isPremiumActive,
                        premiumTimeLeft = 0L,
                        hasNotificationAccess = hasNotifListenerPerm,
                        hasOverlayPermission = hasOverlayPerm,
                        hasMicPermission = hasMicPerm,
                        onRequestNotificationDirectly = { openNotificationSystemSettings(true) },
                        onRequestOverlayDirectly = { openOverlaySystemSettings(true) },
                        onRequestMicDirectly = { requestMicSystemPermission(true) },
                        onRequireUnlock = { }
                    )
                }
            }

            // Global draggable & resizable lyrics popup window when floater is tapped or active
            if (isSimulatedOverlayActive) {
                FloatingOverlayHUD(
                    title = title,
                    artist = artist,
                    progress = progress,
                    lyricsList = lyricsList,
                    settings = settings,
                    theme = currentTheme,
                    fontFamily = customFontFamily,
                    isTouchLocked = settings.isTouchLocked,
                    onUnlock = { viewModel.updateTouchLocked(false) },
                    onClose = { isSimulatedOverlayActive = false },
                    onOpenSpotifyStage = { showSpotifyLyricsStage = true },
                    onLaunchAmbientListening = launchAmbientListeningWithCheck,
                    viewModel = viewModel
                )
            }
        }
    }
}

// ==========================================
// TABS & SUB-SCREENS
// ==========================================

@Composable
fun DashboardTab(
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    title: String,
    artist: String,
    isPlaying: Boolean,
    progress: Long,
    duration: Long,
    lyricsList: List<TimedLine>,
    customFontFamily: FontFamily,
    isLoading: Boolean,
    apiError: String?,
    isPremiumActive: Boolean,
    hasOverlayPermission: Boolean = true,
    hasNotificationAccess: Boolean = true,
    hasMicPermission: Boolean = true,
    onPromptPermissions: (String) -> Unit = {},
    onLaunchFloatingBubble: () -> Unit = {},
    onRequireUnlock: (String) -> Unit,
    onLaunchSaver: () -> Unit,
    onOpenSpotifyStage: () -> Unit = {},
    onLaunchAmbientListening: () -> Unit = {},
    onLaunchNotificationDetect: () -> Unit = {},
    onRequestNotificationDirectly: () -> Unit = {},
    onRequestOverlayDirectly: () -> Unit = {},
    onRequestMicDirectly: () -> Unit = {}
) {
    val context = LocalContext.current
    val isFav by viewModel.isCurrentFavorite.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val artUrl by viewModel.albumArtUrl.collectAsStateWithLifecycle()
    val artBitmap by viewModel.albumArtBitmap.collectAsStateWithLifecycle()
    val sourceAppName by viewModel.sourceAppName.collectAsStateWithLifecycle()
    val isListenerConnected by viewModel.isListenerConnected.collectAsStateWithLifecycle()
    val activeSessionCount by viewModel.activeSessionCount.collectAsStateWithLifecycle()
    val currentAlbum by viewModel.currentAlbum.collectAsStateWithLifecycle()
    val dashboardAuraColors by viewModel.auraColors.collectAsStateWithLifecycle()

    var inputSongName by remember { mutableStateOf("") }
    var inputArtistName by remember { mutableStateOf("") }
    var inputDurationSecs by remember { mutableStateOf("180") }
    var showReSearchDialog by remember { mutableStateOf(false) }

    if (showReSearchDialog) {
        com.example.ui.components.ReSearchLyricsDialog(
            initialQuery = "$title $artist".trim(),
            viewModel = viewModel,
            theme = theme,
            onDismiss = { showReSearchDialog = false }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        com.example.ui.components.AmbientBackgroundEffect(
            effectName = settings.panelBackgroundEffect,
            primaryColor = theme.primaryColor,
            secondaryColor = theme.secondaryColor,
            isAodMode = false,
            modifier = Modifier.fillMaxSize(),
            isPlaying = isPlaying,
            auraColors = dashboardAuraColors
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        // App header bar with custom color-graded Logo
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.AppLogoHeader(iconSize = 34.dp, textSize = 17)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Live NotificationListenerService / MediaController status badge
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isListenerConnected || hasNotificationAccess) Color(0xFF00E676).copy(alpha = 0.14f)
                            else Color(0xFFFFB74D).copy(alpha = 0.14f)
                        )
                        .border(
                            1.dp,
                            if (isListenerConnected || hasNotificationAccess) Color(0xFF00E676).copy(alpha = 0.45f)
                            else Color(0xFFFFB74D).copy(alpha = 0.45f),
                            RoundedCornerShape(50)
                        )
                        .clickable { onLaunchNotificationDetect() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("media_listener_status_badge"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isListenerConnected || hasNotificationAccess) Color(0xFF00E676) else Color(0xFFFFB74D))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (activeSessionCount > 0) "$activeSessionCount Active" else if (isListenerConnected || hasNotificationAccess) "Listener Ready" else "Grant Access",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isListenerConnected || hasNotificationAccess) Color(0xFF00E676) else Color(0xFFFFB74D),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                IconButton(
                    onClick = onOpenSpotifyStage,
                    modifier = Modifier
                        .background(theme.secondaryColor.copy(alpha = 0.2f), CircleShape)
                        .testTag("launch_spotify_stage_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Fullscreen Karaoke Stage",
                        tint = theme.primaryColor
                    )
                }

                IconButton(
                    onClick = onLaunchSaver,
                    modifier = Modifier
                        .background(theme.primaryColor.copy(alpha = 0.15f), CircleShape)
                        .testTag("launch_saver_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Fullscreen", tint = theme.primaryColor)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // REACTIVE PERMISSION DIAGNOSTIC CARD
        if (!hasOverlayPermission || !hasNotificationAccess || !hasMicPermission) {
            val micFg = theme.primaryColor.contrastForeground()
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0x28FF9800)),
                border = BorderStroke(1.dp, Color(0xFFFF9800).copy(alpha = 0.7f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = "Permission Needed",
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Quick Permission Setup",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onPromptPermissions("") },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Text("Setup All", fontSize = 10.5.sp, color = theme.primaryColor, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Grant missing permissions so auto song detection, mic listening, and floating lyrics work seamlessly:",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hasNotificationAccess) {
                            Button(
                                onClick = { onRequestNotificationDirectly() },
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB74D), contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Media Access", fontSize = 10.sp, color = Color.Black, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (!hasOverlayPermission) {
                            Button(
                                onClick = { onRequestOverlayDirectly() },
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800), contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Overlay Bubble", fontSize = 10.sp, color = Color.Black, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (!hasMicPermission) {
                            Button(
                                onClick = { onRequestMicDirectly() },
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = micFg),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Mic Listen", fontSize = 10.sp, color = micFg, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // QUICK ACTION LAUNCH FLOATING LYRICS CARD
        val launchCardColors by viewModel.auraColors.collectAsStateWithLifecycle()
        val launchGradient = remember(launchCardColors, theme.primaryColor, theme.secondaryColor) {
            Brush.linearGradient(
                colors = listOf(
                    (launchCardColors.getOrNull(0) ?: theme.primaryColor).copy(alpha = 0.35f),
                    (launchCardColors.getOrNull(1) ?: theme.secondaryColor).copy(alpha = 0.25f),
                    theme.secondaryColor.copy(alpha = 0.28f)
                )
            )
        }
        val launchBorderGradient = remember(launchCardColors, theme.primaryColor, theme.secondaryColor) {
            Brush.linearGradient(
                colors = listOf(
                    theme.primaryColor.copy(alpha = 0.75f),
                    theme.secondaryColor.copy(alpha = 0.75f),
                    (launchCardColors.getOrNull(2) ?: theme.primaryColor).copy(alpha = 0.65f)
                )
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .testTag("launch_floating_lyrics_card"),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF09222E)),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.5f)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(launchGradient)
                    .clickable {
                        onLaunchFloatingBubble()
                    }
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                Color(0xFF00E5FF),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Launch Floating Lyrics Bubble",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.SansSerif
                        )
                        Text(
                            text = if (hasOverlayPermission) "Always-visible floating bubble & HUD over any app" else "Tap to grant overlay access & launch floating bubble",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.SansSerif
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Start",
                    tint = Color(0xFF00E5FF),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // =========================================================================
        // TOP LIVE SYNCED LYRICS DISPLAY PANEL (IMMEDIATELY BELOW FLOATING LAUNCH PANEL)
        // =========================================================================
        val isListeningToAmbient by viewModel.isListeningToAmbient.collectAsStateWithLifecycle()
        val ambientRecognitionState by viewModel.recognitionState.collectAsStateWithLifecycle()
        val useNativeScript by viewModel.useNativeScriptLyrics.collectAsStateWithLifecycle()
        val showMeaning by viewModel.showMeaning.collectAsStateWithLifecycle()
        val isWordSyncEnabled by viewModel.isWordByWordSync.collectAsStateWithLifecycle()

        // Dynamic cover-tinted card container color (Deep teal matching older version snap)
        val dynamicCardBg = Color(0xFF0A2735)

        // Live Album Player and Active Scrolling Lyrics (Positioned at Top!)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (title.isEmpty()) 250.dp else 390.dp)
                .padding(bottom = 14.dp)
                .testTag("top_live_lyrics_card"),
            colors = CardDefaults.cardColors(containerColor = dynamicCardBg),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.5f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
            ) {
                // Dynamic Album Cover Stage Glow Backdrop
                val stageGlowColors = remember(theme.primaryColor, theme.secondaryColor) {
                    listOf(
                        theme.primaryColor.copy(alpha = 0.28f),
                        theme.secondaryColor.copy(alpha = 0.18f),
                        theme.primaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(55.dp)
                        .background(
                            Brush.radialGradient(colors = stageGlowColors)
                        )
                )

                if (title.isEmpty()) {
                    // LIVE MUSIC LISTENER WAITING STATE (No Dummy/Test Data)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        val infiniteTransition = rememberInfiniteTransition(label = "pulse_radar")
                        val pulseScale by infiniteTransition.animateFloat(
                            initialValue = 0.88f,
                            targetValue = 1.12f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1400, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulse"
                        )
                        val pulseAlpha by infiniteTransition.animateFloat(
                            initialValue = 0.4f,
                            targetValue = 0.95f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1400, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulse_alpha"
                        )

                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .graphicsLayer(scaleX = pulseScale, scaleY = pulseScale)
                                .clip(CircleShape)
                                .background(Color(0xFF00E5FF).copy(alpha = 0.12f))
                                .border(1.5.dp, Color(0xFF00E5FF).copy(alpha = pulseAlpha), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Headphones,
                                contentDescription = "Listening",
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00E5FF))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "LISTENING FOR LIVE MUSIC",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF00E5FF),
                                letterSpacing = 1.3.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Play a song on any platform or tap below to detect music playing on your device or around you!",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            lineHeight = 14.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                                Button(
                                    onClick = { onLaunchNotificationDetect() },
                                    modifier = Modifier.heightIn(min = 46.dp),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF00E5FF),
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Scan Device Media", fontSize = 12.sp, color = Color.Black, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                                }
                        }
                    }
                } else {
                    // LIVE TRACK DETECTED - SPOTIFY / APPLE STYLE LYRICS DISPLAY AT TOP
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Album Artwork with AsyncImage / Bitmap support & Aura Color Framing
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(theme.primaryColor.copy(alpha = 0.2f))
                                    .border(
                                        width = 1.5.dp,
                                        brush = com.example.ui.theme.AuraThemeTokens.dynamicAuraFrameBrush(
                                            primary = theme.primaryColor,
                                            secondary = theme.secondaryColor
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                val safeArtBmp = artBitmap.toSafeImageBitmap()
                                if (safeArtBmp != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = safeArtBmp,
                                        contentDescription = "Album Art",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else if (artUrl.isNotEmpty()) {
                                    AsyncImage(
                                        model = artUrl,
                                        contentDescription = "Album Art",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        onSuccess = { successState ->
                                            val drawable = successState.result.drawable
                                            if (drawable is android.graphics.drawable.BitmapDrawable) {
                                                MediaStateHolder.processAlbumArtBitmap(drawable.bitmap)
                                            }
                                        }
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, contentDescription = "Cover", tint = theme.primaryColor, modifier = Modifier.size(24.dp))
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                if (sourceAppName.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(theme.primaryColor)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = sourceAppName.uppercase(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 1.sp,
                                            color = theme.primaryColor
                                        )
                                    }
                                }
                                Text(
                                    text = title,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontFamily = customFontFamily
                                )
                                Text(
                                    text = if (currentAlbum.isNotEmpty()) "$artist • $currentAlbum" else artist,
                                    fontSize = 12.sp,
                                    color = theme.secondaryColor.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontFamily = customFontFamily
                                )
                            }

                            // Favorite toggle
                            IconButton(
                                onClick = {
                                    viewModel.toggleCurrentFavorite()
                                    if (isFav) {
                                        Toast.makeText(context, "Removed from offline favorites", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Saved permanently to offline favorites!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.size(32.dp).testTag("favorite_heart_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Toggle Favorite",
                                    tint = if (isFav) Color.Red else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = onOpenSpotifyStage,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Fullscreen Karaoke Stage",
                                    tint = theme.primaryColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    viewModel.refreshLyrics()
                                    Toast.makeText(context, "Refreshing lyrics...", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(32.dp).testTag("main_display_refresh_lyrics")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Lyrics",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // LYRICS SHORTCUTS BAR: Romanize • Translate • Meaning (Tinted with Album Cover Colors)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 1. Romanize Shortcut Pill
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (!useNativeScript) theme.primaryColor.copy(alpha = 0.25f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        1.dp,
                                        if (!useNativeScript) theme.primaryColor
                                        else theme.primaryColor.copy(alpha = 0.35f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable { viewModel.toggleScriptLyrics() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("dashboard_romanize_shortcut"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (useNativeScript) "देव" else "Eng",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = theme.primaryColor
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (useNativeScript) "Romanize" else "Romanized",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }

                            // 2. Translate Shortcut Pill
                            val isTranslateActive = settings.showTranslation
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (isTranslateActive) theme.secondaryColor.copy(alpha = 0.28f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isTranslateActive) theme.secondaryColor
                                        else Color.White.copy(alpha = 0.2f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable { viewModel.toggleTranslation() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("dashboard_translate_shortcut"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Translate,
                                    contentDescription = "Translate",
                                    tint = if (isTranslateActive) theme.secondaryColor else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Translate",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isTranslateActive) theme.secondaryColor else Color.White,
                                    maxLines = 1
                                )
                            }

                            // 3. Context / Meaning Shortcut Pill
                            val isMeaningActive = showMeaning
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (isMeaningActive) theme.primaryColor.copy(alpha = 0.28f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isMeaningActive) theme.primaryColor
                                        else Color.White.copy(alpha = 0.2f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable { viewModel.toggleMeaning() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("dashboard_context_shortcut"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Context & Meaning",
                                    tint = if (isMeaningActive) theme.primaryColor else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Context",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isMeaningActive) theme.primaryColor else Color.White,
                                    maxLines = 1
                                )
                            }

                            // 4. Word-by-Word Sync Shortcut Pill (Bitchord Style)
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (isWordSyncEnabled) theme.primaryColor.copy(alpha = 0.25f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isWordSyncEnabled) theme.primaryColor
                                        else Color.White.copy(alpha = 0.2f),
                                        RoundedCornerShape(50)
                                    )
                                    .clickable { viewModel.toggleWordByWordSync() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("dashboard_word_sync_shortcut"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SpatialAudio,
                                    contentDescription = "Word-by-Word Sync",
                                    tint = if (isWordSyncEnabled) theme.primaryColor else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (isWordSyncEnabled) "Word" else "Line",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isWordSyncEnabled) theme.primaryColor else Color.White,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                        Spacer(modifier = Modifier.height(6.dp))

                        // Live Scrolling Lyrics Box (Spotify / Apple ExtraBold Style)
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (lyricsList.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            color = Color(0xFF00E5FF),
                                            strokeWidth = 2.5.dp
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Searching synced lyrics...",
                                            color = Color.LightGray.copy(alpha = 0.85f),
                                            fontSize = 13.sp,
                                            fontFamily = FontFamily.SansSerif,
                                            textAlign = TextAlign.Center
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.SearchOff,
                                            contentDescription = "No lyrics found",
                                            tint = Color(0xFF00E5FF),
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = if (title.isNotBlank()) "No lyrics found for \"$title\"" else "No lyrics found",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.SansSerif,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Verified synchronized lyrics could not be matched automatically.",
                                            color = Color.White.copy(alpha = 0.6f),
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.SansSerif,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Button(
                                            onClick = { showReSearchDialog = true },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF00E5FF),
                                                contentColor = Color.Black
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                            modifier = Modifier.heightIn(min = 42.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = "Search Alternate Lyrics",
                                                tint = Color.Black,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Search Alternate Lyrics",
                                                color = Color.Black,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp,
                                                fontFamily = FontFamily.SansSerif,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            } else {
                                ScrollingLyricsList(
                                    lyricsList = lyricsList,
                                    progress = progress,
                                    theme = theme,
                                    fontFamily = customFontFamily,
                                    lyricsLayout = settings.lyricsLayout,
                                    fontSize = settings.lyricsFontSize,
                                    fontWeight = OverlayThemeConfig.resolveFontWeight(settings.lyricsFontWeight),
                                    isHapticEnabled = settings.isHapticEngineEnabled && isPremiumActive,
                                    displayStyle = settings.displayStyle,
                                    isPlaying = isPlaying,
                                    showTranslationEnabled = settings.showTranslation,
                                    isAllCaps = settings.isAllCapsLyrics
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Passive Live Sync Progress Bar (No seek slider or transport buttons per user requirement)
                        val fraction = if (duration > 0) (progress.toFloat() / duration).coerceIn(0f, 1f) else 0f
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatTime(progress), fontSize = 10.sp, color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.SemiBold)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .background(theme.primaryColor, CircleShape)
                                )
                            }
                            Text(formatTime(duration), fontSize = 10.sp, color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // =========================================================================
        // RECOGNITION & LYRICS SOLUTIONS PANEL (ALWAYS VISIBLE ON HOME PAGE)
        // Provides both solutions per user requirement:
        // 1. Acoustic Audio Radar (redesigned from hearing button to distinct wave equalizer)
        // 2. Re-Search Lyrics (search lyrics again if fetched are short, incorrect, or out of sync)
        // =========================================================================
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .testTag("ambient_recognition_card"),
            colors = CardDefaults.cardColors(containerColor = dynamicCardBg),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.5f)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(theme.primaryColor.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = "Recognition Tools",
                            tint = theme.primaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SMART RECOGNITION & LYRICS TOOLS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.1.sp,
                            color = theme.primaryColor
                        )
                        Text(
                            text = "Acoustic audio identification & alternate sync resolver",
                            fontSize = 9.sp,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isListeningToAmbient) {
                    val listeningAmps = (ambientRecognitionState as? com.example.service.RecognitionState.Listening)?.waveformAmplitudes ?: emptyList()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00E5FF))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Song Identifier: Listening to music around you...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .fillMaxWidth(0.85f),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (listeningAmps.isNotEmpty()) {
                                listeningAmps.forEach { amp ->
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height((amp * 32f).coerceIn(4f, 32f).dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(0xFF00E5FF))
                                    )
                                }
                            } else {
                                for (i in 1..14) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height((6 + (i % 5) * 5).dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(0xFF00E5FF).copy(alpha = 0.6f))
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = { viewModel.stopAmbientAudioRecognition() },
                            modifier = Modifier.heightIn(min = 38.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                        ) {
                            Text("Cancel Listening", fontSize = 10.sp, color = Color.White, maxLines = 1, softWrap = false)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Solution 1: Song Identifier Button (ambient song identification & instant sync)
                        Button(
                            onClick = { onLaunchAmbientListening() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 66.dp)
                                .testTag("hear_ambient_music_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E5FF),
                                contentColor = Color.Black
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = "Song Identifier",
                                    tint = Color.Black,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(verticalArrangement = Arrangement.Center) {
                                    Text(
                                        text = "Song Identifier",
                                        color = Color.Black,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        fontFamily = FontFamily.SansSerif,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Identify Songs Nearby",
                                        color = Color.Black.copy(alpha = 0.8f),
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 9.5.sp,
                                        lineHeight = 12.sp,
                                        fontFamily = FontFamily.SansSerif,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Solution 2: Re-Search Lyrics Button (Search again if incorrect/short/unsynced)
                        OutlinedButton(
                            onClick = {
                                showReSearchDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 66.dp)
                                .testTag("research_lyrics_options_button"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            border = BorderStroke(1.5.dp, Color(0xFF00E5FF)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFF071F2B)
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Re-Search Lyrics",
                                    tint = Color(0xFF00E5FF),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(verticalArrangement = Arrangement.Center) {
                                    Text(
                                        text = "Re-Search Lyrics",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        fontFamily = FontFamily.SansSerif,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Fix Short / Unsynced",
                                        color = Color(0xFF00E5FF),
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 9.5.sp,
                                        lineHeight = 12.sp,
                                        fontFamily = FontFamily.SansSerif,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // SONG LYRICS SEARCH BAR
        Card(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.35f)),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "SEARCH & FETCH LYRICS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = theme.primaryColor
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputSongName,
                        onValueChange = { inputSongName = it },
                        placeholder = { Text("Track Title (e.g. Midnight Echoes)", fontSize = 11.5.sp, color = Color.Gray) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primaryColor,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    OutlinedTextField(
                        value = inputArtistName,
                        onValueChange = { inputArtistName = it },
                        placeholder = { Text("Artist (e.g. Luna Waves)", fontSize = 11.5.sp, color = Color.Gray) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primaryColor,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                val searchFg = theme.primaryColor.contrastForeground()
                Button(
                    onClick = {
                        if (inputSongName.isBlank()) {
                            Toast.makeText(context, "Please enter a track title", Toast.LENGTH_SHORT).show()
                        } else {
                            val titleSearch = inputSongName.trim()
                            val artistSearch = inputArtistName.trim().ifBlank { "Unknown Artist" }
                            val durationMs = (inputDurationSecs.toLongOrNull() ?: 180L) * 1000L
                            viewModel.simulatePlaybackChange(titleSearch, artistSearch, durationMs)
                            Toast.makeText(context, "Searching & fetching lyrics for '$titleSearch'...", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.primaryColor,
                        contentColor = searchFg
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = searchFg, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Search & Load Synced Lyrics", color = searchFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Dedicated Manual Offset Sync Calibration Panel (when a track is active)
        if (title.isNotEmpty()) {
            val offsetState by MediaStateHolder.lyricsOffset.collectAsState()
            val activeLyricStateVal by viewModel.activeLyricState.collectAsStateWithLifecycle()
            OffsetSyncController(
                currentOffsetMs = offsetState,
                onOffsetChanged = { newOffset ->
                    MediaStateHolder.setLyricsOffset(newOffset)
                },
                theme = theme,
                activeLine = activeLyricStateVal.activeLine,
                currentProgressMs = progress,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // OFFLINE FAVORITES LAYOUT
        Text(
            text = "OFFLINE FAVORITES (${favoriteSongs.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = theme.primaryColor,
            modifier = Modifier.align(Alignment.Start)
        )
        Text(
            text = "These tracks have their entire synced scrolling lyrics cached locally in persistent storage. You can access and view them with perfect second-by-second scrolling anytime without an internet connection.",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (favoriteSongs.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.02f)),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No offline favorites saved yet.",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.4f)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Play any track & tap the Heart icon inside the cover player to save them locally!",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.3f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            favoriteSongs.forEach { favorite ->
                val isCurrentlyActive = title.trim().lowercase() == favorite.title.trim().lowercase() &&
                        artist.trim().lowercase() == favorite.artist.trim().lowercase()

                Button(
                    onClick = {
                        viewModel.playFavoriteLocally(favorite.artist, favorite.title, favorite.timedLyricsRaw)
                        Toast.makeText(context, "Playing '${favorite.title}' fully offline!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isCurrentlyActive) theme.primaryColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.04f)
                    ),
                    border = BorderStroke(1.dp, if (isCurrentlyActive) theme.primaryColor else Color.White.copy(alpha = 0.05f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = Color.Red,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.Start) {
                                Text(
                                    text = favorite.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = favorite.artist,
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isCurrentlyActive) {
                                Text(
                                    text = "Playing",
                                    fontSize = 11.sp,
                                    color = theme.primaryColor,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    viewModel.toggleFavorite(favorite.artist, favorite.title, emptyList())
                                    Toast.makeText(context, "Removed '${favorite.title}' from favorites", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove favorite",
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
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

// Scrolling lyrics compiler element
@Composable
fun ScrollingLyricsList(
    lyricsList: List<TimedLine>,
    progress: Long,
    theme: VisualThemePreset,
    fontFamily: FontFamily,
    lyricsLayout: String,
    fontSize: Float,
    fontWeight: FontWeight = FontWeight.Bold,
    isHapticEnabled: Boolean = false,
    displayStyle: String = "Simple",
    isPlaying: Boolean = true,
    showTranslationEnabled: Boolean = false,
    isAllCaps: Boolean = false
) {
    val inactiveWeight = when {
        fontWeight.weight >= FontWeight.ExtraBold.weight -> FontWeight.Bold
        fontWeight.weight >= FontWeight.Bold.weight -> FontWeight.SemiBold
        else -> FontWeight.Normal
    }
    val offsetState by MediaStateHolder.lyricsOffset.collectAsState()
    val adjustedProgress = (progress + offsetState).coerceAtLeast(0L)

    // Find active lyric index with offset calibration and safe range
    val activeIndex = remember(lyricsList, adjustedProgress) {
        if (lyricsList.isEmpty()) -1
        else {
            val maxIdx = (lyricsList.size - 1).coerceAtLeast(0)
            val index = lyricsList.indexOfLast { it.timeMs <= adjustedProgress }
            if (index == -1) 0 else index.coerceIn(0, maxIdx)
        }
    }

    val context = LocalContext.current
    LaunchedEffect(activeIndex) {
        if (isHapticEnabled && activeIndex > 0 && lyricsList.isNotEmpty()) {
            try {
                val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            android.os.VibrationEffect.createOneShot(
                                30L, // 30ms crisp pulse
                                android.os.VibrationEffect.DEFAULT_AMPLITUDE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(30L)
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var isUserInteracting by remember { mutableStateOf(false) }

    // Animatable vertical scroll offset target for smooth spring/tween centering
    val centerAnimatable = remember { androidx.compose.animation.core.Animatable(0f) }

    // Detect user manual scrolling to pause auto-center temporarily
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            isUserInteracting = true
        } else {
            delay(3500) // Resume auto centering after 3.5s of user inactivity
            isUserInteracting = false
        }
    }

    // Auto-scroll mechanism to center active lyric line vertically on playback or seeks.
    LaunchedEffect(activeIndex, lyricsList.size, isUserInteracting) {
        if (lyricsList.isNotEmpty() && activeIndex in lyricsList.indices && !isUserInteracting) {
            try {
                val maxIdx = (lyricsList.size - 1).coerceAtLeast(0)
                val targetIndex = activeIndex.coerceIn(0, maxIdx)
                val viewportHeightPx = listState.layoutInfo.viewportSize.height
                val targetOffset = if (viewportHeightPx > 0) {
                    val itemInfo = listState.layoutInfo.visibleItemsInfo.find { it.index == targetIndex }
                    val itemSizePx = itemInfo?.size ?: with(density) { 90.dp.roundToPx() }
                    (viewportHeightPx / 2) - (itemSizePx / 2)
                } else {
                    with(density) { 160.dp.roundToPx() }
                }

                // If user seeked far away (> 6 items), jump instantly to avoid animating through dozens of items
                val firstVisible = listState.firstVisibleItemIndex
                if (kotlin.math.abs(targetIndex - firstVisible) > 6) {
                    listState.scrollToItem(targetIndex, -targetOffset)
                } else {
                    listState.animateScrollToItem(targetIndex, -targetOffset)
                }
            } catch (_: Throwable) {}
        }
    }

    val useNativeScriptState by MediaStateHolder.useNativeScript.collectAsState()
    val showMeaningState by MediaStateHolder.showMeaning.collectAsState()
    val showTranslationState by MediaStateHolder.showTranslation.collectAsState()
    val isWordSyncEnabled by MediaStateHolder.isWordByWordSync.collectAsState()
    val effectiveShowTranslation = showTranslationState || showTranslationEnabled

    if (lyricsLayout == "Horizontal Single") {
        // Render single horizontal layout with seamless Compose cross-fade transition
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = activeIndex,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                     slideInVertically(animationSpec = tween(450, easing = FastOutSlowInEasing)) { it / 8 })
                        .togetherWith(
                            fadeOut(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                            slideOutVertically(animationSpec = tween(350, easing = FastOutSlowInEasing)) { -it / 8 }
                        )
                },
                label = "single_line_player_crossfade"
            ) { targetIndex ->
                val activeLineObj = lyricsList.getOrNull(targetIndex)
                val rawLine = if (!useNativeScriptState && activeLineObj?.romanization?.isNotBlank() == true) {
                    activeLineObj.romanization
                } else {
                    activeLineObj?.text ?: ""
                }
                val activeLine = if (isAllCaps) rawLine.uppercase(Locale.getDefault()) else rawLine
                val rawTrans = activeLineObj?.translation ?: ""
                val activeTranslation = if (isAllCaps) rawTrans.uppercase(Locale.getDefault()) else rawTrans
                val rawMeaning = activeLineObj?.meaning ?: ""
                val activeMeaning = if (isAllCaps) rawMeaning.uppercase(Locale.getDefault()) else rawMeaning

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeLine,
                        fontSize = fontSize.sp,
                        fontWeight = fontWeight,
                        fontFamily = fontFamily,
                        lineHeight = (fontSize + 8f).sp,
                        color = theme.primaryColor,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            shadow = Shadow(
                                color = theme.primaryColor.copy(alpha = 0.55f),
                                blurRadius = 18f
                            )
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (effectiveShowTranslation && activeTranslation.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val formattedTrans = if (isAllCaps) activeTranslation.uppercase(Locale.getDefault()) else activeTranslation
                        Text(
                            text = "“$formattedTrans”",
                            fontSize = ((fontSize - 3f)).coerceAtLeast(11.5f).sp,
                            fontFamily = fontFamily,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            color = theme.secondaryColor.copy(alpha = 0.95f),
                            textAlign = TextAlign.Center
                        )
                    }
                    if (showMeaningState && activeMeaning.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val formattedMeaning = if (isAllCaps) activeMeaning.uppercase(Locale.getDefault()) else activeMeaning
                        Text(
                            text = formattedMeaning,
                            fontSize = 11.5.sp,
                            fontStyle = FontStyle.Italic,
                            color = theme.secondaryColor.copy(alpha = 0.9f),
                            lineHeight = 16.sp,
                            fontFamily = fontFamily,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    } else {
        // Vertical Scroll layouts with Re-center Sync floating pill
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        // Fade top out
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startY = 0f,
                                endY = 40f
                            ),
                            blendMode = BlendMode.DstIn
                        )
                        // Fade bottom out
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = size.height - 40f,
                                endY = size.height
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 40.dp)
            ) {
                itemsIndexed(lyricsList) { idx, line ->
                    val isActive = idx == activeIndex
                    val isPastValue = idx < activeIndex
                    
                    val scale by animateFloatAsState(
                        targetValue = if (isActive) {
                            when (displayStyle) {
                                "Spotify" -> 1.15f
                                "Typewriter" -> 1.02f
                                else -> 1.15f
                            }
                        } else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                        label = "line_scale"
                    )
                    
                    val alpha by animateFloatAsState(
                        targetValue = if (isActive) 1.0f 
                        else if (isPastValue) {
                            if (displayStyle == "Typewriter") 1.0f else 0.35f
                        } 
                        else {
                            if (displayStyle == "Spotify") 0.3f else 0.55f
                        },
                        animationSpec = tween(400, easing = FastOutSlowInEasing),
                        label = "line_alpha"
                    )

                    val animatedTextColor by animateColorAsState(
                        targetValue = if (isActive) Color.White else theme.secondaryColor.copy(alpha = 0.55f),
                        animationSpec = tween(400, easing = FastOutSlowInEasing),
                        label = "line_text_color"
                    )

                    val animatedContainerBg by animateColorAsState(
                        targetValue = if (isActive) theme.primaryColor.copy(alpha = 0.16f) else Color.Transparent,
                        animationSpec = tween(400, easing = FastOutSlowInEasing),
                        label = "line_container_bg"
                    )

                    val animatedBorderColor by animateColorAsState(
                        targetValue = if (isActive) theme.primaryColor.copy(alpha = 0.38f) else Color.Transparent,
                        animationSpec = tween(400, easing = FastOutSlowInEasing),
                        label = "line_border_color"
                    )

                    val rawBase = if (!useNativeScriptState && line.romanization.isNotBlank()) {
                        line.romanization
                    } else {
                        line.text
                    }
                    val baseText = if (isAllCaps) rawBase.uppercase(Locale.getDefault()) else rawBase

                    val displayText = if (displayStyle == "Typewriter" && isActive) {
                        val timeSinceStart = (adjustedProgress - line.timeMs).coerceAtLeast(0)
                        val charsToShow = (timeSinceStart / 40f).toInt().coerceIn(0, baseText.length)
                        baseText.take(charsToShow)
                    } else {
                        baseText
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = scale, scaleY = scale, alpha = alpha)
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                if (isActive) {
                                    Modifier.background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                theme.primaryColor.copy(alpha = 0.22f),
                                                theme.secondaryColor.copy(alpha = 0.14f),
                                                theme.primaryColor.copy(alpha = 0.05f)
                                            )
                                        )
                                    )
                                } else {
                                    Modifier.background(animatedContainerBg)
                                }
                            )
                            .border(
                                width = if (isActive) 1.2.dp else 0.dp,
                                color = animatedBorderColor,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                MediaStateHolder.syncToLine(line.timeMs)
                                Toast.makeText(context, "Synced lyrics to this line (${line.timeMs / 1000}s)", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = if (lyricsLayout == "Vertical Traditional") Alignment.Start else Alignment.CenterHorizontally
                    ) {
                        if (useNativeScriptState && line.romanization.isNotEmpty() && line.romanization != line.text && isActive) {
                            Text(
                                text = if (isAllCaps) line.romanization.uppercase(Locale.getDefault()) else line.romanization,
                                fontSize = ((fontSize - 4f)).coerceAtLeast(11f).sp,
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.primaryColor,
                                textAlign = if (lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                        if (isActive && isWordSyncEnabled) {
                            com.example.ui.components.WordByWordLyricLine(
                                line = line,
                                displayText = displayText,
                                currentProgressMs = adjustedProgress,
                                isActive = true,
                                isWordSyncEnabled = true,
                                primaryColor = theme.primaryColor,
                                secondaryColor = theme.secondaryColor,
                                fontSize = (fontSize + 4f).sp,
                                fontWeight = fontWeight,
                                fontFamily = fontFamily,
                                textAlign = if (lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                lineHeight = (fontSize + 12f).sp,
                                isAllCaps = isAllCaps,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(
                                text = displayText,
                                fontSize = (if (isActive) (fontSize + 4f) else fontSize).sp,
                                fontWeight = if (isActive) fontWeight else inactiveWeight,
                                fontFamily = fontFamily,
                                color = animatedTextColor,
                                lineHeight = (if (isActive) (fontSize + 12f) else (fontSize + 6f)).sp,
                                textAlign = if (lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                style = TextStyle(
                                    shadow = if (isActive) Shadow(
                                        color = theme.primaryColor.copy(alpha = 0.55f),
                                        blurRadius = 18f
                                    ) else null
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (effectiveShowTranslation && isActive && line.translation.isNotBlank()) {
                            val formattedTrans = if (isAllCaps) line.translation.uppercase(Locale.getDefault()) else line.translation
                            Text(
                                text = "“$formattedTrans”",
                                fontSize = ((fontSize - 3f)).coerceAtLeast(11.5f).sp,
                                fontFamily = fontFamily,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Medium,
                                color = theme.secondaryColor.copy(alpha = 0.95f),
                                textAlign = if (lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (showMeaningState && isActive && line.meaning.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val formattedMeaning = if (isAllCaps) line.meaning.uppercase(Locale.getDefault()) else line.meaning
                            Text(
                                text = formattedMeaning,
                                fontSize = 11.5.sp,
                                fontStyle = FontStyle.Italic,
                                color = theme.secondaryColor.copy(alpha = 0.9f),
                                lineHeight = 16.sp,
                                fontFamily = fontFamily,
                                textAlign = if (lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Floating Re-center Sync pill button when user manually scrolls
            if (isUserInteracting && lyricsList.isNotEmpty()) {
                Surface(
                    onClick = { isUserInteracting = false },
                    shape = RoundedCornerShape(20.dp),
                    color = theme.primaryColor,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .zIndex(10f)
                ) {
                    val recenterFg = theme.primaryColor.contrastForeground()
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerticalAlignCenter,
                            contentDescription = "Re-center Sync",
                            tint = recenterFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Re-center Sync",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = recenterFg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else if (!isPlaying && lyricsList.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, theme.secondaryColor.copy(alpha = 0.4f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .zIndex(10f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = "Playback Paused",
                            tint = theme.secondaryColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Auto-scroll Paused (Media Paused)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// AESTHETICS & THEMES TAB
// ==========================================

@Composable
fun AestheticsTab(
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    customFontFamily: FontFamily,
    isPremiumActive: Boolean,
    onRequireUnlock: (String) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text(
            text = "AESTHETICS LAB",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = theme.primaryColor
        )
        Text(
            text = "Personalize colors, fonts, ambient backgrounds and layout directions tailored to your mood.",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.5f)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Dynamic playlists theme toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Dynamic Playlist Aesthetics", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                    }
                    Text("Auto-extract vibrant visual palettes matching the current playing song.", fontSize = 11.sp, color = Color.LightGray.copy(alpha = 0.6f))
                }

                Switch(
                    checked = settings.isDynamicTheme,
                    onCheckedChange = { checked ->
                        viewModel.toggleDynamicTheme(checked)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.primaryColor,
                        checkedTrackColor = theme.primaryColor.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.testTag("dynamic_theme_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (!settings.isDynamicTheme) {
            // Preset grid selections
            Text("Select Design Preset Theme", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LYRICS_THEMES.forEach { preset ->
                    val isSelected = settings.selectedTheme == preset.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.updateTheme(preset.name)
                                Toast.makeText(context, "Preset applied: ${preset.name}", Toast.LENGTH_SHORT).show()
                            }
                            .border(
                                1.5.dp,
                                if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.1f),
                                RoundedCornerShape(12.dp)
                            )
                            .background(Color.White.copy(alpha = 0.02f), RoundedCornerShape(12.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Color spheres previews
                        Row {
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(preset.backgroundColor))
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(preset.primaryColor))
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(preset.highlightColor))
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(if (preset.isOledBlack) "OLED Optimized" else "Ambient Glow", color = Color.Gray, fontSize = 11.sp)
                        }

                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = "Applied", tint = theme.primaryColor, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        // Custom Fonts List
        Text("Creative Typography Style", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(10.dp))

        val fontsList = remember {
            LyricsFontSpecs.AVAILABLE_FONTS + "Dyslexic Friendly"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            fontsList.forEach { fName ->
                val isSelected = settings.selectedFont == fName
                val demoFontFamily = LyricsFontSpecs.getFontFamily(fName)
                
                Box(
                    modifier = Modifier
                        .width(124.dp)
                        .heightIn(min = 85.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            1.dp,
                            if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(12.dp)
                        )
                        .background(if (isSelected) theme.primaryColor.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.02f))
                        .clickable {
                            viewModel.updateFont(fName)
                        }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Abc",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = demoFontFamily,
                            color = if (isSelected) theme.primaryColor else Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = fName,
                            fontSize = 11.sp,
                            color = if (isSelected) theme.primaryColor else Color.LightGray,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Quick ALL CAPS Typography Formatting Toggle
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (settings.isAllCapsLyrics) theme.primaryColor.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.06f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("ALL CAPS Lyrics Display", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp)
                    Text("Forces all lyrics in the main stage, floating overlay, and AOD to render in UPPERCASE.", fontSize = 11.sp, color = Color.LightGray.copy(alpha = 0.6f))
                }
                Switch(
                    checked = settings.isAllCapsLyrics,
                    onCheckedChange = { viewModel.updateAllCapsLyrics(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.primaryColor,
                        checkedTrackColor = theme.primaryColor.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.testTag("all_caps_switch_typography")
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Screen Savers Ambient Section
        // Screen Savers Ambient Section
        Text("Real-Time Audio Waveform & Canvas Visualizers", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        Text("Interactive, procedural Canvas engines reacting dynamically to audio waveform frequencies and playback.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(10.dp))

        val saversConfigs = listOf(
            "Neon Audio Waveform",
            "Radial Equalizer Pulse",
            "Symmetric Studio Bars",
            "Liquid Audio Plasma",
            "Cyber Warp Grid",
            "Falling Celestial Comets",
            "Iridescent Floating Bubbles",
            "Cosmic Star Showers",
            "Purple Aurora Waves",
            "Retro Starfield",
            "Cyberpunk Matrix Rain",
            "Bokeh Particle Drift",
            "Cosmic Space-Dust Particles",
            "None"
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            saversConfigs.forEach { saver ->
                val isSelected = settings.screenSaver == saver
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, if (isSelected) theme.primaryColor else Color.Transparent, RoundedCornerShape(10.dp))
                        .background(if (isSelected) theme.primaryColor.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.03f))
                        .clickable {
                            viewModel.updateScreenSaver(saver)
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when (saver) {
                            "Neon Audio Waveform" -> Icons.Default.GraphicEq
                            "Radial Equalizer Pulse" -> Icons.Default.Album
                            "Symmetric Studio Bars" -> Icons.Default.BarChart
                            "Liquid Audio Plasma" -> Icons.Default.BlurOn
                            "Cyber Warp Grid" -> Icons.Default.GridOn
                            "Falling Celestial Comets" -> Icons.Default.Brightness7
                            "Iridescent Floating Bubbles" -> Icons.Default.BubbleChart
                            "Cosmic Star Showers" -> Icons.Default.Shower
                            "None" -> Icons.Default.Close
                            "Purple Aurora Waves" -> Icons.Default.Waves
                            "Retro Starfield" -> Icons.Default.Star
                            "Cyberpunk Matrix Rain" -> Icons.Default.Grain
                            "Cosmic Space-Dust Particles" -> Icons.Default.AutoAwesome
                            else -> Icons.Default.Equalizer
                        },
                        contentDescription = null,
                        tint = if (isSelected) theme.primaryColor else Color.Gray
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = saver,
                        color = if (isSelected) theme.primaryColor else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Panel Ambient Background Glow Presets (Dashboard Stage Layer)
        Text("Lyrics Dashboard Ambient Glow", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        Text("Subtle background particles rendered behind the live lyrics panel.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(8.dp))
        val panelPresets = listOf(
            listOf("Comets" to "Comets", "Bubbles" to "Bubbles", "Showers" to "Showers", "Pulse" to "Pulse"),
            listOf("Wave" to "Wave", "Particles" to "Particles", "Embers" to "Embers", "None" to "Off")
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            panelPresets.forEach { rowList ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowList.forEach { (effectVal, label) ->
                        val isSelected = settings.panelBackgroundEffect.equals(effectVal, ignoreCase = true)
                        OutlinedButton(
                            onClick = { viewModel.setPanelBackgroundEffect(effectVal) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Lyric alignments layout
        Text("LYRICS ORIENTATION", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        Text("How the lyrics stack and align on screen.", color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp))
        val selectedButtonFg = theme.primaryColor.contrastForeground()
        val layouts = listOf("Vertical Scroll", "Vertical Traditional", "Horizontal Single")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            layouts.forEach { lay ->
                val isSelected = settings.lyricsLayout == lay
                val displayName = when(lay) {
                    "Horizontal Single" -> "Single Line"
                    "Vertical Traditional" -> "Left Aligned"
                    else -> "Center List"
                }
                Button(
                    onClick = { viewModel.updateLyricsLayout(lay) },
                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.04f),
                        contentColor = if (isSelected) selectedButtonFg else Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = displayName,
                        fontSize = 10.sp,
                        color = if (isSelected) selectedButtonFg else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        
        // Detailed semantic explanation of layouts to resolve confusion
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
                .padding(8.dp)
        ) {
            val descriptionText = when (settings.lyricsLayout) {
                "Horizontal Single" -> "• Single Line: Only a single active lyric line is displayed center-stage. Perfect for clean minimalist listening or compact landscape screens."
                "Vertical Traditional" -> "• Left Aligned: Multi-line list where text starts from the left edge. Great for traditional song structure and scrolling layout alignment."
                else -> "• Center List: Centered multi-line stack that automatically scrolls up to keep the current active line highlighted in the middle."
            }
            Text(
                text = descriptionText,
                color = Color.LightGray.copy(alpha = 0.8f),
                fontSize = 10.5.sp,
                fontStyle = FontStyle.Italic
            )
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text("DISPLAY EFFECT", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
        Text("Animation style for active lyrics.", color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp))
        val displayStyles = listOf("Simple", "Typewriter", "Spotify")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            displayStyles.forEach { style ->
                val isSelected = settings.displayStyle == style
                val styleLabel = if (style == "Spotify") "Stage Glow" else style
                Button(
                    onClick = { viewModel.updateDisplayStyle(style) },
                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.04f),
                        contentColor = if (isSelected) selectedButtonFg else Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = styleLabel,
                        fontSize = 10.sp,
                        color = if (isSelected) selectedButtonFg else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Detailed semantic explanation of styles to resolve confusion
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(6.dp))
                .padding(8.dp)
        ) {
            val styleDescriptionText = when (settings.displayStyle) {
                "Typewriter" -> "• Typewriter: Characters fade and reveal letter-by-letter in sync with playback. Ideal for pacing and dynamic visual interest."
                "Spotify" -> "• Stage Glow: Heavy contrast highlights that scale up and glow prominently on the active item, with other lines gently dimmed for high focus."
                else -> "• Simple: Balanced modern scaling highlights with linear smooth transition."
            }
            Text(
                text = styleDescriptionText,
                color = Color.LightGray.copy(alpha = 0.8f),
                fontSize = 10.5.sp,
                fontStyle = FontStyle.Italic
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text("Lyrics Font Size: ${settings.lyricsFontSize.toInt()}sp", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
        Slider(
            value = settings.lyricsFontSize.coerceIn(14f, 32f),
            onValueChange = { viewModel.updateLyricsFontSize(it.coerceIn(14f, 32f)) },
            valueRange = 14f..32f,
            colors = SliderDefaults.colors(
                thumbColor = theme.primaryColor,
                activeTrackColor = theme.primaryColor
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text("Lyrics Font Weight: ${settings.lyricsFontWeight}", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OverlayThemeConfig.FONT_WEIGHT_OPTIONS.forEach { (name, weight) ->
                val isSelected = settings.lyricsFontWeight.equals(name, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.05f))
                        .border(
                            1.dp,
                            if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.1f),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { viewModel.updateLyricsFontWeight(name) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Aa",
                            fontWeight = weight,
                            fontFamily = customFontFamily,
                            fontSize = 13.sp,
                            color = if (isSelected) selectedButtonFg else Color.White
                        )
                        Text(
                            text = when (name) {
                                "Normal" -> "Norm"
                                "Medium" -> "Med"
                                "SemiBold" -> "Semi"
                                "Bold" -> "Bold"
                                "ExtraBold" -> "Heavy"
                                "Black" -> "Black"
                                else -> name
                            },
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) selectedButtonFg else Color.LightGray.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// OVERLAY TESTER (Floating premium overlay)
// ==========================================

@Composable
fun OverlayTab(
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    title: String,
    artist: String,
    progress: Long,
    duration: Long,
    lyricsList: List<TimedLine>,
    fontFamily: FontFamily,
    isSimulatedActive: Boolean,
    onToggleSimulated: (Boolean) -> Unit,
    hasOverlayPermission: Boolean = true,
    onLaunchFloatingBubble: () -> Unit = {},
    onRequestOverlayDirectly: () -> Unit = {}
) {
    val context = LocalContext.current
    val canDrawOverlays = hasOverlayPermission
    val overlayPrimaryFg = theme.primaryColor.contrastForeground()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text(
            text = "FLOATING OVERLAY STUDIO",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = theme.primaryColor
        )
        Text(
            text = "Generate a translucent touch-locked floating HUD projecting synchronized lyrics on top of other applications.",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.5f)
        )

        Spacer(modifier = Modifier.height(20.dp))

        // ==========================================
        // BASIC FLOATING FEATURES (FREE TIER)
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "1. LOCK BEHAVIORS & SYSTEM WINDOW",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                color = theme.primaryColor,
                fontFamily = FontFamily.SansSerif,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Surface(
                color = theme.primaryColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.35f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = "LOCK & WINDOW",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = theme.primaryColor,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        // 1. System-Wide Floating Window (Floats over other apps)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = theme.primaryColor.copy(alpha = 0.08f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = theme.primaryColor
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "System Floating Window",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (canDrawOverlays) "Permission Granted • Ready to float over other apps" else "Permission Required • Tap below to authorize",
                            fontSize = 11.sp,
                            color = if (canDrawOverlays) Color(0xFF4CAF50) else Color(0xFFFFB300)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Projects a translucent, draggable floating lyrics bubble on top of your music apps and home screen.",
                    fontSize = 11.5.sp,
                    color = Color.LightGray.copy(alpha = 0.85f),
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (!canDrawOverlays) {
                    Button(
                        onClick = { onRequestOverlayDirectly() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFFB300),
                            contentColor = Color.Black
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Grant 'Display Over Other Apps' Permission", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onLaunchFloatingBubble() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.primaryColor,
                                contentColor = overlayPrimaryFg
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = overlayPrimaryFg, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Floating Window", color = overlayPrimaryFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = android.content.Intent(context, com.example.service.FloatingOverlayService::class.java).apply {
                                    action = com.example.service.FloatingOverlayService.ACTION_CLOSE
                                }
                                context.startService(intent)
                                Toast.makeText(context, "Floating Overlay closed.", Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(0.6f).heightIn(min = 44.dp)
                        ) {
                            Text("Stop", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. In-App Interactive HUD Preview Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = if (isSimulatedActive) theme.primaryColor.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.02f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (isSimulatedActive) theme.primaryColor.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.05f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isSimulatedActive) Icons.Default.Check else Icons.Default.SmartDisplay,
                        contentDescription = null,
                        tint = if (isSimulatedActive) theme.primaryColor else Color.Gray
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isSimulatedActive) "In-App Overlay Preview: ACTIVE" else "In-App Overlay Preview: IDLE",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Preview and customize the draggable floating HUD inside this screen without switching apps.",
                    fontSize = 11.sp,
                    color = Color.LightGray.copy(alpha = 0.75f)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        onToggleSimulated(!isSimulatedActive)
                        Toast.makeText(
                            context,
                            if (!isSimulatedActive) "In-app overlay preview opened." else "In-app overlay preview closed.",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSimulatedActive) Color.White.copy(alpha = 0.12f) else theme.primaryColor,
                        contentColor = if (isSimulatedActive) Color.White else overlayPrimaryFg
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Text(
                        text = if (isSimulatedActive) "Hide In-App Overlay Preview" else "Open In-App Overlay Preview",
                        color = if (isSimulatedActive) Color.White else overlayPrimaryFg,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // ==========================================
        // PRO TIER ADVANCED OVERLAY FEATURES
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "2. VISUAL APPEARANCE",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = Color(0xFFFFD700).copy(alpha = 0.18f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.6f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = "VISUALS & COLORS",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Ghost-lock colors, active hex palette, acrylic frosted glass backgrounds, and drop shadows.",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
            lineHeight = 15.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Pro Feature: Touch-Proof Lock & Ghost Lock Configuration Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFD700).copy(alpha = 0.04f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 1. Primary Overlay Lock Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lock Floating Panel", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Locks the overlay in place and prevents accidental dragging while watching videos or gaming.",
                            fontSize = 11.sp,
                            color = Color.LightGray.copy(alpha = 0.75f),
                            lineHeight = 15.sp
                        )
                    }

                    Switch(
                        checked = settings.isTouchLocked,
                        onCheckedChange = {
                            viewModel.updateTouchLocked(it)
                            if (it && !isSimulatedActive) {
                                onToggleSimulated(true)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFFFFD700),
                            checkedTrackColor = Color(0xFFFFD700).copy(alpha = 0.5f)
                        )
                    )
                }

                HorizontalDivider(color = Color(0xFFFFD700).copy(alpha = 0.15f))

                // 2. Fully Invisible Panel When Locked (Ghost Mode) Option
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Make Panel Fully Invisible When Locked", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "When locked, the background, card frame, and controls fade out cleanly—only your synchronized floating lyrics remain visible. Double-tap the panel anytime to unlock directly.",
                            fontSize = 11.sp,
                            color = Color.LightGray.copy(alpha = 0.75f),
                            lineHeight = 15.sp
                        )
                    }

                    Switch(
                        checked = settings.isGhostLockEnabled,
                        onCheckedChange = { viewModel.updateGhostLockEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFFFFD700),
                            checkedTrackColor = Color(0xFFFFD700).copy(alpha = 0.5f)
                        )
                    )
                }

                HorizontalDivider(color = Color(0xFFFFD700).copy(alpha = 0.15f))

                // 3. Active Lyrics Color in Hex Format (Easy Configurator)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Palette, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Active Lyrics Color (Hex Format)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        }

                        // Live preview color swatch pill
                        val currentParsedColor = remember(settings.overlayHexColor) {
                            OverlayThemeConfig.parseHexColor(settings.overlayHexColor)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = currentParsedColor.copy(alpha = 0.2f),
                            border = BorderStroke(1.5.dp, currentParsedColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(currentParsedColor)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = settings.overlayHexColor.uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = currentParsedColor
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Customize the exact Hex color for active synchronized lyrics in ghost-lock mode or with the Custom Hex palette.",
                        fontSize = 10.5.sp,
                        color = Color.LightGray.copy(alpha = 0.7f),
                        lineHeight = 14.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick-Tap Preset Hex Color Chips
                    Text("Popular High-Contrast Hex Swatches:", fontSize = 10.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        OverlayThemeConfig.POPULAR_HEX_PRESETS.forEach { preset ->
                            val isSelected = settings.overlayHexColor.equals(preset.hex, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSelected) preset.color.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.05f),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = if (isSelected) preset.color else Color.White.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.clickable {
                                    viewModel.updateOverlayHexColor(preset.hex)
                                    viewModel.updateOverlayColorPalette("Custom Hex")
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(preset.color)
                                            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = preset.name,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (isSelected) preset.color else Color.White
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.Check, contentDescription = null, tint = preset.color, modifier = Modifier.size(11.dp))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Direct Hex Input Field with Live Reactive Apply
                    var hexInputText by remember(settings.overlayHexColor) { mutableStateOf(settings.overlayHexColor) }
                    val isHexValid = remember(hexInputText) {
                        val clean = hexInputText.trim().removePrefix("#")
                        (clean.length == 6 || clean.length == 8 || clean.length == 3) &&
                        clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = hexInputText,
                            onValueChange = { newVal ->
                                hexInputText = newVal
                                val clean = newVal.trim().removePrefix("#")
                                if ((clean.length == 6 || clean.length == 8) && clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                                    viewModel.updateOverlayHexColor("#$clean")
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                            placeholder = { Text("#00FF66", fontSize = 12.sp, color = Color.Gray) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White),
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(OverlayThemeConfig.parseHexColor(hexInputText))
                                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFFFD700),
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedContainerColor = Color.Black.copy(alpha = 0.3f),
                                unfocusedContainerColor = Color.Black.copy(alpha = 0.3f)
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )

                        Button(
                            onClick = {
                                val clean = hexInputText.trim().removePrefix("#")
                                if (isHexValid) {
                                    val formatted = "#$clean"
                                    viewModel.updateOverlayHexColor(formatted)
                                    viewModel.updateOverlayColorPalette("Custom Hex")
                                    Toast.makeText(context, "Hex Color $formatted applied!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Please enter a valid 6-digit hex code (e.g. #00FF66)", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD700)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 50.dp)
                        ) {
                            Text("Apply", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // =========================================================
        // OVERLAY READABILITY & APPEARANCE CUSTOMIZATION SETTINGS
        // =========================================================
        Text(
            text = "OVERLAY READABILITY & APPEARANCE",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = theme.primaryColor
        )
        Text(
            text = "Fine-tune font size, typography weight, high-contrast color palettes, and backing styles to ensure crystal clear readability over videos, games, social feeds, and wallpapers.",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.55f)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 1. FONT SIZE SECTION
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Overlay Font Size",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = "${settings.overlayFontSize.toInt()} sp",
                        fontWeight = FontWeight.ExtraBold,
                        color = theme.primaryColor,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Slider(
                    value = settings.overlayFontSize.coerceIn(12f, 28f),
                    onValueChange = { viewModel.updateOverlayFontSize(it.coerceIn(12f, 28f)) },
                    valueRange = 12f..28f,
                    colors = SliderDefaults.colors(
                        thumbColor = theme.primaryColor,
                        activeTrackColor = theme.primaryColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        15f to "Compact",
                        18f to "Medium",
                        22f to "Default",
                        26f to "XL (26sp)"
                    ).forEach { (sizeVal, label) ->
                        val isSelected = (settings.overlayFontSize.toInt() == sizeVal.toInt())
                        Button(
                            onClick = { viewModel.updateOverlayFontSize(sizeVal) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.06f),
                                contentColor = if (isSelected) overlayPrimaryFg else Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) overlayPrimaryFg else Color.White,
                                fontFamily = FontFamily.SansSerif,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. FONT WEIGHT SECTION
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Overlay Typography Weight",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 13.5.sp
                )
                Text(
                    text = "Heavier font weights dramatically improve text legibility over busy video scenes and bright feeds.",
                    fontSize = 10.5.sp,
                    color = Color.LightGray.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OverlayThemeConfig.FONT_WEIGHT_OPTIONS.forEach { (name, weight) ->
                        val isSelected = settings.overlayFontWeight.equals(name, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.05f))
                                .clickable { viewModel.updateOverlayFontWeight(name) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Aa",
                                    fontWeight = weight,
                                    fontFamily = fontFamily,
                                    fontSize = 13.sp,
                                    color = if (isSelected) overlayPrimaryFg else Color.White
                                )
                                Text(
                                    text = when(name) {
                                        "Normal" -> "Norm"
                                        "Medium" -> "Med"
                                        "SemiBold" -> "Semi"
                                        "Bold" -> "Bold"
                                        "ExtraBold" -> "Heavy"
                                        "Black" -> "Black"
                                        else -> name
                                    },
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) overlayPrimaryFg else Color.LightGray.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // OVERLAY TEXT ALIGNMENT & LINE LAYOUT SECTION
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "3. LINE CONTROLS & DISPLAY STYLES",
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    fontSize = 13.5.sp
                )
                Text(
                    text = "Configure alignment, density, synchronized word tracking, and display styles.",
                    fontSize = 10.5.sp,
                    color = Color.LightGray.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )

                // Alignment
                Text("Horizontal Alignment", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Left", "Center", "Right").forEach { alignOpt ->
                        val isSelected = settings.floatingAlignment.equals(alignOpt, ignoreCase = true)
                        OutlinedButton(
                            onClick = { viewModel.setFloatingAlignment(alignOpt) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Text(alignOpt, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, softWrap = false, fontFamily = FontFamily.SansSerif)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Line density
                Text("Line Density Mode", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "MultiLine" to "Multi-Line Scrolling",
                        "MonoLine" to "Mono-Line Compact"
                    ).forEach { (modeVal, label) ->
                        val isSelected = settings.floatingLineMode.equals(modeVal, ignoreCase = true)
                        OutlinedButton(
                            onClick = { viewModel.setFloatingLineMode(modeVal) },
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.SansSerif)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Display Styles
                Text("Lyrics Display Style", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Spotlight" to "Spotlight", "Karaoke" to "Karaoke", "Typewriter" to "Typewriter", "Classic" to "Classic").forEach { (styleVal, label) ->
                        val isSelected = settings.lyricsDisplayStyle.equals(styleVal, ignoreCase = true)
                        OutlinedButton(
                            onClick = { viewModel.setLyricsDisplayStyle(styleVal) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text(label, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.SansSerif)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Overlay Layout Style (Single / Traditional / Scroll)
                Text("Lyrics Layout Style", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Horizontal Single" to "Single",
                        "Vertical Traditional" to "Traditional",
                        "Vertical Scroll" to "Scroll"
                    ).forEach { (layoutOpt, label) ->
                        val isSelected = settings.lyricsLayout == layoutOpt
                        OutlinedButton(
                            onClick = { viewModel.updateLyricsLayout(layoutOpt) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) theme.primaryColor else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Overlay Font Style Picker
                Text("Overlay Font Style", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                val overlayFontsList = remember { LyricsFontSpecs.AVAILABLE_FONTS + "Dyslexic Friendly" }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    overlayFontsList.forEach { fName ->
                        val isSelected = settings.selectedFont == fName
                        val chipFont = LyricsFontSpecs.getFontFamily(fName)
                        val shortName = when (fName) {
                            "Outfit Geometric" -> "Outfit"
                            "Cinzel Classical" -> "Cinzel"
                            "Space Grotesk" -> "Space"
                            "Grand Serif" -> "Serif"
                            "Cyber Mono" -> "Mono"
                            "Signature Cursive" -> "Script"
                            "Default Sans" -> "Clean Sans"
                            "Dyslexic Friendly" -> "Lexend"
                            else -> fName
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) theme.primaryColor.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.04f))
                                .border(
                                    1.dp,
                                    if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.updateFont(fName) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Aa",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = chipFont,
                                    color = if (isSelected) theme.primaryColor else Color.White
                                )
                                Text(
                                    text = shortName,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) theme.primaryColor else Color.LightGray,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // ALL CAPS Lyrics toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("ALL CAPS Lyrics", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
                        Text("Renders synchronized overlay lyrics in UPPERCASE across all views.", fontSize = 9.5.sp, color = Color.LightGray.copy(alpha = 0.65f))
                    }
                    Switch(
                        checked = settings.isAllCapsLyrics,
                        onCheckedChange = { viewModel.updateAllCapsLyrics(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor),
                        modifier = Modifier.testTag("overlay_all_caps_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Word-by-Word sync toggle switch
                val isWordSync by viewModel.isWordByWordSync.collectAsStateWithLifecycle()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Word-by-Word Sync Tracking", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
                        Text("Crisp zero-blur progressive word fills. Automatically falls back to line sync if word timing is missing.", fontSize = 9.5.sp, color = Color.LightGray.copy(alpha = 0.65f))
                    }
                    Switch(
                        checked = isWordSync,
                        onCheckedChange = { viewModel.setWordByWordSync(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. COLOR PALETTE SECTION
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "High-Contrast Color Palettes",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 13.5.sp
                )
                Text(
                    text = "Select a color theme optimized for contrast and readability.",
                    fontSize = 10.5.sp,
                    color = Color.LightGray.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlayThemeConfig.COLOR_PALETTES.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { pal ->
                                val isSelected = settings.overlayColorPalette.equals(pal.id, ignoreCase = true)
                                val activeColorForPal = if (pal.id == "Dynamic Neon") theme.primaryColor else pal.activeColor
                                Card(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { viewModel.updateOverlayColorPalette(pal.id) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.04f)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 0.5.dp,
                                        color = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.1f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.linearGradient(
                                                        if (pal.id == "Dynamic Neon") listOf(theme.primaryColor, theme.secondaryColor) else pal.previewGradient
                                                    )
                                                )
                                                .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = activeColorForPal.contrastForeground(),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Column {
                                            Text(
                                                text = pal.displayName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = if (isSelected) activeColorForPal else Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (pal.id == "Solar Yellow") "Best for Video" else if (pal.id == "Diamond White") "Clean Contrast" else if (pal.id == "Dynamic Neon") "Song Artwork" else "Neon Glow",
                                                fontSize = 9.sp,
                                                color = Color.LightGray.copy(alpha = 0.6f)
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

        Spacer(modifier = Modifier.height(12.dp))

        // 4. BACKGROUND BACKING & BORDER STYLES
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Overlay Backing & Card Style",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 13.5.sp
                )
                Text(
                    text = "Control how the background container isolates floating lyrics from underlying apps.",
                    fontSize = 10.5.sp,
                    color = Color.LightGray.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayThemeConfig.BACKGROUND_STYLES.forEach { (styleName, desc) ->
                        val isSelected = settings.overlayBackgroundStyle.equals(styleName, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) theme.primaryColor.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.03f))
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.updateOverlayBackgroundStyle(styleName) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = styleName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isSelected) theme.primaryColor else Color.White
                                )
                                Text(
                                    text = desc,
                                    fontSize = 9.5.sp,
                                    color = Color.LightGray.copy(alpha = 0.7f)
                                )
                            }
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.updateOverlayBackgroundStyle(styleName) },
                                colors = RadioButtonDefaults.colors(selectedColor = theme.primaryColor)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // READABILITY SHADOW TOGGLE
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("High-Contrast Drop Shadow", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
                        Text("Adds deep outer drop shadow so white/light lyrics stand out against white backgrounds", fontSize = 9.5.sp, color = Color.LightGray.copy(alpha = 0.6f))
                    }
                    Switch(
                        checked = settings.overlayShowShadow,
                        onCheckedChange = { viewModel.updateOverlayShowShadow(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // OPACITY SLIDER
                Text(
                    text = "Window Transparency: ${(settings.overlayOpacity * 100).toInt()}%",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 12.sp
                )
                Slider(
                    value = settings.overlayOpacity.coerceIn(0.2f, 0.95f),
                    onValueChange = { viewModel.updateOverlayOpacity(it.coerceIn(0.2f, 0.95f)) },
                    valueRange = 0.2f..0.95f,
                    colors = SliderDefaults.colors(
                        thumbColor = theme.primaryColor,
                        activeTrackColor = theme.primaryColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier.testTag("opacity_slider")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. RESET TO RECOMMENDED DEFAULTS BUTTON
        OutlinedButton(
            onClick = {
                viewModel.resetOverlayToDefaults()
                Toast.makeText(context, "Overlay reset to default in-app font size (22sp).", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("overlay_reset_default_btn"),
            border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset to Default", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
        }

        Spacer(modifier = Modifier.height(20.dp))

        // =========================================================
        // MULTI-BACKGROUND READABILITY TESTING SANDBOX
        // =========================================================
        var testBackground by remember { mutableStateOf("Dark Video") }

        Text(
            text = "LIVE BACKGROUND READABILITY TESTER",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = theme.primaryColor
        )
        Text(
            text = "Switch background environments below to test and preview how your customized font size, weight, and palette look in real-world scenarios.",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.55f)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Background Selector Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Dark Video", "Bright App Feed", "Wallpaper", "OLED Pure").forEach { bgOption ->
                val isSelected = testBackground == bgOption
                Button(
                    onClick = { testBackground = bgOption },
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.07f),
                        contentColor = if (isSelected) overlayPrimaryFg else Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = bgOption,
                        fontSize = 9.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) overlayPrimaryFg else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Sandbox Preview Frame
        val (sandboxActiveColor, sandboxInactiveColor) = remember(settings.overlayColorPalette, theme.primaryColor) {
            OverlayThemeConfig.resolvePaletteColors(settings.overlayColorPalette, theme.primaryColor)
        }
        val sandboxFontWeight = remember(settings.overlayFontWeight) {
            OverlayThemeConfig.resolveFontWeight(settings.overlayFontWeight)
        }
        val sandboxShadow = if (settings.overlayShowShadow) OverlayThemeConfig.READABILITY_SHADOW else null

        val currentLine = remember(lyricsList, progress, title) {
            val index = lyricsList.indexOfLast { it.timeMs <= progress }
            lyricsList.getOrNull(index)?.text ?: LyricsLineFallback(title)
        }

        val previousLine = remember(lyricsList, progress) {
            val index = lyricsList.indexOfLast { it.timeMs <= progress }
            lyricsList.getOrNull(index - 1)?.text ?: "♪ Preparing synchronized lyric..."
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(16.dp))
                .drawBehind {
                    when (testBackground) {
                        "Dark Video" -> {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF141419), Color(0xFF0A0A0E), Color(0xFF1B1824))
                                )
                            )
                            // Draw simulated video play element
                            drawCircle(Color.White.copy(alpha = 0.08f), radius = 60f, center = center)
                        }
                        "Bright App Feed" -> {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color(0xFFF5F7FA), Color(0xFFE4E7EB), Color(0xFFDFE3E8))
                                )
                            )
                            // Draw simulated bright feed cards
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(40f, 30f),
                                size = androidx.compose.ui.geometry.Size(size.width - 80f, 50f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f)
                            )
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(40f, 90f),
                                size = androidx.compose.ui.geometry.Size(size.width - 80f, 70f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f)
                            )
                        }
                        "Wallpaper" -> {
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color(0xFFFF5E3A), Color(0xFFFF2A68), Color(0xFF7A00FF), Color(0xFF00FFC6))
                                )
                            )
                        }
                        else -> {
                            drawRect(Color(0xFF000000))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Overlay card inside simulator sandbox
            val sandboxCardBorder = when (settings.overlayBackgroundStyle) {
                "Deep Obsidian" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                "High Contrast Outline" -> BorderStroke(2.dp, sandboxActiveColor)
                "Minimal Edge" -> BorderStroke(0.5.dp, Color.White.copy(alpha = 0.1f))
                else -> BorderStroke(1.5.dp, Brush.linearGradient(listOf(sandboxActiveColor, sandboxActiveColor.copy(alpha = 0.4f), sandboxActiveColor.copy(alpha = 0.9f))))
            }

            val sandboxCardBg = when (settings.overlayBackgroundStyle) {
                "Deep Obsidian" -> Color(0xFF000000).copy(alpha = (settings.overlayOpacity + 0.15f).coerceAtMost(1f))
                "High Contrast Outline" -> Color(0xFF050505).copy(alpha = settings.overlayOpacity)
                "Minimal Edge" -> Color(0xFF000000).copy(alpha = (settings.overlayOpacity * 0.75f).coerceIn(0.1f, 1f))
                else -> Color(0xF207070B).copy(alpha = settings.overlayOpacity)
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(16.dp),
                border = sandboxCardBorder,
                colors = CardDefaults.cardColors(containerColor = sandboxCardBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header inside preview
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(sandboxActiveColor)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$title • $artist",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.8f),
                                maxLines = 1
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = sandboxActiveColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Inactive Previous Lyric Line
                    Text(
                        text = previousLine,
                        fontSize = (settings.overlayFontSize - 3).coerceAtLeast(9f).sp,
                        fontWeight = if (sandboxFontWeight == FontWeight.Black) FontWeight.SemiBold else FontWeight.Normal,
                        color = sandboxInactiveColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        style = TextStyle(shadow = sandboxShadow)
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    // Active Lyric Line with user configured weight, size, and color palette with smooth crossfade
                    AnimatedContent(
                        targetState = currentLine,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(400, easing = LinearOutSlowInEasing)) +
                             slideInVertically(animationSpec = tween(400, easing = LinearOutSlowInEasing)) { it / 5 })
                                .togetherWith(
                                    fadeOut(animationSpec = tween(280, easing = FastOutLinearInEasing)) +
                                    slideOutVertically(animationSpec = tween(280, easing = FastOutLinearInEasing)) { -it / 5 }
                                )
                        },
                        label = "sandbox_active_line_crossfade"
                    ) { lineText ->
                        Text(
                            text = lineText,
                            fontSize = settings.overlayFontSize.sp,
                            fontWeight = sandboxFontWeight,
                            fontFamily = fontFamily,
                            color = sandboxActiveColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(shadow = sandboxShadow),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun LyricsLineFallback(title: String): String {
    return "[AuraLyrics: playing $title]"
}

// ==========================================
// ALWAYS ON DISPLAY (AOD) TAB
// ==========================================

@Composable
fun AodTab(
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    onLaunchAod: () -> Unit
) {
    val context = LocalContext.current
    val autoTriggerEnabled by com.example.service.AodLockscreenManager.isAutoAodTriggerEnabled.collectAsState()
    val isDreaming by com.example.service.AodLockscreenManager.isDreamServiceActive.collectAsState()
    val isIgnoringBattery = remember(context) {
        com.example.service.AodLockscreenManager.isIgnoringBatteryOptimizations(context)
    }
    val deviceCapability by viewModel.deviceAodCapability.collectAsState()
    val isBatterySaverActive by viewModel.isBatterySaverActive.collectAsState()
    val ambientLux by viewModel.ambientLux.collectAsState()
    val resolvedBrightness = remember(settings.aodBrightnessMode, settings.aodManualBrightness, ambientLux, deviceCapability) {
        com.example.service.SystemAodSyncManager.resolveAodBrightness(context, settings)
    }

    var previewHour24 by remember { mutableStateOf(12) }
    var previewMinute by remember { mutableStateOf(0) }
    var previewSecond by remember { mutableStateOf(0) }
    var previewTime by remember { mutableStateOf("12:00") }
    var previewSeconds by remember { mutableStateOf("00") }
    var previewAmPm by remember { mutableStateOf("") }
    var previewDate by remember { mutableStateOf("") }
    LaunchedEffect(context) {
        val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        val is24Hour = try {
            android.text.format.DateFormat.is24HourFormat(context)
        } catch (_: Throwable) {
            true
        }
        val timeFmt = SimpleDateFormat(if (is24Hour) "HH:mm" else "hh:mm", Locale.getDefault())
        val secFmt = SimpleDateFormat("ss", Locale.getDefault())
        val amPmFmt = SimpleDateFormat("a", Locale.getDefault())
        while (true) {
            val cal = Calendar.getInstance()
            val now = cal.time
            previewHour24 = cal.get(Calendar.HOUR_OF_DAY)
            previewMinute = cal.get(Calendar.MINUTE)
            previewSecond = cal.get(Calendar.SECOND)
            previewTime = timeFmt.format(now)
            previewSeconds = secFmt.format(now)
            previewAmPm = if (is24Hour) "" else amPmFmt.format(now).uppercase(Locale.getDefault())
            previewDate = dateFormat.format(now).uppercase(Locale.getDefault())
            delay(1000)
        }
    }

    val aodLiveTitle by com.example.service.MediaStateHolder.currentTitle.collectAsState()
    val aodLiveArtist by com.example.service.MediaStateHolder.currentArtist.collectAsState()
    val aodLiveLyrics by com.example.service.MediaStateHolder.lyrics.collectAsState()
    val aodLiveProgress by com.example.service.MediaStateHolder.playbackProgress.collectAsState()
    val aodLiveDuration by com.example.service.MediaStateHolder.duration.collectAsState()
    val isPlaying by com.example.service.MediaStateHolder.isPlaying.collectAsState()
    val sourceApp by com.example.service.MediaStateHolder.sourceAppName.collectAsState()
    val aodPreviewAuraColors by com.example.service.MediaStateHolder.auraColors.collectAsState()

    val activeIdx = remember(aodLiveLyrics, aodLiveProgress) {
        val idx = aodLiveLyrics.indexOfLast { it.timeMs <= aodLiveProgress }
        if (idx >= 0) idx else 0
    }
    val prevLinePreview = aodLiveLyrics.getOrNull(activeIdx - 1)?.text ?: ""
    val activeLineObj = aodLiveLyrics.getOrNull(activeIdx)
    val activeLinePreview = remember(aodLiveLyrics, activeIdx, aodLiveTitle) {
        if (aodLiveLyrics.isNotEmpty() && activeIdx in aodLiveLyrics.indices) {
            aodLiveLyrics[activeIdx].text
        } else if (aodLiveTitle.isNotEmpty()) {
            "♪ $aodLiveTitle — $aodLiveArtist"
        } else {
            "Waiting for live music playback..."
        }
    }
    val activeTranslationPreview = activeLineObj?.translation.orEmpty()
    val activeMeaningPreview = activeLineObj?.meaning.orEmpty()
    val nextLinePreview = aodLiveLyrics.getOrNull(activeIdx + 1)?.text ?: ""
    val progressFrac = if (aodLiveDuration > 0) (aodLiveProgress.toFloat() / aodLiveDuration).coerceIn(0f, 1f) else 0.35f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "OLED ALWAYS-ON DISPLAY ENGINE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp,
                    color = theme.primaryColor,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "True AMOLED pitch-black lyrics display with burn-in pixel shifting and hardware DreamService & Lockscreen takeover.",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    lineHeight = 16.sp
                )
            }
            Box(
                modifier = Modifier
                    .wrapContentWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (autoTriggerEnabled) Color(0xFF4CAF50).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                    .border(1.dp, if (autoTriggerEnabled) Color(0xFF4CAF50).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isDreaming) "DREAM ACTIVE" else if (autoTriggerEnabled) "AOD ARMED" else "MANUAL",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (autoTriggerEnabled) Color(0xFF4CAF50) else Color.LightGray,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // ==========================================
        // OLED AOD LIVE PREVIEW
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "1. OLED AOD LIVE PREVIEW",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
                color = theme.primaryColor,
                fontFamily = FontFamily.SansSerif,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Surface(
                color = Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = "OLED PREVIEW",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.LightGray,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        // Large Interactive Live OLED AOD Preview Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 290.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black)
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            theme.primaryColor.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.1f),
                            theme.secondaryColor.copy(alpha = 0.4f)
                        )
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
                .clickable { onLaunchAod() },
            contentAlignment = Alignment.Center
        ) {
            com.example.ui.components.AmbientBackgroundEffect(
                effectName = settings.aodBackgroundEffect,
                primaryColor = theme.primaryColor,
                secondaryColor = theme.secondaryColor,
                isAodMode = true,
                modifier = Modifier.fillMaxSize(),
                isPlaying = isPlaying,
                auraColors = aodPreviewAuraColors
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(theme.primaryColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "OLED PIXEL-SHIFT • ${settings.aodStyle.uppercase()}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.5f),
                            letterSpacing = 1.sp
                        )
                    }
                    Text(
                        text = previewDate.ifEmpty { "WED, OCT 7" },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.primaryColor.copy(alpha = 0.75f),
                        letterSpacing = 1.sp
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AodClockDisplay(
                        aodStyle = settings.aodStyle,
                        theme = theme,
                        hour24 = previewHour24,
                        minute = previewMinute,
                        second = previewSecond,
                        formattedTime = previewTime,
                        formattedSeconds = previewSeconds,
                        amPmLabel = previewAmPm,
                        formattedDate = previewDate,
                        progressFraction = progressFrac,
                        isPlaying = isPlaying,
                        auraColors = aodPreviewAuraColors,
                        isCompactPreview = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val previewAlign = when (settings.aodLyricsAlignment.lowercase()) {
                        "left" -> TextAlign.Start
                        "right" -> TextAlign.End
                        else -> TextAlign.Center
                    }
                    val isPreviewMono = settings.aodLyricsLineMode.equals("MonoLine", ignoreCase = true)
                    Crossfade(
                        targetState = activeLinePreview,
                        animationSpec = tween(400, easing = FastOutSlowInEasing),
                        label = "aod_preview_crossfade"
                    ) { lineText ->
                        Column(
                            horizontalAlignment = when (previewAlign) {
                                TextAlign.Start -> Alignment.Start
                                TextAlign.End -> Alignment.End
                                else -> Alignment.CenterHorizontally
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val isCaps = settings.isAllCapsLyrics
                            if (!isPreviewMono && prevLinePreview.isNotBlank()) {
                                Text(
                                    text = if (isCaps) prevLinePreview.uppercase(java.util.Locale.getDefault()) else prevLinePreview,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.28f),
                                    textAlign = previewAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                text = if (isCaps) lineText.uppercase(java.util.Locale.getDefault()) else lineText,
                                fontSize = (if (isPreviewMono) 17f else 15f).sp,
                                color = theme.primaryColor,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = previewAlign,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            )
                            if (settings.showTranslationInAod && activeTranslationPreview.isNotBlank()) {
                                val formattedTrans = if (isCaps) activeTranslationPreview.uppercase(java.util.Locale.getDefault()) else activeTranslationPreview
                                Text(
                                    text = formattedTrans,
                                    fontSize = 11.sp,
                                    fontStyle = FontStyle.Italic,
                                    color = theme.secondaryColor.copy(alpha = 0.85f),
                                    textAlign = previewAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                )
                            }
                            if (settings.showMeaningInAod && activeMeaningPreview.isNotBlank()) {
                                val formattedMeaning = if (isCaps) activeMeaningPreview.uppercase(java.util.Locale.getDefault()) else activeMeaningPreview
                                Text(
                                    text = formattedMeaning,
                                    fontSize = 10.5.sp,
                                    color = theme.primaryColor.copy(alpha = 0.8f),
                                    textAlign = previewAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                )
                            }
                            if (!isPreviewMono && nextLinePreview.isNotBlank()) {
                                Text(
                                    text = if (isCaps) nextLinePreview.uppercase(java.util.Locale.getDefault()) else nextLinePreview,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.38f),
                                    textAlign = previewAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            val aodArtBitmap by com.example.service.MediaStateHolder.albumArtBitmap.collectAsState()
                            val aodArtUrl by com.example.service.MediaStateHolder.albumArtUrl.collectAsState()
                            val safeAodArtBmp = aodArtBitmap.toSafeImageBitmap()
                            if (safeAodArtBmp != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = safeAodArtBmp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else if (aodArtUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = aodArtUrl,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = theme.primaryColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (aodLiveTitle.isNotEmpty()) "$aodLiveTitle • $aodLiveArtist" else "Tap card to launch full-screen AOD",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (sourceApp.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = sourceApp.uppercase(),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = theme.primaryColor.copy(alpha = 0.85f),
                                fontFamily = FontFamily.SansSerif,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .background(theme.primaryColor.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.White.copy(alpha = 0.1f), CircleShape)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFrac)
                                .fillMaxHeight()
                                .background(theme.primaryColor, CircleShape)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val aodPrimaryFg = theme.primaryColor.contrastForeground()
        Button(
            onClick = onLaunchAod,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("launch_aod_button"),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.primaryColor,
                contentColor = aodPrimaryFg
            )
        ) {
            Icon(Icons.Default.LockClock, contentDescription = null, tint = aodPrimaryFg)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Launch True OLED Full-Screen AOD Now", color = aodPrimaryFg, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Spacer(modifier = Modifier.height(28.dp))

        // ==========================================
        // LOCKSCREEN & SCREENSAVER ENGINE
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.LockClock, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "2. LOCKSCREEN & SCREENSAVER ENGINE",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = Color(0xFFFFD700).copy(alpha = 0.18f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.6f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = "SYSTEM SYNC",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Hardware DreamService takeover, automatic lockscreen OLED replacement on screen off, zero-battery ambient background particle engines, and true pitch-black burn-in protection.",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
            lineHeight = 15.sp
        )
        Spacer(modifier = Modifier.height(14.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.04f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.2f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Toggle 1: Auto Lockscreen Takeover when screen turns off during playback
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ScreenLockPortrait, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Auto-Launch on Screen Off / Lock", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Automatically displays the OLED Lyrics AOD over your lockscreen wallpaper whenever the screen turns off while music is playing.",
                            color = Color.LightGray.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Switch(
                        checked = autoTriggerEnabled,
                        onCheckedChange = {
                            com.example.service.AodLockscreenManager.setAutoAodTriggerEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // Option 2: System Screensaver / Ambient DreamService Integration
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bedtime, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("System Screensaver (DreamService)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Set 'AuraLyrics OLED AOD' as your device's built-in Android Screensaver to replace default ambient wallpapers during dock/standby.",
                            color = Color.LightGray.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Button(
                        onClick = { com.example.service.AodLockscreenManager.openSystemDreamSettings(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor.copy(alpha = 0.18f)),
                        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Configure", color = theme.primaryColor, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // Option 3: System AOD / Lockscreen Display Settings + Battery Unrestricted
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { com.example.service.AodLockscreenManager.openSystemLockscreenAodSettings(context) },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.DisplaySettings, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Device AOD Settings", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = { com.example.service.AodLockscreenManager.requestIgnoreBatteryOptimizations(context) },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isIgnoringBattery) Color(0xFF4CAF50).copy(alpha = 0.4f) else theme.primaryColor.copy(alpha = 0.5f)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            if (isIgnoringBattery) Icons.Default.BatteryChargingFull else Icons.Default.BatteryAlert,
                            contentDescription = null,
                            tint = if (isIgnoringBattery) Color(0xFF4CAF50) else theme.primaryColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isIgnoringBattery) "Wake Lock Active" else "Allow Wake Lock",
                            color = if (isIgnoringBattery) Color(0xFF4CAF50) else theme.primaryColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ==========================================
        // SYSTEM AOD BRIGHTNESS & HARDWARE CONFIGURATION
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.BrightnessAuto,
                    contentDescription = null,
                    tint = theme.primaryColor,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SYSTEM AOD BRIGHTNESS & HARDWARE SYNC",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = theme.primaryColor,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = theme.primaryColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.4f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = if (deviceCapability.isHardwareSupported) "HARDWARE SYNCED" else "IN-APP ENGINE",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black,
                    color = theme.primaryColor,
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Keeps AOD brightness in sync with device ambient display levels, automatically respects Battery Saver and System AOD state, or provides independent in-app controls if AOD is unavailable on this device.",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.65f),
            lineHeight = 15.sp
        )
        Spacer(modifier = Modifier.height(14.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.04f)),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.25f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Live Hardware Status Diagnostic Pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (deviceCapability.isHardwareSupported) Icons.Default.CheckCircle else Icons.Default.Info,
                                contentDescription = null,
                                tint = if (deviceCapability.isHardwareSupported) Color(0xFF4CAF50) else theme.primaryColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (deviceCapability.isHardwareSupported) "Device AOD: Detected" else "Device AOD: Not Available",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = deviceCapability.hardwareInfo,
                            color = Color.LightGray.copy(alpha = 0.7f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .wrapContentWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isBatterySaverActive) Color(0xFFFF5252).copy(alpha = 0.2f)
                                else if (deviceCapability.isHardwareSupported && !deviceCapability.isSystemAodEnabled) Color(0xFFFFAB00).copy(alpha = 0.2f)
                                else Color(0xFF4CAF50).copy(alpha = 0.2f)
                            )
                            .border(
                                1.dp,
                                if (isBatterySaverActive) Color(0xFFFF5252).copy(alpha = 0.6f)
                                else if (deviceCapability.isHardwareSupported && !deviceCapability.isSystemAodEnabled) Color(0xFFFFAB00).copy(alpha = 0.6f)
                                else Color(0xFF4CAF50).copy(alpha = 0.6f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isBatterySaverActive) "BATTERY SAVER ON"
                                   else if (deviceCapability.isHardwareSupported && !deviceCapability.isSystemAodEnabled) "AOD DISABLED IN OS"
                                   else if (deviceCapability.isHardwareSupported) "SYSTEM AOD ON"
                                   else "IN-APP ENGINE",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isBatterySaverActive) Color(0xFFFF5252)
                                    else if (deviceCapability.isHardwareSupported && !deviceCapability.isSystemAodEnabled) Color(0xFFFFAB00)
                                    else Color(0xFF4CAF50),
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // 1. AOD Brightness Synchronization Mode
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("AOD BRIGHTNESS MODE", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp, letterSpacing = 1.sp)
                        Text(
                            text = "Level: ${(resolvedBrightness * 100).roundToInt()}%",
                            color = theme.primaryColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "Choose how Lyrics AOD calculates screen brightness when active on the lockscreen or screensaver.",
                        color = Color.LightGray.copy(alpha = 0.6f),
                        fontSize = 10.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "System Sync" to "Device AOD Sync",
                            "Manual" to "In-App Slider",
                            "Auto Ambient" to "Auto Ambient"
                        ).forEach { (modeKey, modeLabel) ->
                            val isSelected = settings.aodBrightnessMode.equals(modeKey, ignoreCase = true)
                            OutlinedButton(
                                onClick = { viewModel.updateAodBrightnessMode(modeKey) },
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.03f)
                                ),
                                border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = modeLabel,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal,
                                    color = if (isSelected) theme.primaryColor else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // If System Sync Mode Active
                if (settings.aodBrightnessMode.equals("System Sync", ignoreCase = true)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.primaryColor.copy(alpha = 0.08f))
                            .border(1.dp, theme.primaryColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Sync, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Device AOD Brightness Synced (${(resolvedBrightness * 100).roundToInt()}%)",
                                    color = theme.primaryColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (deviceCapability.isHardwareSupported) {
                                    "Brightness dynamically tracks Android OS ambient display settings and device screen brightness baseline to protect OLED panels and prevent eye strain."
                                } else {
                                    "Native AOD hardware not detected on this device. Adaptive fallback brightness is active (${(settings.aodManualBrightness * 100).roundToInt()}%). You can switch to In-App Slider anytime."
                                },
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }

                // If Manual / In-App Mode (or if device lacks hardware AOD)
                if (settings.aodBrightnessMode.equals("Manual", ignoreCase = true) || !deviceCapability.isHardwareSupported) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IN-APP AOD BRIGHTNESS OVERRIDE",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "${(settings.aodManualBrightness * 100).roundToInt()}%",
                                color = theme.primaryColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }

                        Slider(
                            value = settings.aodManualBrightness.coerceIn(0.01f, 1.0f),
                            onValueChange = { viewModel.updateAodManualBrightness(it.coerceIn(0.01f, 1.0f)) },
                            valueRange = 0.01f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = theme.primaryColor,
                                activeTrackColor = theme.primaryColor,
                                inactiveTrackColor = Color.White.copy(alpha = 0.12f)
                            )
                        )

                        // Quick Presets
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                0.02f to "2%",
                                0.10f to "10%",
                                0.25f to "25%",
                                0.60f to "60%",
                                1.0f to "Max"
                            ).forEach { (presetVal, presetLabel) ->
                                val isSelected = kotlin.math.abs(settings.aodManualBrightness - presetVal) < 0.03f
                                OutlinedButton(
                                    onClick = {
                                        viewModel.updateAodManualBrightness(presetVal)
                                        viewModel.updateAodBrightnessMode("Manual")
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.04f)
                                    ),
                                    border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.1f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = presetLabel,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSelected) aodPrimaryFg else Color.White,
                                        fontFamily = FontFamily.SansSerif,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // If Auto Ambient Mode
                if (settings.aodBrightnessMode.equals("Auto Ambient", ignoreCase = true)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.primaryColor.copy(alpha = 0.08f))
                            .border(1.dp, theme.primaryColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WbSunny, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Ambient Light Sensor Active (${ambientLux.roundToInt()} Lux)",
                                    color = theme.primaryColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "AOD automatically dials brightness down to ultra-dim 2% in complete darkness, and gently brightens when ambient lighting is detected in the room.",
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // 2. Policy: Obey Android Battery Saver
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatterySaver, contentDescription = null, tint = if (isBatterySaverActive) Color(0xFFFF5252) else theme.primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Respect Android Battery Saver", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Automatically disables Lyrics AOD when Android Battery Saver is ON (matching native system AOD behavior to preserve power).",
                            color = Color.LightGray.copy(alpha = 0.65f),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Switch(
                        checked = settings.aodRespectBatterySaver,
                        onCheckedChange = { viewModel.updateAodRespectBatterySaver(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // 3. Policy: Sync with System AOD State
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SettingsSystemDaydream, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync with System AOD State", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "If Always-On Display is disabled in Android device settings, respect it and pause Lyrics AOD accordingly.",
                            color = Color.LightGray.copy(alpha = 0.65f),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Switch(
                        checked = settings.aodRespectSystemAod,
                        onCheckedChange = { viewModel.updateAodRespectSystemAod(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // 4. Policy: Standalone In-App AOD when device lacks native AOD
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("In-App AOD if Device Unsupported", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Provides full-screen pitch-black lyrics AOD even on LCD screens or phones where Android does not include native AOD hardware.",
                            color = Color.LightGray.copy(alpha = 0.65f),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Switch(
                        checked = settings.aodForceWhenNoSystemAod,
                        onCheckedChange = { viewModel.updateAodForceWhenNoSystemAod(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                // Open System AOD / Lockscreen button
                Button(
                    onClick = { com.example.service.SystemAodSyncManager.openDeviceAodSettings(context) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Launch, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Android Device AOD & Lockscreen Settings", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ==========================================
        // BASIC AOD ENGINE: CLOCK & HUD THEMES
        // ==========================================
        Text("SELECT ALWAYS-ON DISPLAY CLOCK & HUD THEME", fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 12.sp, letterSpacing = 1.sp)
        Spacer(modifier = Modifier.height(10.dp))

        val styles = AodClockStyleRegistry.SUPPORTED_STYLES
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            styles.forEach { style ->
                val isSelected = settings.aodStyle == style
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                        .background(if (isSelected) theme.primaryColor.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.03f))
                        .clickable { viewModel.updateAodStyle(style) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = { viewModel.updateAodStyle(style) },
                        colors = RadioButtonDefaults.colors(selectedColor = theme.primaryColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(style, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = when (style) {
                                "Pixel Minimal" -> "Ultra-clean oversized OLED clock, date & battery pill, and multi-line glowing lyrics"
                                "Glowing Ring" -> "Radial neon progress ring around time with live waveform & synchronized lyrics"
                                "Typographic Stack" -> "Minimalist stacked vertical numerals HH over MM with soft ambient date pill"
                                "Cyber Deck" -> "Futuristic cybernetic HUD clock with brackets [ HH:MM ], blinking second dot, and live telemetry ticks"
                                "Celestial Orbit" -> "Dual celestial orbital rings with orbiting sun/moon nodes enclosing digital time"
                                "Neon Horizon" -> "Dual-tone glowing numerals resting over an ambient horizontal neon spectrum beam"
                                "Analog Time" -> "Precision minimal watch face with sweeping hands and album-tinted lyrics below"
                                else -> "Synthwave horizon glow with thin cybernetic typography and animated equalizer"
                            },
                            color = Color.LightGray.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // BASIC AOD ENGINE: LYRICS ALIGNMENT & LAYOUT
        // ==========================================
        Text("AOD LYRICS TEXT ALIGNMENT", fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 12.sp, letterSpacing = 1.sp)
        Text("Customize the horizontal text alignment of synchronized lyrics in Always-On Display.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Left", "Center", "Right").forEach { alignOpt ->
                val isSelected = settings.aodLyricsAlignment.equals(alignOpt, ignoreCase = true)
                OutlinedButton(
                    onClick = { viewModel.setAodLyricsAlignment(alignOpt) },
                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f)
                    ),
                    border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(alignOpt, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // AOD Lyrics Line Layout (Mono-Line vs Multi-Line)
        Text("AOD LYRICS LINE LAYOUT", fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 12.sp, letterSpacing = 1.sp)
        Text("Choose between a single focused active line for maximum OLED battery savings or rich multi-line context.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "MonoLine" to "Mono-Line (Pure OLED)",
                "MultiLine" to "Multi-Line (Context)"
            ).forEach { (modeVal, label) ->
                val isSelected = settings.aodLyricsLineMode.equals(modeVal, ignoreCase = true)
                OutlinedButton(
                    onClick = { viewModel.setAodLyricsLineMode(modeVal) },
                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f)
                    ),
                    border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(label, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        // ==========================================
        // AMBIENT PARTICLES & BURN-IN PROTECTION
        // ==========================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "AMBIENT PARTICLES & BURN-IN ENGINE",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = Color(0xFFFFD700).copy(alpha = 0.18f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.6f)),
                modifier = Modifier.wrapContentWidth()
            ) {
                Text(
                    text = "HARDWARE SAFE",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFD700),
                    fontFamily = FontFamily.SansSerif,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Subtle, slow-moving ambient particles on pitch-black background with zero battery drain, paired with periodic pixel shift protection.",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
            lineHeight = 15.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Background visualizer preset selector chips (Compose Canvas with state-based animation controllers)
        val aodPresets = listOf(
            listOf("Comets" to "Comets", "Bubbles" to "Bubbles", "Showers" to "Showers", "Pulse" to "Pulse"),
            listOf("Wave" to "Wave", "Particles" to "Particles", "Embers" to "Embers", "None" to "OLED Black")
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            aodPresets.forEach { rowList ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowList.forEach { (effectVal, label) ->
                        val isSelected = settings.aodBackgroundEffect.equals(effectVal, ignoreCase = true)
                        OutlinedButton(
                            onClick = { viewModel.setAodBackgroundEffect(effectVal) },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) theme.primaryColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.03f)
                            ),
                            border = BorderStroke(1.dp, if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.10f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(label, color = if (isSelected) theme.primaryColor else Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // AOD LYRICS TRANSLATION & CONTEXT OPTIONS
        Text(
            text = "AOD LYRICS TRANSLATION & CONTEXT OPTIONS",
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = 12.5.sp,
            letterSpacing = 1.sp
        )
        Text(
            text = "Control whether translated lyrics and song context/meaning appear on the Always-On Display screen.",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.6f),
            lineHeight = 15.sp
        )
        Spacer(modifier = Modifier.height(10.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Translate, contentDescription = null, tint = theme.secondaryColor, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Show Lyric Translations in AOD", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Renders line translation under active lyrics on OLED AOD screen", color = Color.Gray, fontSize = 10.sp)
                        }
                    }
                    Switch(
                        checked = settings.showTranslationInAod,
                        onCheckedChange = { viewModel.toggleTranslationInAod() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.secondaryColor,
                            checkedTrackColor = theme.secondaryColor.copy(alpha = 0.35f)
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Show Context & Meaning in AOD", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Renders poetic meaning & song nuance below active AOD lyrics", color = Color.Gray, fontSize = 10.sp)
                        }
                    }
                    Switch(
                        checked = settings.showMeaningInAod,
                        onCheckedChange = { viewModel.toggleMeaningInAod() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.primaryColor,
                            checkedTrackColor = theme.primaryColor.copy(alpha = 0.35f)
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // OLED Hardware Burn-In Pixel Shift Protection Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF4CAF50).copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "OLED Burn-In Pixel Shifting",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF4CAF50).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "ACTIVE",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF4CAF50),
                                fontFamily = FontFamily.SansSerif,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Periodically displaces the clock, date, progress bar, and active lyric positions by 2–4 pixels every 60 seconds to guarantee zero AMOLED pixel burn-in.",
                        fontSize = 10.sp,
                        color = Color.LightGray.copy(alpha = 0.7f),
                        lineHeight = 13.sp
                    )
                }
            }
        }
    }
}

// ==========================================
// SETTINGS TAB (Permissions & Cache)
// ==========================================

@Composable
fun SettingsTab(
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    isPremiumActive: Boolean,
    premiumTimeLeft: Long,
    hasNotificationAccess: Boolean = true,
    hasOverlayPermission: Boolean = true,
    hasMicPermission: Boolean = true,
    onRequestNotificationDirectly: () -> Unit = {},
    onRequestOverlayDirectly: () -> Unit = {},
    onRequestMicDirectly: () -> Unit = {},
    onRequireUnlock: (String) -> Unit
) {
    val context = LocalContext.current
    val offsetState by com.example.service.MediaStateHolder.lyricsOffset.collectAsState()

    val isNotificationAccessGranted = hasNotificationAccess
    val isOverlayGranted = hasOverlayPermission
    val settingsPrimaryFg = theme.primaryColor.contrastForeground()
    val settingsSecondaryFg = theme.secondaryColor.contrastForeground()

    val isAsianEndpointsEnabled by viewModel.isPublicAsianEndpointsEnabled.collectAsStateWithLifecycle()
    val isCommunityResolversEnabled by viewModel.isCommunityResolversEnabled.collectAsStateWithLifecycle()
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }

    if (showPrivacyPolicyDialog) {
        com.example.ui.components.PrivacyPolicyDialog(
            theme = theme,
            onDismiss = { showPrivacyPolicyDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text(
            text = "SYSTEM CONTROLS",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = theme.primaryColor
        )
        Text(
            text = "Manage live media listener access, floating overlay permissions, lyrics synchronization latency, and local database cache.",
            fontSize = 12.5.sp,
            color = Color.White.copy(alpha = 0.6f),
            lineHeight = 16.sp
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 1. OS PERMISSIONS HUB
        Text("CRITICAL PERMISSIONS", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Permission 1: Notification Listener for MediaSession
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isNotificationAccessGranted) Color(0xFF4CAF50).copy(alpha = 0.15f) else Color(0xFFFFB300).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isNotificationAccessGranted) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (isNotificationAccessGranted) Color(0xFF4CAF50) else Color(0xFFFFB300),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Music Listener Access", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isNotificationAccessGranted) Color(0xFF4CAF50).copy(alpha = 0.2f) else Color(0xFFFFB300).copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isNotificationAccessGranted) "ACTIVE" else "PERMISSION NEEDED",
                                    color = if (isNotificationAccessGranted) Color(0xFF4CAF50) else Color(0xFFFFB300),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "Reads live track titles and playback progress from your active media player notifications.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            lineHeight = 14.sp
                        )
                    }
                }

                if (!isNotificationAccessGranted) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onRequestNotificationDirectly() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB300), contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Grant Notification Access in Settings", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Spacer(modifier = Modifier.height(14.dp))

                // Permission 2: Display Over Other Apps
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isOverlayGranted) Color(0xFF4CAF50).copy(alpha = 0.15f) else Color(0xFFFFB300).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isOverlayGranted) Icons.Default.Layers else Icons.Default.LayersClear,
                            contentDescription = null,
                            tint = if (isOverlayGranted) Color(0xFF4CAF50) else Color(0xFFFFB300),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Floating Overlay Permission", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isOverlayGranted) Color(0xFF4CAF50).copy(alpha = 0.2f) else Color(0xFFFFB300).copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isOverlayGranted) "GRANTED" else "NEEDED",
                                    color = if (isOverlayGranted) Color(0xFF4CAF50) else Color(0xFFFFB300),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "Required for the floating lyrics window that stays visible while using other apps.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            lineHeight = 14.sp
                        )
                    }
                }

                if (!isOverlayGranted) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onRequestOverlayDirectly() },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = settingsPrimaryFg),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, tint = settingsPrimaryFg, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Authorize Floating Overlay", color = settingsPrimaryFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Spacer(modifier = Modifier.height(14.dp))

                // Permission 3: Microphone Ambient Audio Recognition
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (hasMicPermission) Color(0xFF4CAF50).copy(alpha = 0.15f) else Color(0xFFFFB300).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = if (hasMicPermission) Color(0xFF4CAF50) else Color(0xFFFFB300),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Microphone Audio Listening", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (hasMicPermission) Color(0xFF4CAF50).copy(alpha = 0.2f) else Color(0xFFFFB300).copy(alpha = 0.2f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (hasMicPermission) "GRANTED" else "NEEDED",
                                    color = if (hasMicPermission) Color(0xFF4CAF50) else Color(0xFFFFB300),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "Detects songs playing nearby or through speakers using real-time spectral fingerprinting.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            lineHeight = 14.sp
                        )
                    }
                }

                if (!hasMicPermission) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onRequestMicDirectly() },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.secondaryColor, contentColor = settingsSecondaryFg),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = settingsSecondaryFg, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Grant Microphone Permission", color = settingsSecondaryFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 2. AUDIO SYNC LATENCY TUNING
        Text("AUDIO SYNC CALIBRATION", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Text("Calibrate synchronization delay to perfectly match your Bluetooth headphones or speaker latency.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val offsetSeconds = offsetState / 1000f
                val offsetDisplay = if (offsetState == 0L) "0.0s (Exact Sync)" else String.format("%+.2fs", offsetSeconds)

                Text(
                    text = "Current Calibration: $offsetDisplay",
                    color = if (offsetState != 0L) theme.primaryColor else Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { com.example.service.MediaStateHolder.adjustLyricsOffset(-500L) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text("-0.5s", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { com.example.service.MediaStateHolder.adjustLyricsOffset(-100L) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text("-0.1s", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { com.example.service.MediaStateHolder.resetLyricsOffset() },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor.copy(alpha = 0.2f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text("Reset", color = theme.primaryColor, fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { com.example.service.MediaStateHolder.adjustLyricsOffset(100L) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text("+0.1s", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { com.example.service.MediaStateHolder.adjustLyricsOffset(500L) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text("+0.5s", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.SansSerif, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 3. TACTILE & DISPLAY ENHANCEMENTS (Global System Behavior)
        Text("DISPLAY & TACTILE ENHANCEMENTS", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Text("Configure screen wake behavior, line haptics, and global text casing. Visit Aesthetics, Overlay, and AOD tabs for visual customization.", fontSize = 11.sp, color = Color.Gray)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Keep Screen Awake on Lyrics Page", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text(
                            "Prevents the screen from dimming while viewing lyrics. Automatically bypassed if AOD auto-launch is enabled.",
                            fontSize = 11.sp,
                            color = Color.Gray,
                            lineHeight = 14.sp
                        )
                    }

                    Switch(
                        checked = settings.keepScreenAwakeOnLyrics,
                        onCheckedChange = { viewModel.toggleKeepScreenAwakeOnLyrics(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor),
                        modifier = Modifier.testTag("keep_screen_awake_switch")
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.05f), modifier = Modifier.padding(horizontal = 16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Haptic Line Transition Engine", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text("Provides a subtle, gentle physical vibration pulse whenever the synchronized lyric line advances.", fontSize = 11.sp, color = Color.Gray, lineHeight = 14.sp)
                    }

                    Switch(
                        checked = settings.isHapticEngineEnabled,
                        onCheckedChange = { viewModel.toggleHapticEngine(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = theme.primaryColor)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.05f), modifier = Modifier.padding(horizontal = 16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("ALL CAPS Lyrics Display", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text("Renders synchronized lyrics in UPPERCASE across stage, floating overlay, and AOD.", fontSize = 11.sp, color = Color.Gray, lineHeight = 14.sp)
                    }
                    Switch(
                        checked = settings.isAllCapsLyrics,
                        onCheckedChange = { viewModel.updateAllCapsLyrics(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.primaryColor,
                            checkedTrackColor = theme.primaryColor.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.testTag("all_caps_switch_settings")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 4. LYRICS CATALOG PREFERENCES (NO PROVIDER OR PIPELINE DISCLOSURES)
        Text("LYRICS CATALOG PREFERENCES", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Text(
            "Customize optional lyrics catalog matching preferences on your device.",
            fontSize = 11.sp,
            color = Color.Gray
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth().testTag("lyrics_providers_card"),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Opt-in Toggle 1: Multilingual & Romanized Lyrics
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Translate, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Multilingual & Romanized Lyrics", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text(
                            text = "Enables romanized phonetics and multi-language lyric support across international tracks.",
                            fontSize = 11.sp,
                            color = Color.LightGray.copy(alpha = 0.7f)
                        )
                    }

                    Switch(
                        checked = isAsianEndpointsEnabled,
                        onCheckedChange = { viewModel.togglePublicAsianEndpoints(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFFFD54F)),
                        modifier = Modifier.testTag("toggle_asian_endpoints_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                Spacer(modifier = Modifier.height(10.dp))

                // Opt-in Toggle 2: Extended Lyrics Catalog
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = Color(0xFFBA68C8), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Extended Lyrics Catalog", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text(
                            text = "Expands matching coverage for rare, remix, and independent songs.",
                            fontSize = 11.sp,
                            color = Color.LightGray.copy(alpha = 0.7f)
                        )
                    }

                    Switch(
                        checked = isCommunityResolversEnabled,
                        onCheckedChange = { viewModel.toggleCommunityResolvers(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFBA68C8)),
                        modifier = Modifier.testTag("toggle_community_resolvers_switch")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 5. LOCAL STORAGE & 7-DAY RETENTION POLICY
        Text("LOCAL STORAGE & CACHE RETENTION", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.HourglassTop, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("7-Day Short Retention Policy", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Lyrics are cached in an on-device local database for instant offline playback. Cached tracks older than 7 days are automatically pruned from your device storage.",
                    fontSize = 11.5.sp,
                    color = Color.LightGray.copy(alpha = 0.85f),
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        viewModel.clearCachedHistory()
                        Toast.makeText(context, "Cached lyrics database cleared successfully!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252).copy(alpha = 0.15f)),
                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("clear_cache_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Cached Lyrics Database Now", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 6. PRIVACY POLICY & PERMISSION DISCLOSURES
        Text("DATA PRIVACY & PERMISSION DISCLOSURES", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, letterSpacing = 1.sp)
        Text(
            "Review our data minimization guarantees, compliance disclosures, and permission justifications.",
            fontSize = 11.sp,
            color = Color.Gray
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.25f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(theme.primaryColor.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("Privacy & Permission Disclosures", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                        Text("Zero Personal Tracking • On-Device Media Sync", fontSize = 10.5.sp, color = theme.primaryColor)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "• Notification Access is used strictly on-device to read media session playback titles from active music players. Personal messages and private notifications are never read.\n• Display Over Other Apps is used solely for the floating lyrics bubble.\n• Only the currently playing song title, artist name, and duration are used to synchronize lyrics.",
                    fontSize = 11.sp,
                    color = Color.LightGray.copy(alpha = 0.85f),
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = { showPrivacyPolicyDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).testTag("view_privacy_policy_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = settingsPrimaryFg),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = settingsPrimaryFg, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("View Full Privacy Policy & Legal Disclosures", color = settingsPrimaryFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 7. ABOUT & LEGAL
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("AuraLyrics v1.0.0", color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(2.dp))
                Text("Live Lyrics Sync • Floating Overlay • OLED AOD", color = Color.Gray, fontSize = 10.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Privacy & Legal Inquiries: hdb4249@gmail.com", color = Color.Gray.copy(alpha = 0.7f), fontSize = 9.5.sp)
            }
        }
    }
}

// ==========================================
// IMMERSIVE FULLSCREEN AND OVERLAY SCREENS
// ==========================================

@Composable
fun FullscreenSaverScreen(
    theme: VisualThemePreset,
    saverType: String,
    title: String,
    artist: String,
    progress: Long,
    duration: Long,
    lyricsList: List<TimedLine>,
    fontFamily: FontFamily,
    lyricsFontSize: Float,
    lyricsFontWeight: String = "Bold",
    lyricsLayout: String,
    isPlaying: Boolean,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    isHapticEnabled: Boolean = false,
    displayStyle: String = "Simple",
    isAllCaps: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.backgroundColor)
    ) {
        // Render saver visual
        CanvasScreensaver(
            saverType = saverType,
            theme = theme,
            isDimmedAod = false,
            modifier = Modifier.fillMaxSize(),
            isPlaying = isPlaying
        )

        // Close full screen
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .padding(24.dp)
                .size(44.dp)
                .align(Alignment.TopEnd)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
        ) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
        }

        // Concentrated elegant central lyric rendering block
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Track badge header info
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 16.dp)) {
                Text(
                    text = title.uppercase(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.primaryColor,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = artist,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Sync scrolling block
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (lyricsList.isEmpty()) {
                    Text("[No active lyrics playing]", color = Color.White.copy(alpha = 0.4f))
                } else {
                    ScrollingLyricsList(
                        lyricsList = lyricsList,
                        progress = progress,
                        theme = theme,
                        fontFamily = fontFamily,
                        lyricsLayout = lyricsLayout,
                        fontSize = lyricsFontSize + 2, // slightly larger in full immersive mode
                        fontWeight = OverlayThemeConfig.resolveFontWeight(lyricsFontWeight),
                        isHapticEnabled = isHapticEnabled,
                        displayStyle = displayStyle,
                        isAllCaps = isAllCaps
                    )
                }
            }

            // Simple media command HUD bar at bottom
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = theme.primaryColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "${formatTime(progress)} / ${formatTime(duration)}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun FullscreenAodScreen(
    theme: VisualThemePreset,
    aodStyle: String,
    title: String,
    artist: String,
    progress: Long,
    duration: Long,
    lyricsList: List<TimedLine>,
    fontFamily: FontFamily,
    lyricsFontSize: Float,
    onClose: () -> Unit,
    lyricsFontWeight: String = "Bold",
    displayStyle: String = "Spotlight",
    alignment: String = "Center",
    lineMode: String = "MonoLine",
    backgroundEffect: String = "Bubbles",
    brightnessFloat: Float = 0.15f,
    brightnessMode: String = "System Sync",
    isAllCaps: Boolean = false,
    showTranslationInAod: Boolean = true,
    showMeaningInAod: Boolean = false
) {
    val context = LocalContext.current
    val isBatterySaverOn by com.example.service.SystemAodSyncManager.batterySaverActiveFlow.collectAsState()
    var clockHour24 by remember { mutableStateOf(12) }
    var clockMinute by remember { mutableStateOf(0) }
    var clockSecond by remember { mutableStateOf(0) }
    var currentTime by remember { mutableStateOf("12:00") }
    var currentSeconds by remember { mutableStateOf("00") }
    var amPmLabel by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }
    var pixelShiftOffset by remember { mutableStateOf(androidx.compose.ui.unit.IntOffset(0, 0)) }

    val batteryPct = remember(context) {
        try {
            val bm = context.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
            bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 } ?: 100
        } catch (_: Exception) {
            100
        }
    }

    val isPlaying by com.example.service.MediaStateHolder.isPlaying.collectAsState()
    val sourceApp by com.example.service.MediaStateHolder.sourceAppName.collectAsState()
    val albumBitmap by com.example.service.MediaStateHolder.albumArtBitmap.collectAsState()
    val albumUrl by com.example.service.MediaStateHolder.albumArtUrl.collectAsState()
    val auraColors by com.example.service.MediaStateHolder.auraColors.collectAsState()

    LaunchedEffect(context) {
        val is24Hour = try {
            android.text.format.DateFormat.is24HourFormat(context)
        } catch (_: Throwable) {
            true
        }
        val timeFormatter = SimpleDateFormat(if (is24Hour) "HH:mm" else "hh:mm", Locale.getDefault())
        val secondsFormatter = SimpleDateFormat("ss", Locale.getDefault())
        val amPmFormatter = SimpleDateFormat("a", Locale.getDefault())
        val dateFormatter = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
        var tick = 0
        while (true) {
            val cal = Calendar.getInstance()
            val now = cal.time
            clockHour24 = cal.get(Calendar.HOUR_OF_DAY)
            clockMinute = cal.get(Calendar.MINUTE)
            clockSecond = cal.get(Calendar.SECOND)
            currentTime = timeFormatter.format(now)
            currentSeconds = secondsFormatter.format(now)
            amPmLabel = if (is24Hour) "" else amPmFormatter.format(now).uppercase(Locale.getDefault())
            currentDate = dateFormatter.format(now).uppercase(Locale.getDefault())
            // Subtle OLED burn-in protection shift every 20 seconds
            if (tick % 20 == 0) {
                val angle = (tick / 20) * 0.85
                pixelShiftOffset = androidx.compose.ui.unit.IntOffset(
                    (kotlin.math.sin(angle) * 8).roundToInt(),
                    (kotlin.math.cos(angle) * 10).roundToInt()
                )
            }
            tick++
            delay(1000)
        }
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val progressFrac = if (duration > 0) (progress.toFloat() / duration).coerceIn(0f, 1f) else 0f

    val infiniteTransition = rememberInfiniteTransition(label = "aod_ambient_pulse")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aod_wave_phase"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onClose() }
    ) {
        // Pure OLED Black with subtle, sparse ambient background particles (Bubbles / Embers / Aurora)
        com.example.ui.components.AmbientBackgroundEffect(
            effectName = backgroundEffect,
            primaryColor = theme.primaryColor,
            secondaryColor = theme.secondaryColor,
            isAodMode = true,
            modifier = Modifier.fillMaxSize(),
            isPlaying = isPlaying,
            auraColors = auraColors,
            pixelShiftOffset = pixelShiftOffset
        )

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { pixelShiftOffset }
                    .padding(horizontal = 32.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Status Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(theme.primaryColor.copy(alpha = 0.08f))
                            .border(0.8.dp, theme.primaryColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isBatterySaverOn) Icons.Default.BatterySaver else Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (isBatterySaverOn) Color(0xFFFF5252) else theme.primaryColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBatterySaverOn) "SAVER $batteryPct%" else "$batteryPct%",
                            fontSize = 10.sp,
                            color = if (isBatterySaverOn) Color(0xFFFF5252) else theme.primaryColor,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("•", fontSize = 10.sp, color = Color.DarkGray)
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Default.BrightnessMedium, contentDescription = null, tint = theme.secondaryColor, modifier = Modifier.size(10.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("${(brightnessFloat * 100).roundToInt()}%", fontSize = 9.sp, color = theme.secondaryColor, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("•", fontSize = 10.sp, color = Color.DarkGray)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(currentDate, fontSize = 9.5.sp, color = theme.secondaryColor.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    AodClockDisplay(
                        aodStyle = aodStyle,
                        theme = theme,
                        hour24 = clockHour24,
                        minute = clockMinute,
                        second = clockSecond,
                        formattedTime = currentTime,
                        formattedSeconds = currentSeconds,
                        amPmLabel = amPmLabel,
                        formattedDate = currentDate,
                        progressFraction = progressFrac,
                        isPlaying = isPlaying,
                        auraColors = auraColors,
                        isCompactPreview = false,
                        isLandscape = true
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = title.ifEmpty { "No Active Track" },
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist.ifEmpty { "Play music in any media player" },
                        color = theme.primaryColor.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxHeight(0.75f)
                        .width(1.dp)
                        .background(theme.primaryColor.copy(alpha = 0.18f))
                )

                Column(
                    modifier = Modifier
                        .weight(1.9f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onClose,
                            colors = ButtonDefaults.textButtonColors(contentColor = theme.secondaryColor.copy(alpha = 0.7f))
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Exit AOD", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("DOUBLE-TAP OR TAP HERE TO WAKE", fontSize = 9.sp, letterSpacing = 1.sp)
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        AodActiveLyricsBlock(
                            lyricsList = lyricsList,
                            progress = progress,
                            theme = theme,
                            fontFamily = fontFamily,
                            lyricsFontSize = lyricsFontSize,
                            fontWeight = OverlayThemeConfig.resolveFontWeight(lyricsFontWeight),
                            displayStyle = displayStyle,
                            alignment = alignment,
                            lineMode = lineMode,
                            isAllCaps = isAllCaps,
                            showTranslationInAod = showTranslationInAod,
                            showMeaningInAod = showMeaningInAod
                        )
                    }

                    // Bottom Mini Progress & Media Controls (Pure Black OLED background)
                    if (title.isNotEmpty() || isPlaying) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatTime(progress), color = theme.secondaryColor.copy(alpha = 0.8f), fontSize = 10.sp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
                            ) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = theme.primaryColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (artist.isNotEmpty()) "$title • $artist" else title,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(formatTime(duration), color = theme.secondaryColor.copy(alpha = 0.8f), fontSize = 10.sp)
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("NO MUSIC PLAYING", fontSize = 9.sp, color = Color.Gray, letterSpacing = 1.sp)
                        }
                    }
                }
            }
        } else {
            // PORTRAIT OLED ALWAYS-ON DISPLAY LAYOUT
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { pixelShiftOffset }
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header: Status Bar + Clock + Date
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(theme.primaryColor.copy(alpha = 0.08f))
                            .border(0.8.dp, theme.primaryColor.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(if (isPlaying) theme.primaryColor else Color.Gray, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (sourceApp.isNotEmpty()) "AOD • ${sourceApp.uppercase()}" else "OLED ALWAYS-ON DISPLAY",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = theme.secondaryColor.copy(alpha = 0.9f),
                            letterSpacing = 1.1.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (isBatterySaverOn) Icons.Default.BatterySaver else Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (isBatterySaverOn) Color(0xFFFF5252) else theme.primaryColor,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isBatterySaverOn) "SAVER $batteryPct%" else "$batteryPct%",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isBatterySaverOn) Color(0xFFFF5252) else theme.primaryColor
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text("•", fontSize = 9.sp, color = Color.DarkGray)
                        Spacer(modifier = Modifier.width(7.dp))
                        Icon(Icons.Default.BrightnessMedium, contentDescription = null, tint = theme.secondaryColor, modifier = Modifier.size(10.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "${(brightnessFloat * 100).roundToInt()}%",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = theme.secondaryColor
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    AodClockDisplay(
                        aodStyle = aodStyle,
                        theme = theme,
                        hour24 = clockHour24,
                        minute = clockMinute,
                        second = clockSecond,
                        formattedTime = currentTime,
                        formattedSeconds = currentSeconds,
                        amPmLabel = amPmLabel,
                        formattedDate = currentDate,
                        progressFraction = progressFrac,
                        isPlaying = isPlaying,
                        auraColors = auraColors,
                        isCompactPreview = false,
                        isLandscape = false
                    )
                }

                // Center Synchronized Multi-Line Lyrics Display Block
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AodActiveLyricsBlock(
                        lyricsList = lyricsList,
                        progress = progress,
                        theme = theme,
                        fontFamily = fontFamily,
                        lyricsFontSize = lyricsFontSize,
                        fontWeight = OverlayThemeConfig.resolveFontWeight(lyricsFontWeight),
                        displayStyle = displayStyle,
                        alignment = alignment,
                        lineMode = lineMode,
                        isAllCaps = isAllCaps,
                        showTranslationInAod = showTranslationInAod,
                        showMeaningInAod = showMeaningInAod
                    )
                }

                // Bottom OLED Track Pill + Waveform + Controls + Wake Button
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isPlaying) {
                        // Animated 15-bar Ambient Equalizer tinted with Album Cover Palette
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .width(140.dp)
                                .height(16.dp)
                                .padding(bottom = 6.dp)
                        ) {
                            val barCount = 15
                            val spacing = size.width / barCount
                            for (i in 0 until barCount) {
                                val amp = ((kotlin.math.sin(wavePhase + i * 0.55f) + 1f) / 2f).coerceIn(0.18f, 1f)
                                val barH = size.height * amp
                                val paletteTint = if (auraColors.isNotEmpty()) {
                                    auraColors[i % auraColors.size].copy(alpha = 0.72f)
                                } else if (i % 2 == 0) {
                                    theme.primaryColor.copy(alpha = 0.7f)
                                } else {
                                    theme.secondaryColor.copy(alpha = 0.65f)
                                }
                                drawRoundRect(
                                    color = paletteTint,
                                    topLeft = Offset(i * spacing + spacing * 0.2f, (size.height - barH) / 2f),
                                    size = androidx.compose.ui.geometry.Size(spacing * 0.55f, barH),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f)
                                )
                            }
                        }
                    }

                    // Pure OLED Black Playback Controls (No glowing card box or borders, pixels off)
                    if (title.isNotEmpty() || isPlaying) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val safeAlbumBmp = albumBitmap.toSafeImageBitmap()
                                    if (safeAlbumBmp != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = safeAlbumBmp,
                                            contentDescription = "Album Art",
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else if (albumUrl.isNotEmpty()) {
                                        AsyncImage(
                                            model = albumUrl,
                                            contentDescription = "Album Art",
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Crop,
                                            onSuccess = { successState ->
                                                val drawable = successState.result.drawable
                                                if (drawable is android.graphics.drawable.BitmapDrawable) {
                                                    com.example.service.MediaStateHolder.processAlbumArtBitmap(drawable.bitmap)
                                                }
                                            }
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.MusicNote,
                                                contentDescription = null,
                                                tint = theme.primaryColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            color = Color.White.copy(alpha = 0.92f),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = artist,
                                            color = theme.primaryColor.copy(alpha = 0.85f),
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = theme.primaryColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (isPlaying) "PLAYING" else "AOD",
                                        color = theme.primaryColor.copy(alpha = 0.9f),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Progress bar with timestamps
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(formatTime(progress), color = theme.secondaryColor.copy(alpha = 0.75f), fontSize = 9.5.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.dp)
                                        .background(Color.White.copy(alpha = 0.12f), CircleShape)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressFrac)
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(theme.primaryColor, theme.secondaryColor)
                                                ),
                                                CircleShape
                                            )
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(formatTime(duration), color = theme.secondaryColor.copy(alpha = 0.75f), fontSize = 9.5.sp)
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.DarkGray, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("NO MUSIC PLAYING", fontSize = 9.5.sp, color = Color.Gray, letterSpacing = 1.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TextButton(
                        onClick = onClose,
                        colors = ButtonDefaults.textButtonColors(contentColor = theme.secondaryColor.copy(alpha = 0.85f)),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = "Exit AOD", modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "DOUBLE-TAP SCREEN OR TAP HERE TO EXIT AOD",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AodActiveLyricsBlock(
    lyricsList: List<TimedLine>,
    progress: Long,
    theme: VisualThemePreset,
    fontFamily: FontFamily,
    lyricsFontSize: Float,
    fontWeight: FontWeight = FontWeight.Bold,
    displayStyle: String = "Spotlight",
    alignment: String = "Center",
    lineMode: String = "MonoLine",
    isAllCaps: Boolean = false,
    showTranslationInAod: Boolean = true,
    showMeaningInAod: Boolean = false
) {
    val offset by com.example.service.MediaStateHolder.lyricsOffset.collectAsState()
    val adjustedProgress = progress + offset

    val activeIndex = remember(lyricsList, adjustedProgress) {
        if (lyricsList.isEmpty()) -1
        else {
            val index = lyricsList.indexOfLast { it.timeMs <= adjustedProgress }
            if (index == -1) 0 else index.coerceIn(0, lyricsList.lastIndex)
        }
    }

    val textAlign = when (alignment.lowercase()) {
        "left" -> TextAlign.Start
        "right" -> TextAlign.End
        else -> TextAlign.Center
    }
    val horizontalAlignment = when (alignment.lowercase()) {
        "left" -> Alignment.Start
        "right" -> Alignment.End
        else -> Alignment.CenterHorizontally
    }
    val isMono = lineMode.equals("MonoLine", ignoreCase = true)

    if (lyricsList.isEmpty()) {
        Column(
            horizontalAlignment = horizontalAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lyrics,
                contentDescription = null,
                tint = theme.primaryColor.copy(alpha = 0.55f),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Waiting for synchronized lyrics...",
                fontSize = (lyricsFontSize - 3f).coerceAtLeast(13f).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = fontFamily,
                color = theme.primaryColor.copy(alpha = 0.7f),
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val prevLine = lyricsList.getOrNull(activeIndex - 1)
    val currentLine = lyricsList.getOrNull(activeIndex) ?: lyricsList.firstOrNull() ?: return
    val nextLine = lyricsList.getOrNull(activeIndex + 1)
    val afterNextLine = lyricsList.getOrNull(activeIndex + 2)

    when (displayStyle) {
        "Typewriter" -> {
            AnimatedContent(
                targetState = activeIndex,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                     slideInVertically(animationSpec = tween(450, easing = FastOutSlowInEasing)) { it / 8 })
                        .togetherWith(
                            fadeOut(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                            slideOutVertically(animationSpec = tween(350, easing = FastOutSlowInEasing)) { -it / 8 }
                        )
                },
                label = "aod_typewriter_crossfade",
                modifier = Modifier.fillMaxWidth()
            ) { idx ->
                val lineObj = lyricsList.getOrNull(idx) ?: currentLine
                val pLine = lyricsList.getOrNull(idx - 1)
                val nLine = lyricsList.getOrNull(idx + 1)

                val timeSinceStart = (adjustedProgress - lineObj.timeMs).coerceAtLeast(0)
                val charsToShow = (timeSinceStart / 35f).toInt().coerceIn(0, lineObj.text.length)
                val displayText = lineObj.text.take(charsToShow)

                Column(
                    horizontalAlignment = horizontalAlignment,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    if (!isMono && pLine != null) {
                        Text(
                            text = if (isAllCaps) pLine.text.uppercase(Locale.getDefault()) else pLine.text,
                            fontSize = (lyricsFontSize - 4f).coerceAtLeast(12f).sp,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.35f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val formattedDisplayText = if (isAllCaps) displayText.uppercase(Locale.getDefault()) else displayText
                    Text(
                        text = if (formattedDisplayText.isEmpty()) "♪" else formattedDisplayText,
                        fontSize = (lyricsFontSize + 3f).sp,
                        fontWeight = fontWeight,
                        fontFamily = fontFamily,
                        color = theme.primaryColor,
                        textAlign = textAlign,
                        style = TextStyle(
                            shadow = Shadow(
                                color = theme.primaryColor.copy(alpha = 0.65f),
                                blurRadius = 22f
                            )
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showTranslationInAod && lineObj.translation.isNotBlank()) {
                        val formattedTrans = if (isAllCaps) lineObj.translation.uppercase(Locale.getDefault()) else lineObj.translation
                        Text(
                            text = formattedTrans,
                            fontSize = (lyricsFontSize * 0.74f).coerceAtLeast(11f).sp,
                            fontStyle = FontStyle.Italic,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.85f),
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                        )
                    }
                    if (showMeaningInAod && lineObj.meaning.isNotBlank()) {
                        val formattedMeaning = if (isAllCaps) lineObj.meaning.uppercase(Locale.getDefault()) else lineObj.meaning
                        Text(
                            text = formattedMeaning,
                            fontSize = (lyricsFontSize * 0.70f).coerceAtLeast(10.5f).sp,
                            fontFamily = fontFamily,
                            color = theme.primaryColor.copy(alpha = 0.8f),
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                        )
                    }
                    if (!isMono && nLine != null) {
                        Text(
                            text = if (isAllCaps) nLine.text.uppercase(Locale.getDefault()) else nLine.text,
                            fontSize = (lyricsFontSize - 3f).coerceAtLeast(12f).sp,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.45f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        else -> {
            // True OLED Spotlight & Synced Lyrics (Pure black background, zero glowing container box)
            AnimatedContent(
                targetState = activeIndex,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                     slideInVertically(animationSpec = tween(450, easing = FastOutSlowInEasing)) { it / 8 })
                        .togetherWith(
                            fadeOut(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                            slideOutVertically(animationSpec = tween(350, easing = FastOutSlowInEasing)) { -it / 8 }
                        )
                },
                label = "aod_active_block_crossfade",
                modifier = Modifier.fillMaxWidth()
            ) { idx ->
                val lineObj = lyricsList.getOrNull(idx) ?: currentLine
                val pLine = lyricsList.getOrNull(idx - 1)
                val nLine = lyricsList.getOrNull(idx + 1)
                val anLine = lyricsList.getOrNull(idx + 2)

                Column(
                    horizontalAlignment = horizontalAlignment,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    if (!isMono && pLine != null && pLine.text.isNotBlank()) {
                        Text(
                            text = if (isAllCaps) pLine.text.uppercase(Locale.getDefault()) else pLine.text,
                            fontSize = (lyricsFontSize - 4f).coerceAtLeast(12f).sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.35f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Pure OLED black container: no background color or boxed borders to keep screen truly off
                    Column(
                        horizontalAlignment = horizontalAlignment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        if (lineObj.romanization.isNotBlank()) {
                            Text(
                                text = if (isAllCaps) lineObj.romanization.uppercase(Locale.getDefault()) else lineObj.romanization,
                                fontSize = (lyricsFontSize * 0.70f).coerceAtLeast(11f).sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = fontFamily,
                                color = theme.secondaryColor.copy(alpha = 0.85f),
                                textAlign = textAlign,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 2.dp)
                            )
                        }
                        val isWordSyncEnabled by com.example.service.MediaStateHolder.isWordByWordSync.collectAsState()
                        com.example.ui.components.WordByWordLyricLine(
                            line = lineObj,
                            displayText = lineObj.text,
                            currentProgressMs = adjustedProgress,
                            isActive = idx == activeIndex,
                            isWordSyncEnabled = isWordSyncEnabled,
                            primaryColor = theme.primaryColor,
                            secondaryColor = theme.secondaryColor,
                            fontSize = (if (isMono) lyricsFontSize + 4f else lyricsFontSize + 2f).sp,
                            fontWeight = fontWeight,
                            fontFamily = fontFamily,
                            textAlign = textAlign,
                            lineHeight = (lyricsFontSize + 8f).sp,
                            shadow = Shadow(
                                color = theme.primaryColor.copy(alpha = 0.65f),
                                blurRadius = 22f
                            ),
                            isAllCaps = isAllCaps,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (showTranslationInAod && lineObj.translation.isNotBlank()) {
                            Text(
                                text = if (isAllCaps) lineObj.translation.uppercase(Locale.getDefault()) else lineObj.translation,
                                fontSize = (lyricsFontSize * 0.74f).coerceAtLeast(11f).sp,
                                fontStyle = FontStyle.Italic,
                                fontFamily = fontFamily,
                                color = theme.secondaryColor.copy(alpha = 0.85f),
                                textAlign = textAlign,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        }
                        if (showMeaningInAod && lineObj.meaning.isNotBlank()) {
                            Text(
                                text = if (isAllCaps) lineObj.meaning.uppercase(Locale.getDefault()) else lineObj.meaning,
                                fontSize = (lyricsFontSize * 0.70f).coerceAtLeast(10.5f).sp,
                                fontFamily = fontFamily,
                                color = theme.primaryColor.copy(alpha = 0.8f),
                                textAlign = textAlign,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp)
                            )
                        }
                    }

                    if (!isMono && nLine != null && nLine.text.isNotBlank()) {
                        Text(
                            text = if (isAllCaps) nLine.text.uppercase(Locale.getDefault()) else nLine.text,
                            fontSize = (lyricsFontSize - 3f).coerceAtLeast(13f).sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.50f),
                            textAlign = textAlign,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!isMono && anLine != null && anLine.text.isNotBlank()) {
                        Text(
                            text = if (isAllCaps) anLine.text.uppercase(Locale.getDefault()) else anLine.text,
                            fontSize = (lyricsFontSize - 5f).coerceAtLeast(11f).sp,
                            fontWeight = FontWeight.Normal,
                            fontFamily = fontFamily,
                            color = theme.secondaryColor.copy(alpha = 0.25f),
                            textAlign = textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingOverlayHUD(
    title: String,
    artist: String,
    progress: Long,
    lyricsList: List<TimedLine>,
    settings: UserSettingsEntity,
    theme: VisualThemePreset,
    fontFamily: FontFamily,
    isTouchLocked: Boolean,
    onUnlock: () -> Unit,
    onClose: () -> Unit,
    onOpenSpotifyStage: (() -> Unit)? = null,
    onLaunchAmbientListening: (() -> Unit)? = null,
    viewModel: LyricsViewModel? = null
) {
    val scope = rememberCoroutineScope()

    var isMinimized by remember { mutableStateOf(false) }
    var isSettingsOpen by remember { mutableStateOf(false) }
    var sizePreset by remember { mutableStateOf("Standard") }
    var customWidthDp by remember { mutableStateOf(340f) }
    var customHeightDp by remember { mutableStateOf(165f) }
    var layoutMode by remember { mutableStateOf(settings.lyricsLayout) }
    var previewOpacity by remember { mutableStateOf(settings.overlayOpacity) }
    val density = LocalDensity.current

    val (dynamicColor, inactiveColor) = remember(settings.overlayColorPalette, theme.primaryColor) {
        OverlayThemeConfig.resolvePaletteColors(settings.overlayColorPalette, theme.primaryColor)
    }
    val resolvedWeight = remember(settings.overlayFontWeight) {
        OverlayThemeConfig.resolveFontWeight(settings.overlayFontWeight)
    }

    // Keep position tracker states for simulated container dragging
    var dragOffset by remember { mutableStateOf(androidx.compose.ui.unit.IntOffset(0, 150)) }

    // Active lyric with manual sync delay correction
    val offsetState by MediaStateHolder.lyricsOffset.collectAsState()
    val correctedProgress = progress + offsetState
    val activeIndex = remember(lyricsList, correctedProgress) {
        if (lyricsList.isEmpty()) -1
        else {
            val i = lyricsList.indexOfLast { it.timeMs <= correctedProgress }
            if (i == -1) 0 else i.coerceIn(0, lyricsList.lastIndex)
        }
    }

    val textShadow = if (settings.overlayShowShadow) OverlayThemeConfig.READABILITY_SHADOW else null

    val textStyleActive = TextStyle(
        color = dynamicColor,
        fontWeight = resolvedWeight,
        fontSize = settings.overlayFontSize.sp,
        fontFamily = fontFamily,
        shadow = textShadow,
        textAlign = TextAlign.Center
    )

    val textStyleInactive = TextStyle(
        color = inactiveColor,
        fontWeight = if (resolvedWeight == FontWeight.Black || resolvedWeight == FontWeight.ExtraBold) FontWeight.Medium else FontWeight.Normal,
        fontSize = (settings.overlayFontSize - 2).coerceAtLeast(10f).sp,
        fontFamily = fontFamily,
        shadow = textShadow,
        textAlign = TextAlign.Center
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentAlignment = Alignment.TopStart
    ) {
        if (isMinimized) {
            // Elegant pulsing bubble simulator
            val infiniteTransition = rememberInfiniteTransition(label = "sim_bubble_glow")
            val glowAlpha by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "sim_alpha"
            )
            val glowScale by infiniteTransition.animateFloat(
                initialValue = 0.95f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = EaseInOutQuad),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "sim_scale"
            )

            val durationVal = MediaStateHolder.duration.collectAsState().value
            val progressFraction = if (durationVal > 0) progress.toFloat() / durationVal else 0f

            Box(
                modifier = Modifier
                    .offset { dragOffset }
                    .size(68.dp)
                    .graphicsLayer(scaleX = glowScale, scaleY = glowScale)
                    .pointerInput(isTouchLocked) {
                        if (!isTouchLocked) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragOffset = androidx.compose.ui.unit.IntOffset(
                                    (dragOffset.x + dragAmount.x).roundToInt(),
                                    (dragOffset.y + dragAmount.y).roundToInt()
                                )
                            }
                        }
                    }
                    .clip(CircleShape)
                    .background(Color(0xE60A0A0F))
                    .clickable { isMinimized = false }
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawCircle(
                                color = dynamicColor.copy(alpha = 0.15f * glowAlpha),
                                radius = size.minDimension / 2f
                            )
                            drawArc(
                                color = Color.White.copy(alpha = 0.1f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = 3.dp.toPx())
                            )
                            drawArc(
                                color = dynamicColor,
                                startAngle = -90f,
                                sweepAngle = 360f * progressFraction,
                                useCenter = false,
                                style = Stroke(
                                    width = 3.dp.toPx(),
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            )
                        }
                )

                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = "Expand",
                    tint = dynamicColor,
                    modifier = Modifier.size(26.dp)
                )
            }
        } else {
            // Highly Polished Neon Glassmorphic Simulated Card
            val neonBorderBrush = remember(dynamicColor) {
                Brush.linearGradient(
                    colors = listOf(
                        dynamicColor,
                        dynamicColor.copy(alpha = 0.4f),
                        dynamicColor.copy(alpha = 0.9f)
                    )
                )
            }

            val infinitePulse = rememberInfiniteTransition(label = "sim_pulse")
            val playIndicatorPulse by infinitePulse.animateFloat(
                initialValue = 0.5f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1000, easing = EaseInOutQuad),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "sim_play_pulse"
            )

            var showControlsWhenLocked by remember { mutableStateOf(false) }
            val isGhostLocked = isTouchLocked && settings.isGhostLockEnabled && !showControlsWhenLocked
            val effectiveActiveColor = remember(isGhostLocked, settings.overlayColorPalette, dynamicColor, settings.overlayHexColor) {
                if (isGhostLocked || settings.overlayColorPalette == "Custom Hex") {
                    OverlayThemeConfig.parseHexColor(settings.overlayHexColor, dynamicColor)
                } else {
                    dynamicColor
                }
            }

            val useNativeScriptHud by MediaStateHolder.useNativeScript.collectAsState()
            val showMeaningHud by MediaStateHolder.showMeaning.collectAsState()
            val showTranslationHud by MediaStateHolder.showTranslation.collectAsState()
            val effectiveTranslateHud = showTranslationHud || settings.showTranslation

            val cardBorder = remember(settings.overlayBackgroundStyle, effectiveActiveColor, neonBorderBrush, isGhostLocked) {
                if (isGhostLocked) {
                    BorderStroke(0.dp, Color.Transparent)
                } else {
                    when (settings.overlayBackgroundStyle) {
                        "Deep Obsidian" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        "High Contrast Outline" -> BorderStroke(2.dp, effectiveActiveColor)
                        "Minimal Edge" -> BorderStroke(0.5.dp, Color.White.copy(alpha = 0.1f))
                        else -> BorderStroke(1.5.dp, neonBorderBrush)
                    }
                }
            }

            val cardContainerColor = remember(settings.overlayBackgroundStyle, previewOpacity, isGhostLocked) {
                if (isGhostLocked) {
                    Color.Transparent
                } else {
                    when (settings.overlayBackgroundStyle) {
                        "Deep Obsidian" -> Color(0xFF000000).copy(alpha = (previewOpacity + 0.15f).coerceAtMost(1f))
                        "High Contrast Outline" -> Color(0xFF050505).copy(alpha = previewOpacity)
                        "Minimal Edge" -> Color(0xFF000000).copy(alpha = (previewOpacity * 0.75f).coerceIn(0.1f, 1f))
                        else -> Color(0xF207070B).copy(alpha = previewOpacity)
                    }
                }
            }

            Card(
                modifier = Modifier
                    .offset { dragOffset }
                    .width(customWidthDp.dp)
                    .wrapContentHeight()
                    .pointerInput(isTouchLocked) {
                        if (!isTouchLocked) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                dragOffset = androidx.compose.ui.unit.IntOffset(
                                    (dragOffset.x + dragAmount.x).roundToInt(),
                                    (dragOffset.y + dragAmount.y).roundToInt()
                                )
                            }
                        }
                    }
                    .pointerInput(isTouchLocked) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (isTouchLocked) {
                                    showControlsWhenLocked = !showControlsWhenLocked
                                }
                            }
                        )
                    }
                    .testTag("floating_overlay_card"),
                shape = RoundedCornerShape(20.dp),
                border = cardBorder,
                colors = CardDefaults.cardColors(
                    containerColor = cardContainerColor
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = if (isGhostLocked) 2.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedVisibility(
                        visible = isTouchLocked && showControlsWhenLocked,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.9f))
                                .border(1.dp, effectiveActiveColor.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = effectiveActiveColor, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text("Ghost-Lock Active", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
                                    Text("Double-tap lyrics to re-hide", fontSize = 8.5.sp, color = Color.LightGray.copy(alpha = 0.8f))
                                }
                            }
                            val hudUnlockFg = effectiveActiveColor.contrastForeground()
                            Button(
                                onClick = {
                                    showControlsWhenLocked = false
                                    onUnlock()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = effectiveActiveColor, contentColor = hudUnlockFg),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 34.dp).testTag("floating_unlock_banner_btn")
                            ) {
                                Icon(Icons.Default.LockOpen, contentDescription = null, tint = hudUnlockFg, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Unlock Panel", fontSize = 11.sp, color = hudUnlockFg, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (!isTouchLocked || showControlsWhenLocked || !settings.isGhostLockEnabled) {
                        // Touch lock status message banner
                        if (isTouchLocked) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(dynamicColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                    .padding(vertical = 4.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = "Locked", tint = dynamicColor, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Touch-Locked Overlay", fontSize = 9.5.sp, color = dynamicColor, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        // Handle indicator
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.2f), CircleShape)
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Toolbar Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isTouchLocked) {
                                IconButton(onClick = onUnlock, modifier = Modifier.size(30.dp).testTag("overlay_unlock_btn")) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Unlock",
                                        tint = dynamicColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { viewModel?.updateTouchLocked(true) },
                                    modifier = Modifier.size(30.dp).testTag("overlay_lock_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LockOpen,
                                        contentDescription = "Lock Overlay",
                                        tint = Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(
                                        color = dynamicColor.copy(alpha = playIndicatorPulse),
                                        shape = CircleShape
                                    )
                            )
                        }

                        // Compact title with App Logo
                        Row(
                            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.ui.components.AppLogoIcon(size = 16.dp, showGlow = false)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (title.isEmpty()) "AuraLyrics Overlay" else "$title • $artist",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(shadow = textShadow),
                                textAlign = TextAlign.Center
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (viewModel != null) {
                                val useNative by viewModel.useNativeScriptLyrics.collectAsState()
                                IconButton(
                                    onClick = { viewModel.toggleScriptLyrics() },
                                    modifier = Modifier.size(28.dp).testTag("floating_script_toggle")
                                ) {
                                    Text(
                                        text = if (useNative) "देव" else "Eng",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Black,
                                        color = dynamicColor
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (onLaunchAmbientListening != null) {
                                            onLaunchAmbientListening()
                                        } else {
                                            viewModel.startAmbientAudioRecognition()
                                        }
                                    },
                                    modifier = Modifier.size(28.dp).testTag("floating_hear_again")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Hearing,
                                        contentDescription = "Song Identifier",
                                        tint = Color(0xFF4AE3B5),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            if (onOpenSpotifyStage != null) {
                                IconButton(
                                    onClick = onOpenSpotifyStage,
                                    modifier = Modifier.size(28.dp).testTag("floating_open_stage")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fullscreen,
                                        contentDescription = "Open Fullscreen Karaoke Stage",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { isMinimized = true }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Minimize,
                                    contentDescription = "Minimize to Floating Bubble",
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { isSettingsOpen = !isSettingsOpen }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = if (isSettingsOpen) dynamicColor else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Settings Control block
                    AnimatedVisibility(
                        visible = isSettingsOpen,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 8.dp)
                                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // SIZE PRESET & FREE RESIZE
                            Text(
                                text = "RESIZABLE POPUP DIMENSIONS (${customWidthDp.toInt()}×${customHeightDp.toInt()}dp)",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.LightGray.copy(alpha = 0.6f),
                                letterSpacing = 1.2.sp
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            val hudDynamicFg = dynamicColor.contrastForeground()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("Compact", "Standard", "Wide").forEach { preset ->
                                    val isSelected = sizePreset == preset
                                    Button(
                                        onClick = {
                                            sizePreset = preset
                                            when (preset) {
                                                "Compact" -> {
                                                    customWidthDp = 285f
                                                    customHeightDp = 125f
                                                }
                                                "Standard" -> {
                                                    customWidthDp = 340f
                                                    customHeightDp = 165f
                                                }
                                                "Wide" -> {
                                                    customWidthDp = 385f
                                                    customHeightDp = 230f
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isSelected) dynamicColor else Color.White.copy(alpha = 0.08f),
                                            contentColor = if (isSelected) hudDynamicFg else Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 32.dp)
                                    ) {
                                        Text(preset, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // LYRICS SYNC ADJUSTMENTS
                            Text(
                                text = "FINE-TUNED LYRICS SYNC",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.LightGray.copy(alpha = 0.6f),
                                letterSpacing = 1.5.sp
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(-500L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("-500ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(-100L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("-100ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(-50L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("-50ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }

                                val offsetSeconds = offsetState / 1000f
                                val textOffset = if (offsetState == 0L) "Synced (0ms)" else String.format(Locale.getDefault(), "%+dms (%+.2fs)", offsetState, offsetSeconds)
                                Text(
                                    text = textOffset,
                                    color = if (offsetState != 0L) dynamicColor else Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )

                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(50L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("+50ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(100L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("+100ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { MediaStateHolder.adjustLyricsOffset(500L) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).padding(horizontal = 1.dp)
                                ) {
                                    Text("+500ms", fontSize = 8.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                                }

                                if (offsetState != 0L) {
                                    Spacer(modifier = Modifier.width(2.dp))
                                    IconButton(
                                        onClick = { MediaStateHolder.resetLyricsOffset() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Reset",
                                            tint = dynamicColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }

                            Slider(
                                value = offsetState.toFloat().coerceIn(-3000f, 3000f),
                                onValueChange = { MediaStateHolder.setLyricsOffset(it.toLong()) },
                                valueRange = -3000f..3000f,
                                modifier = Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 8.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = dynamicColor,
                                    activeTrackColor = dynamicColor,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                                )
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            // OPACITY CONFIGURATION SLIDER
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Opacity: ${(previewOpacity.coerceIn(0.2f, 0.95f) * 100).toInt()}%",
                                    fontSize = 9.5.sp,
                                    color = Color.LightGray,
                                    fontWeight = FontWeight.Bold
                                )
                                Slider(
                                    value = previewOpacity.coerceIn(0.2f, 0.95f),
                                    onValueChange = { previewOpacity = it.coerceIn(0.2f, 0.95f) },
                                    valueRange = 0.2f..0.95f,
                                    modifier = Modifier.width(135.dp).height(20.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = dynamicColor,
                                        activeTrackColor = dynamicColor,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Fonts, colors, weights & layout options are editable in the Overlay tab",
                                fontSize = 8.5.sp,
                                color = Color.White.copy(alpha = 0.55f),
                                fontFamily = FontFamily.SansSerif,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // QUICK SHORTCUTS BAR IN FLOATING LYRICS PANEL: Romanize • Translate • Meaning

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Romanize Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (!useNativeScriptHud) theme.secondaryColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (!useNativeScriptHud) theme.secondaryColor else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable { MediaStateHolder.toggleUseNativeScript() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (useNativeScriptHud) "देव" else "Eng",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = dynamicColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (useNativeScriptHud) "Romanize" else "Romanized",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Translate Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (effectiveTranslateHud) Color(0xFFFFC107).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (effectiveTranslateHud) Color(0xFFFFC107) else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    MediaStateHolder.toggleShowTranslation()
                                    viewModel?.toggleTranslation()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = "Translate",
                                tint = if (effectiveTranslateHud) Color(0xFFFFC107) else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Translate",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (effectiveTranslateHud) Color(0xFFFFC107) else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Context / Meaning Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (showMeaningHud) dynamicColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (showMeaningHud) dynamicColor else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    MediaStateHolder.toggleShowMeaning()
                                    viewModel?.toggleMeaning()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Context & Meaning",
                                tint = if (showMeaningHud) dynamicColor else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Context",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (showMeaningHud) dynamicColor else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    }

                    // Real-time Lyrics Content Display Panel (Spotify / Apple ExtraBold Style)
                    if (lyricsList.isEmpty()) {
                        Text(
                            text = "No active lyrics sync detected.\nStart playing a song to view live lyrics!",
                            color = Color.White.copy(alpha = 0.5f),
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            style = TextStyle(shadow = textShadow),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp)
                        )
                    } else {
                        if (layoutMode == "Horizontal Single") {
                            AnimatedContent(
                                targetState = activeIndex,
                                transitionSpec = {
                                    (fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                                     slideInVertically(animationSpec = tween(450, easing = FastOutSlowInEasing)) { it / 8 })
                                        .togetherWith(
                                            fadeOut(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                                            slideOutVertically(animationSpec = tween(350, easing = FastOutSlowInEasing)) { -it / 8 }
                                        )
                                },
                                label = "hud_single_line_crossfade",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                                    .pointerInput(isTouchLocked) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (isTouchLocked) {
                                                    showControlsWhenLocked = !showControlsWhenLocked
                                                }
                                            }
                                        )
                                    }
                            ) { targetIdx ->
                                val activeLineObj = lyricsList.getOrNull(targetIdx)
                                val rawText = activeLineObj?.text ?: ""
                                val activeRomanization = activeLineObj?.romanization ?: ""
                                val activeText = if (!useNativeScriptHud && activeRomanization.isNotBlank()) activeRomanization else rawText
                                val activeTranslation = activeLineObj?.translation ?: ""
                                val activeMeaning = activeLineObj?.meaning ?: ""

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (useNativeScriptHud && activeRomanization.isNotBlank() && activeRomanization != activeText) {
                                        Text(
                                            text = activeRomanization,
                                            textAlign = TextAlign.Center,
                                            fontSize = (settings.overlayFontSize * 0.72f).coerceAtLeast(10f).sp,
                                            color = effectiveActiveColor.copy(alpha = 0.8f),
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = fontFamily,
                                            style = TextStyle(shadow = textShadow),
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
                                        )
                                    }

                                    Text(
                                        text = activeText,
                                        textAlign = TextAlign.Center,
                                        style = textStyleActive.copy(
                                            color = effectiveActiveColor,
                                            fontWeight = resolvedWeight,
                                            fontSize = (settings.overlayFontSize + 2f).sp
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (effectiveTranslateHud && activeTranslation.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        val formattedTrans = if (settings.isAllCapsLyrics) activeTranslation.uppercase(Locale.getDefault()) else activeTranslation
                                        Text(
                                            text = "“$formattedTrans”",
                                            textAlign = TextAlign.Center,
                                            fontSize = (settings.overlayFontSize * 0.78f).coerceAtLeast(10f).sp,
                                            color = Color(0xFFFFD54F).copy(alpha = 0.92f),
                                            fontWeight = FontWeight.Medium,
                                            fontStyle = FontStyle.Italic,
                                            fontFamily = fontFamily,
                                            style = TextStyle(shadow = textShadow),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(effectiveActiveColor.copy(alpha = 0.08f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }

                                    if (showMeaningHud && activeMeaning.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val formattedMeaning = if (settings.isAllCapsLyrics) activeMeaning.uppercase(Locale.getDefault()) else activeMeaning
                                        Text(
                                            text = formattedMeaning,
                                            fontSize = 10.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = effectiveActiveColor.copy(alpha = 0.9f),
                                            lineHeight = 13.sp,
                                            fontFamily = fontFamily,
                                            textAlign = if (layoutMode == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        } else {
                            val listState = rememberLazyListState()
                            LaunchedEffect(activeIndex, lyricsList.size) {
                                if (lyricsList.isNotEmpty() && activeIndex in lyricsList.indices) {
                                    try {
                                        val maxIdx = (lyricsList.size - 1).coerceAtLeast(0)
                                        val targetIdx = (activeIndex - 1).coerceIn(0, maxIdx)
                                        listState.animateScrollToItem(targetIdx)
                                    } catch (_: Throwable) {}
                                }
                            }

                            // Spotify / Apple Music Style High-Contrast Synced Lyrics Stage
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(customHeightDp.dp)
                                    .pointerInput(isTouchLocked) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (isTouchLocked) {
                                                    showControlsWhenLocked = !showControlsWhenLocked
                                                }
                                            }
                                        )
                                    }
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        // Fade top out
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = 32f
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                        // Fade bottom out
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startY = size.height - 32f,
                                                endY = size.height
                                            ),
                                            blendMode = BlendMode.DstIn
                                        )
                                    },
                                horizontalAlignment = if (layoutMode == "Vertical Traditional") Alignment.Start else Alignment.CenterHorizontally,
                                contentPadding = PaddingValues(vertical = 10.dp)
                            ) {
                                itemsIndexed(lyricsList) { idx, line ->
                                    val isActive = idx == activeIndex
                                    val animatedColor by animateColorAsState(
                                        targetValue = if (isActive) effectiveActiveColor else inactiveColor.copy(alpha = 0.45f),
                                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                                        label = "hud_line_color"
                                    )
                                    val animatedAlpha by animateFloatAsState(
                                        targetValue = if (isActive) 1.0f else 0.45f,
                                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                                        label = "hud_line_alpha"
                                    )
                                    val animatedScale by animateFloatAsState(
                                        targetValue = if (isActive) 1.04f else 1.0f,
                                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                        label = "hud_line_scale"
                                    )

                                    val animatedBgColor by animateColorAsState(
                                        targetValue = if (isActive) effectiveActiveColor.copy(alpha = 0.14f) else Color.Transparent,
                                        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                                        label = "hud_line_bg_color"
                                    )

                                    val rawLineDisplay = if (!useNativeScriptHud && line.romanization.isNotBlank()) {
                                        line.romanization
                                    } else {
                                        line.text
                                    }
                                    val lineDisplayText = if (settings.isAllCapsLyrics) rawLineDisplay.uppercase(Locale.getDefault()) else rawLineDisplay

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer(scaleX = animatedScale, scaleY = animatedScale, alpha = animatedAlpha)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isGhostLocked) Color.Transparent else animatedBgColor)
                                            .padding(vertical = 5.dp, horizontal = 8.dp),
                                        horizontalAlignment = if (layoutMode == "Vertical Traditional") Alignment.Start else Alignment.CenterHorizontally
                                    ) {
                                        if (useNativeScriptHud && line.romanization.isNotBlank() && line.romanization != line.text && isActive) {
                                            Text(
                                                text = if (settings.isAllCapsLyrics) line.romanization.uppercase(Locale.getDefault()) else line.romanization,
                                                fontSize = (settings.overlayFontSize * 0.72f).coerceAtLeast(10f).sp,
                                                color = effectiveActiveColor.copy(alpha = 0.85f),
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = fontFamily,
                                                textAlign = if (layoutMode == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }

                                        Text(
                                            text = lineDisplayText,
                                            style = if (isActive) {
                                                textStyleActive.copy(
                                                    color = animatedColor,
                                                    fontWeight = resolvedWeight,
                                                    fontSize = (settings.overlayFontSize + 2f).sp
                                                )
                                            } else {
                                                textStyleInactive.copy(
                                                    color = animatedColor
                                                )
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = if (layoutMode == "Vertical Traditional") TextAlign.Start else TextAlign.Center
                                        )

                                        if (effectiveTranslateHud && isActive && line.translation.isNotBlank()) {
                                            val hudTransText = if (settings.isAllCapsLyrics) line.translation.uppercase(Locale.getDefault()) else line.translation
                                            Text(
                                                text = "“$hudTransText”",
                                                fontSize = (settings.overlayFontSize * 0.76f).coerceAtLeast(10f).sp,
                                                color = Color(0xFFFFD54F).copy(alpha = 0.92f),
                                                fontStyle = FontStyle.Italic,
                                                fontWeight = FontWeight.Medium,
                                                fontFamily = fontFamily,
                                                textAlign = if (layoutMode == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                            )
                                        }

                                        if (showMeaningHud && isActive && line.meaning.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            val hudMeaningText = if (settings.isAllCapsLyrics) line.meaning.uppercase(Locale.getDefault()) else line.meaning
                                            Text(
                                                text = hudMeaningText,
                                                fontSize = 10.sp,
                                                fontStyle = FontStyle.Italic,
                                                color = effectiveActiveColor.copy(alpha = 0.9f),
                                                lineHeight = 13.sp,
                                                fontFamily = fontFamily,
                                                textAlign = if (layoutMode == "Vertical Traditional") TextAlign.Start else TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isTouchLocked || showControlsWhenLocked) {
                        Spacer(modifier = Modifier.height(6.dp))

                        // Minimal Dynamic Audio Wave Progress Bar Tracker + 2D Corner Resize Grip
                        val durationVal = MediaStateHolder.duration.collectAsState().value
                        val progressFraction = if (durationVal > 0) progress.toFloat() / durationVal else 0f

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .background(Color.White.copy(alpha = 0.08f), CircleShape)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFraction)
                                        .fillMaxHeight()
                                        .background(dynamicColor, CircleShape)
                                )
                            }

                            if (!isTouchLocked) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(dynamicColor.copy(alpha = 0.14f))
                                        .border(0.5.dp, dynamicColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                        .pointerInput(Unit) {
                                            detectDragGestures { change, dragAmount ->
                                                change.consume()
                                                val dxDp = with(density) { dragAmount.x.toDp().value }
                                                val dyDp = with(density) { dragAmount.y.toDp().value }
                                                customWidthDp = (customWidthDp + dxDp).coerceIn(240f, 420f)
                                                customHeightDp = (customHeightDp + dyDp).coerceIn(90f, 380f)
                                                sizePreset = "Custom"
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.OpenInFull,
                                            contentDescription = "Drag to resize lyrics popup",
                                            tint = dynamicColor,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "RESIZE",
                                            fontSize = 7.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = dynamicColor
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
}

// ==========================================
// PERMISSION ONBOARDING & FEATURE PROMPT DIALOG
// ==========================================

@Composable
fun PermissionOnboardingDialog(
    theme: VisualThemePreset,
    featureReason: String?,
    hasNotificationAccess: Boolean,
    hasOverlayPermission: Boolean,
    hasMicPermission: Boolean,
    onRequestNotificationAccess: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .testTag("permission_onboarding_dialog"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xF50B0B14)),
            border = BorderStroke(
                1.5.dp,
                Brush.linearGradient(
                    listOf(theme.primaryColor, theme.secondaryColor, theme.primaryColor.copy(alpha = 0.6f))
                )
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(theme.primaryColor, theme.secondaryColor))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (!featureReason.isNullOrBlank()) "Permission Needed" else "Enable Full AuraLyrics",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "Grant access below to activate live features",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f))
                    }
                }

                if (!featureReason.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = theme.primaryColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = theme.primaryColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = featureReason,
                                fontSize = 11.5.sp,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 1. Notification Media Access
                PermissionItemRow(
                    title = "1. Music & Notification Auto-Detect",
                    description = "Detects songs playing on this device from active music & media players",
                    isGranted = hasNotificationAccess,
                    accentColor = theme.primaryColor,
                    buttonText = "Grant",
                    onGrantClick = onRequestNotificationAccess
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 2. Display Over Other Apps (Floating Bubble)
                PermissionItemRow(
                    title = "2. Floating Lyrics Bubble Overlay",
                    description = "Displays the draggable floating lyrics bubble & HUD on top of any app",
                    isGranted = hasOverlayPermission,
                    accentColor = theme.secondaryColor,
                    buttonText = "Allow",
                    onGrantClick = onRequestOverlayPermission
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 3. Microphone Nearby Audio Listening
                PermissionItemRow(
                    title = "3. Nearby & Device Audio Recognition",
                    description = "Listens via microphone to identify music playing around you or from speakers",
                    isGranted = hasMicPermission,
                    accentColor = theme.primaryColor,
                    buttonText = "Enable",
                    onGrantClick = onRequestMicPermission
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (hasNotificationAccess && hasOverlayPermission && hasMicPermission) "Done" else "Continue to App",
                            color = theme.primaryColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionItemRow(
    title: String,
    description: String,
    isGranted: Boolean,
    accentColor: Color,
    buttonText: String,
    onGrantClick: () -> Unit
) {
    Surface(
        color = if (isGranted) Color(0x1800E676) else Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isGranted) Color(0xFF00E676).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.12f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    lineHeight = 13.5.sp
                )
            }

            if (isGranted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF00E676).copy(alpha = 0.2f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Granted",
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "READY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF00E676),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                val buttonFg = accentColor.contrastForeground()
                Button(
                    onClick = onGrantClick,
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = buttonFg),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text(
                        text = buttonText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = buttonFg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ==========================================
// UTILS
// ==========================================

fun formatTime(ms: Long): String {
    val sec = (ms / 1000) % 60
    val min = (ms / 1000) / 60
    return String.format(Locale.getDefault(), "%02d:%02d", min, sec)
}

