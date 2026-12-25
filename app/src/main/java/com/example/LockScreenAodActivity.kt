package com.example

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.example.ui.screens.FullscreenAodScreen
import com.example.service.MediaStateHolder as AppMediaStateHolder
import com.example.data.Repository
import com.example.data.LyricsDatabase
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class LockScreenAodActivity : ComponentActivity() {

    private var isManualPreviewState by mutableStateOf(true)

    private fun dismissToLockscreen() {
        try {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Exception) {}
        if (!isFinishing && !isDestroyed) {
            finish()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isManualPreviewState = intent.getBooleanExtra("EXTRA_MANUAL_PREVIEW", true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStart() {
        super.onStart()
        com.example.service.AodLockscreenManager.setAutoAodActivityActive(true)
    }

    override fun onStop() {
        com.example.service.AodLockscreenManager.setAutoAodActivityActive(false)
        super.onStop()
    }

    override fun onDestroy() {
        com.example.service.AodLockscreenManager.setAutoAodActivityActive(false)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isManualPreviewState = intent?.getBooleanExtra("EXTRA_MANUAL_PREVIEW", true) ?: true

        // Show when locked, turn screen on, and display above lockscreen/wallpaper
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        // Keep the screen on for continuous OLED Always-On Display
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        )

        // Hide status and navigation bars for true OLED AOD immersion
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())

        val dao = LyricsDatabase.getDatabase(applicationContext).lyricsDao()
        val repository = Repository(dao)
        val defaultSettings = com.example.service.SessionStateStorage.loadAodQuickSettings(applicationContext)
        com.example.service.SystemAodSyncManager.init(applicationContext)

        setContent {
            val settings by repository.userSettingsFlow.collectAsState(initial = defaultSettings)
            val isProActive by AppMediaStateHolder.isPremiumActive.collectAsState()
            val isBatterySaverOn by com.example.service.SystemAodSyncManager.batterySaverActiveFlow.collectAsState()
            val lyrics by AppMediaStateHolder.lyrics.collectAsState()
            val progress by AppMediaStateHolder.playbackProgress.collectAsState()
            val currentTitle by AppMediaStateHolder.currentTitle.collectAsState()
            val currentArtist by AppMediaStateHolder.currentArtist.collectAsState()
            val duration by AppMediaStateHolder.duration.collectAsState()
            val customFontFamily = remember(settings.selectedFont) {
                com.example.ui.theme.LyricsFontSpecs.getFontFamily(settings.selectedFont)
            }
            val effectiveThemeName = if (isProActive || com.example.firebase.PremiumCatalog.isThemeFree(settings.selectedTheme)) {
                settings.selectedTheme
            } else {
                "Obsidian Cyber"
            }
            val effectiveAodStyle = if (isProActive || com.example.firebase.PremiumCatalog.isAodClockFree(settings.aodStyle)) {
                settings.aodStyle
            } else {
                "Pixel Minimal"
            }
            val effectiveAodEffect = if (isProActive || com.example.firebase.PremiumCatalog.isAodEffectFree(settings.aodBackgroundEffect)) {
                settings.aodBackgroundEffect
            } else {
                "Sync with In-App"
            }
            val effectiveScreenSaver = if (isProActive || com.example.firebase.PremiumCatalog.isVisualizerFree(settings.screenSaver)) {
                settings.screenSaver
            } else {
                "Neon Audio Waveform"
            }
            val currentTheme = com.example.ui.theme.AlbumArtThemeManager.rememberAnimatedDynamicTheme(
                selectedThemeName = effectiveThemeName,
                isDynamicTheme = settings.isDynamicTheme
            )

            val ambientLux by com.example.service.SystemAodSyncManager.currentAmbientLuxFlow.collectAsState()
            val ambientLuxTier = com.example.service.SystemAodSyncManager.ambientLuxTier(ambientLux)
            val isPlaying by AppMediaStateHolder.isPlaying.collectAsState()
            val autoAodEnabled by com.example.service.AodLockscreenManager.isAutoAodTriggerEnabled.collectAsState()
            val isManualLaunch = isManualPreviewState

            // Auto-dismiss back to the default system AOD or lock screen when playback stops
            // (waits a brief grace window so track skips/buffering don't flicker the display).
            androidx.compose.runtime.LaunchedEffect(isPlaying, isManualLaunch) {
                if (com.example.service.AodAutoPolicy.shouldDismissOnPlaybackStop(isManualLaunch, isPlaying)) {
                    kotlinx.coroutines.delay(com.example.service.AodAutoPolicy.AUTO_DISMISS_GRACE_MS)
                    if (!AppMediaStateHolder.isPlaying.value) {
                        dismissToLockscreen()
                    }
                }
            }

            // Dismiss immediately if user disables Auto-Launch while an auto-launched AOD is open
            androidx.compose.runtime.LaunchedEffect(autoAodEnabled, isManualLaunch) {
                if (!isManualLaunch && !autoAodEnabled) {
                    dismissToLockscreen()
                }
            }

            // Dynamic AOD Screen Brightness & Power Sync (reacts live to ambient light & power changes)
            androidx.compose.runtime.LaunchedEffect(
                settings.aodBrightnessMode,
                settings.aodManualBrightness,
                isBatterySaverOn,
                settings.aodRespectBatterySaver,
                settings.aodRespectSystemAod,
                ambientLuxTier,
                isManualLaunch
            ) {
                val launchDecision = com.example.service.SystemAodSyncManager.shouldAodLaunch(this@LockScreenAodActivity, settings, isManualLaunch = isManualLaunch)
                if (!launchDecision.canLaunch) {
                    // Only dismiss if not a manual launch and policy explicitly suppresses
                    if (!isManualLaunch) {
                        dismissToLockscreen()
                        return@LaunchedEffect
                    }
                }

                try {
                    val resolvedBrightness = com.example.service.SystemAodSyncManager.resolveAodBrightness(this@LockScreenAodActivity, settings)
                    com.example.service.SystemAodSyncManager.applyBrightnessToWindow(window, resolvedBrightness)
                } catch (_: Exception) {}
            }

            val resolvedBrightness = remember(settings.aodBrightnessMode, settings.aodManualBrightness, ambientLuxTier) {
                com.example.service.SystemAodSyncManager.resolveAodBrightness(this@LockScreenAodActivity, settings)
            }

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                FullscreenAodScreen(
                    theme = currentTheme,
                    aodStyle = effectiveAodStyle,
                    title = currentTitle,
                    artist = currentArtist,
                    progress = progress,
                    duration = duration,
                    lyricsList = lyrics,
                    fontFamily = customFontFamily,
                    lyricsFontSize = settings.lyricsFontSize,
                    lyricsFontWeight = settings.lyricsFontWeight,
                    onClose = { dismissToLockscreen() },
                    displayStyle = settings.lyricsDisplayStyle.ifEmpty { settings.displayStyle },
                    alignment = settings.aodLyricsAlignment,
                    lineMode = settings.aodLyricsLineMode,
                    backgroundEffect = effectiveAodEffect,
                    aodEffectsEnabled = settings.aodEffectsEnabled,
                    oledPowerSaverEnabled = settings.aodOledPowerSaver,
                    screenSaver = effectiveScreenSaver,
                    brightnessFloat = resolvedBrightness,
                    brightnessMode = settings.aodBrightnessMode,
                    isAllCaps = settings.isAllCapsLyrics,
                    showTranslationInAod = settings.showTranslationInAod,
                    showMeaningInAod = settings.showMeaningInAod,
                    isDynamicTheme = settings.isDynamicTheme
                )
            }
        }
    }
}
