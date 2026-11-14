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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

class LockScreenAodActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
        val defaultSettings = com.example.data.UserSettingsEntity()
        com.example.service.SystemAodSyncManager.init(applicationContext)

        setContent {
            val settings by repository.userSettingsFlow.collectAsState(initial = defaultSettings)
            val isBatterySaverOn by com.example.service.SystemAodSyncManager.batterySaverActiveFlow.collectAsState()
            val lyrics by AppMediaStateHolder.lyrics.collectAsState()
            val progress by AppMediaStateHolder.playbackProgress.collectAsState()
            val currentTitle by AppMediaStateHolder.currentTitle.collectAsState()
            val currentArtist by AppMediaStateHolder.currentArtist.collectAsState()
            val duration by AppMediaStateHolder.duration.collectAsState()
            val customFontFamily = remember(settings.selectedFont) {
                com.example.ui.theme.LyricsFontSpecs.getFontFamily(settings.selectedFont)
            }
            val currentTheme = com.example.ui.theme.AlbumArtThemeManager.rememberAnimatedDynamicTheme(
                selectedThemeName = settings.selectedTheme,
                isDynamicTheme = settings.isDynamicTheme
            )

            // Dynamic AOD Screen Brightness & Power Sync
            androidx.compose.runtime.LaunchedEffect(settings.aodBrightnessMode, settings.aodManualBrightness, isBatterySaverOn, settings.aodRespectBatterySaver, settings.aodRespectSystemAod) {
                val isManualLaunch = intent.getBooleanExtra("EXTRA_MANUAL_PREVIEW", true)
                val launchDecision = com.example.service.SystemAodSyncManager.shouldAodLaunch(this@LockScreenAodActivity, settings, isManualLaunch = isManualLaunch)
                if (!launchDecision.canLaunch) {
                    // Only dismiss if not a manual launch and policy explicitly suppresses
                    if (!isManualLaunch) {
                        finish()
                        return@LaunchedEffect
                    }
                }

                try {
                    val resolvedBrightness = com.example.service.SystemAodSyncManager.resolveAodBrightness(this@LockScreenAodActivity, settings)
                    com.example.service.SystemAodSyncManager.applyBrightnessToWindow(window, resolvedBrightness)
                } catch (_: Exception) {}
            }

            val resolvedBrightness = remember(settings.aodBrightnessMode, settings.aodManualBrightness) {
                com.example.service.SystemAodSyncManager.resolveAodBrightness(this@LockScreenAodActivity, settings)
            }

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                FullscreenAodScreen(
                    theme = currentTheme,
                    aodStyle = settings.aodStyle,
                    title = currentTitle,
                    artist = currentArtist,
                    progress = progress,
                    duration = duration,
                    lyricsList = lyrics,
                    fontFamily = customFontFamily,
                    lyricsFontSize = settings.lyricsFontSize,
                    lyricsFontWeight = settings.lyricsFontWeight,
                    onClose = { finish() },
                    displayStyle = settings.lyricsDisplayStyle.ifEmpty { settings.displayStyle },
                    alignment = settings.aodLyricsAlignment,
                    lineMode = settings.aodLyricsLineMode,
                    backgroundEffect = settings.aodBackgroundEffect,
                    brightnessFloat = resolvedBrightness,
                    brightnessMode = settings.aodBrightnessMode,
                    isAllCaps = settings.isAllCapsLyrics,
                    showTranslationInAod = settings.showTranslationInAod,
                    showMeaningInAod = settings.showMeaningInAod
                )
            }
        }
    }
}
