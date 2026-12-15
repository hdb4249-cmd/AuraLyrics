package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.dreams.DreamService
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.LockScreenAodActivity
import com.example.data.LyricsDatabase
import com.example.data.Repository
import com.example.ui.screens.FullscreenAodScreen
import com.example.ui.theme.LYRICS_THEMES
import com.example.ui.theme.LyricsFontSpecs

/**
 * Native Android DreamService (System Screensaver / Ambient Display Service) that integrates
 * with the device's built-in Daydream / Screensaver & Ambient Display settings so synchronized
 * lyrics render natively on the lockscreen/dock/charging AOD instead of standard AOD wallpapers.
 */
class LyricsDreamService : DreamService() {

    private var lifecycleOwner: MyLifecycleOwner? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Allow user interaction (e.g., transport controls or tap-to-wake) and true fullscreen OLED
        isInteractive = true
        isFullscreen = true
        isScreenBright = false // Low-power dimmed OLED mode for real AOD screens

        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O_MR1) {
            window?.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        val dao = LyricsDatabase.getDatabase(applicationContext).lyricsDao()
        val repository = Repository(dao)
        val initialSettings = SessionStateStorage.loadAodQuickSettings(applicationContext)

        val owner = MyLifecycleOwner()
        owner.performRestore(null)
        owner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleOwner = owner

        SystemAodSyncManager.init(this)

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)

            setContent {
                val settings by repository.userSettingsFlow.collectAsState(initial = initialSettings)
                val isProActive by MediaStateHolder.isPremiumActive.collectAsState()
                val isBatterySaverOn by SystemAodSyncManager.batterySaverActiveFlow.collectAsState()
                val lyrics by MediaStateHolder.lyrics.collectAsState()
                val progress by MediaStateHolder.playbackProgress.collectAsState()
                val currentTitle by MediaStateHolder.currentTitle.collectAsState()
                val currentArtist by MediaStateHolder.currentArtist.collectAsState()
                val duration by MediaStateHolder.duration.collectAsState()
                val customFontFamily = remember(settings.selectedFont) {
                    LyricsFontSpecs.getFontFamily(settings.selectedFont)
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

                val ambientLux by SystemAodSyncManager.currentAmbientLuxFlow.collectAsState()
                val ambientLuxTier = SystemAodSyncManager.ambientLuxTier(ambientLux)

                // Brightness & Power State Synchronization
                val resolvedBrightness = remember(settings.aodBrightnessMode, settings.aodManualBrightness, ambientLuxTier) {
                    SystemAodSyncManager.resolveAodBrightness(this@LyricsDreamService, settings)
                }

                LaunchedEffect(
                    settings.aodBrightnessMode,
                    settings.aodManualBrightness,
                    isBatterySaverOn,
                    settings.aodRespectBatterySaver,
                    settings.aodRespectSystemAod,
                    ambientLuxTier
                ) {
                    val decision = SystemAodSyncManager.shouldAodLaunch(this@LyricsDreamService, settings)
                    if (!decision.canLaunch) {
                        finish()
                        return@LaunchedEffect
                    }
                    window?.let { SystemAodSyncManager.applyBrightnessToWindow(it, resolvedBrightness) }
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
                        onClose = { finish() },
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

        setContentView(composeView)
        owner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        owner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        AodLockscreenManager.setDreamServiceActive(true)
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        AodLockscreenManager.setDreamServiceActive(false)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        AodLockscreenManager.setDreamServiceActive(false)
        lifecycleOwner?.let { owner ->
            owner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            owner.clear()
        }
        lifecycleOwner = null
    }
}

/**
 * Receiver & manager that listens for hardware screen-off / lock events (`Intent.ACTION_SCREEN_OFF`)
 * when Real AOD Lockscreen Override is enabled by the user, automatically launching [LockScreenAodActivity]
 * over the lockscreen so synchronized lyrics appear instead of default AOD wallpapers.
 */
object AodLockscreenManager {
    private const val PREFS_NAME = "aod_lockscreen_prefs"
    private const val KEY_AUTO_AOD_ENABLED = "auto_aod_on_screen_off"
    private var isReceiverRegistered = false

    private val _isAutoAodTriggerEnabled = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isAutoAodTriggerEnabled = _isAutoAodTriggerEnabled

    private val _isDreamServiceActive = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isDreamServiceActive = _isDreamServiceActive

    fun setDreamServiceActive(active: Boolean) {
        _isDreamServiceActive.value = active
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null || intent?.action != Intent.ACTION_SCREEN_OFF) return
            if (!isAutoAodEnabled(context)) return

            // Safety check: Only launch AOD lockscreen if active music is actually playing!
            if (!MediaStateHolder.isPlaying.value && MediaStateHolder.currentTitle.value.isBlank()) return

            val appCtx = context.applicationContext
            SystemAodSyncManager.init(appCtx)

            // System AOD and Battery Saver synchronization check (lock-free cached read on BroadcastReceiver main thread):
            val settings = SessionStateStorage.loadAodQuickSettings(appCtx)

            val decision = SystemAodSyncManager.shouldAodLaunch(appCtx, settings)
            if (!decision.canLaunch) {
                return
            }

            // Launch AOD screen when screen turns off if overlay permission is granted or app is active
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)) {
                try {
                    val aodIntent = Intent(context, LockScreenAodActivity::class.java).apply {
                        putExtra("EXTRA_MANUAL_PREVIEW", false)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_USER_ACTION
                        )
                    }
                    context.startActivity(aodIntent)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun isAutoAodEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_AUTO_AOD_ENABLED, false)
        _isAutoAodTriggerEnabled.value = enabled
        return enabled
    }

    fun setAutoAodEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_AOD_ENABLED, enabled)
            .apply()
        _isAutoAodTriggerEnabled.value = enabled
        if (enabled) {
            ensureRegistered(appCtx)
        }
    }

    fun setAutoAodTriggerEnabled(context: Context, enabled: Boolean) {
        setAutoAodEnabled(context, enabled)
    }

    fun ensureRegistered(context: Context) {
        val appCtx = context.applicationContext
        _isAutoAodTriggerEnabled.value = isAutoAodEnabled(appCtx)
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appCtx.registerReceiver(screenOffReceiver, filter)
            }
            isReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } else true
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return isBatteryOptimizationIgnored(context)
    }

    fun openSystemDreamSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_DREAM_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            openSystemLockscreenAodSettings(context)
        }
    }

    fun openSystemLockscreenAodSettings(context: Context) {
        SystemAodSyncManager.openDeviceAodSettings(context)
    }

    fun requestIgnoreBatteryOptimizations(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                try {
                    val appSettings = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${context.packageName}")
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(appSettings)
                } catch (_: Exception) {
                }
            }
        }
    }
}
