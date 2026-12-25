package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import com.example.MainActivity
import com.example.data.LyricsDatabase
import com.example.data.UserSettingsEntity
import com.example.ui.theme.LyricsFontSpecs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun android.graphics.Bitmap?.toSafeImageBitmap(): androidx.compose.ui.graphics.ImageBitmap? {
    if (this == null || this.isRecycled || this.width <= 0 || this.height <= 0) return null
    return try {
        val safeSrc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            this.config == android.graphics.Bitmap.Config.HARDWARE
        ) {
            this.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            this
        }
        safeSrc.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

private fun Color.contrastForeground(): Color {
    val luminance = 0.299f * red + 0.587f * green + 0.114f * blue
    return if (luminance > 0.52f) Color.Black else Color.White
}

/**
 * Foreground Service running with WindowManager TYPE_APPLICATION_OVERLAY
 * to display synchronized lyrics in a high-fidelity floating HUD over other apps.
 */
class FloatingOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var composeView: ComposeView
    private lateinit var params: WindowManager.LayoutParams
    private var lockCornerView: ComposeView? = null
    private var lockCornerParams: WindowManager.LayoutParams? = null
    private var isLocked = false
    private val isLockedFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val isMinimizedFlow = kotlinx.coroutines.flow.MutableStateFlow(true)
    private val isCornerLockVisibleFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var cornerLockAutoHideJob: Job? = null
    private val collapseToBubbleTrigger = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + serviceExceptionHandler)
    private var lifecycleOwnerInstance: MyLifecycleOwner? = null

    companion object {
        private const val TAG = "FloatingOverlayService"
        const val FOREGROUND_NOTIFICATION_ID = 505
        const val CHANNEL_ID = "floating_lyrics_foreground_channel"
        const val ACTION_UNLOCK = "com.example.service.ACTION_UNLOCK"
        const val ACTION_TOGGLE_LOCK = "com.example.service.ACTION_TOGGLE_LOCK"
        const val ACTION_CLOSE = "com.example.service.ACTION_CLOSE"
        const val ACTION_PLAY_PAUSE = "com.example.service.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.service.ACTION_NEXT"
        const val ACTION_PREV = "com.example.service.ACTION_PREV"
        const val ACTION_COLLAPSE_TO_BUBBLE = "com.example.service.ACTION_COLLAPSE_TO_BUBBLE"
        const val PREFS_NAME = "floating_overlay_prefs"
        const val KEY_LOCK_HINT_COUNT = "lock_hint_count"
        const val MAX_LOCK_HINTS = 6 // Show notification 5-8 times when app is new, then cease

        internal fun computeSafeBubbleY(
            preferredY: Int,
            screenHeight: Int,
            bubbleSizePx: Int,
            minMarginPx: Int
        ): Int {
            val maxPossible = (screenHeight - bubbleSizePx).coerceAtLeast(0)
            val safeMin = minMarginPx.coerceIn(0, maxPossible)
            val safeMax = (screenHeight - bubbleSizePx - safeMin).coerceAtLeast(safeMin)
            return preferredY.coerceIn(safeMin, safeMax)
        }

        internal fun computeSafeOverlayWidthPx(
            requestedWidthDp: Float,
            density: Float,
            screenWidth: Int
        ): Int {
            val maxWidthPx = (screenWidth * 0.96f).toInt().coerceAtLeast(1)
            val minWidthPx = (240f * density).toInt().coerceAtMost(maxWidthPx)
            return (requestedWidthDp * density).toInt().coerceIn(minWidthPx, maxWidthPx)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            MediaStateHolder.setSystemOverlayRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }
        MediaStateHolder.setSystemOverlayRunning(true)
        if (::composeView.isInitialized && !composeView.isAttachedToWindow) {
            try {
                windowManager.addView(composeView, params)
            } catch (_: Exception) {}
        }
        if (intent != null) {
            when (intent.action) {
                ACTION_UNLOCK -> {
                    if (isLockedFlow.value) {
                        unlockOverlay()
                    }
                }
                ACTION_TOGGLE_LOCK -> {
                    lockOverlay()
                }
                ACTION_COLLAPSE_TO_BUBBLE -> {
                    if (isLockedFlow.value) {
                        unlockOverlay()
                    }
                    collapseToBubbleTrigger.value = System.currentTimeMillis()
                }
                ACTION_PLAY_PAUSE -> {
                    MediaStateHolder.triggerPlayPause()
                    updateForegroundNotification()
                }
                ACTION_NEXT -> {
                    MediaStateHolder.triggerNextTrack()
                }
                ACTION_PREV -> {
                    MediaStateHolder.triggerPreviousTrack()
                }
                ACTION_CLOSE -> {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        MediaStateHolder.setSystemOverlayRunning(true)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundNotification()

        val density = resources.displayMetrics.density
        val bubbleSizePx = (68 * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        // Position at right-bottom, ~2 inches (~320dp) above the bottom edge
        val twoInchesPx = (resources.displayMetrics.ydpi * 2.0f).takeIf { it in 200f..900f }?.toInt()
            ?: (320 * density).toInt()
        val initialBubbleX = (screenWidth - bubbleSizePx - (16 * density).toInt()).coerceAtLeast(0)
        val initialBubbleY = computeSafeBubbleY(
            preferredY = screenHeight - twoInchesPx - bubbleSizePx,
            screenHeight = screenHeight,
            bubbleSizePx = bubbleSizePx,
            minMarginPx = (80 * density).toInt()
        )

        composeView = ComposeView(this).apply {
            setContent {
                val lyrics by MediaStateHolder.lyrics.collectAsState()
                val progress by MediaStateHolder.playbackProgress.collectAsState()
                val currentTitle by MediaStateHolder.currentTitle.collectAsState()
                val currentArtist by MediaStateHolder.currentArtist.collectAsState()
                val isPlaying by MediaStateHolder.isPlaying.collectAsState()
                val dynamicColorVal by MediaStateHolder.extractedColor.collectAsState()
                val isLockedState by isLockedFlow.collectAsState()
                val collapseTrigger by collapseToBubbleTrigger.collectAsState()

                OverlayContent(
                    lyrics = lyrics,
                    progress = progress,
                    title = currentTitle,
                    artist = currentArtist,
                    isPlaying = isPlaying,
                    dynamicColor = Color(dynamicColorVal),
                    isLocked = isLockedState,
                    collapseTrigger = collapseTrigger,
                    onClose = { stopSelf() },
                    onLock = { lockOverlay() }
                )
            }
        }

        // Setup lifecycle hooks required by Compose in a WindowManager view
        val lifecycleOwner = MyLifecycleOwner().also { lifecycleOwnerInstance = it }
        lifecycleOwner.performRestore(null)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        composeView.setViewTreeLifecycleOwner(lifecycleOwner)
        composeView.setViewTreeViewModelStoreOwner(lifecycleOwner)
        composeView.setViewTreeSavedStateRegistryOwner(lifecycleOwner)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            bubbleSizePx,
            bubbleSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialBubbleX
            y = initialBubbleY
        }

        val addedToWindow = try {
            if (!composeView.isAttachedToWindow) {
                windowManager.addView(composeView, params)
            }
            true
        } catch (_: Exception) {
            false
        }
        if (!addedToWindow) {
            MediaStateHolder.setSystemOverlayRunning(false)
            stopSelf()
            return
        }
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        // Observe song changes to keep foreground notification updated
        serviceScope.launch {
            MediaStateHolder.currentTitle.collectLatest {
                updateForegroundNotification()
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Lyrics Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the floating lyrics overlay alive over other applications"
                setShowBadge(false)
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundNotification() {
        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "Failed to start foreground notification with special use type", t)
            try {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            } catch (fallback: Throwable) {
                android.util.Log.e(TAG, "Failed to start fallback foreground notification", fallback)
            }
        }
    }

    private fun safeUpdateViewLayout() {
        try {
            if (::windowManager.isInitialized && ::composeView.isInitialized && ::params.isInitialized && composeView.isAttachedToWindow) {
                windowManager.updateViewLayout(composeView, params)
            }
        } catch (_: Exception) {}
    }

    private fun updateForegroundNotification() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            notificationManager.notify(FOREGROUND_NOTIFICATION_ID, buildForegroundNotification())
        } catch (_: Throwable) {}
    }

    private fun buildForegroundNotification(): android.app.Notification {
        val title = MediaStateHolder.currentTitle.value.ifBlank { "AuraLyrics Active" }
        val artist = MediaStateHolder.currentArtist.value.ifBlank { "Floating over active applications" }
        val isPlaying = MediaStateHolder.isPlaying.value

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val closeIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_CLOSE
        }
        val closePendingIntent = PendingIntent.getService(
            this,
            1,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lockIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_TOGGLE_LOCK
        }
        val lockPendingIntent = PendingIntent.getService(
            this,
            2,
            lockIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_PLAY_PAUSE
        }
        val playPausePendingIntent = PendingIntent.getService(
            this,
            3,
            playPauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Floating Lyrics: $title")
            .setContentText(artist)
            .setSubText(
                when {
                    isLocked -> "Touch-Locked"
                    isMinimizedFlow.value -> "Bubble Mode"
                    else -> "Interactive"
                }
            )
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                playPausePendingIntent
            )
        if (!isMinimizedFlow.value || isLocked) {
            builder.addAction(
                if (isLocked) android.R.drawable.ic_partial_secure else android.R.drawable.ic_lock_lock,
                if (isLocked) "Unlock Input" else "Lock Touch",
                lockPendingIntent
            )
        }
        return builder
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop Overlay",
                closePendingIntent
            )
            .build()
    }

    private fun lockOverlay() {
        val newLocked = !isLockedFlow.value
        if (newLocked) {
            if (isMinimizedFlow.value) {
                Toast.makeText(this, "Tap the floating bubble to expand before locking touch", Toast.LENGTH_SHORT).show()
                return
            }
            isLocked = true
            isLockedFlow.value = true
            // True OS-level touch pass-through: touches over the transparent lyrics go straight to apps/tabs behind
            params.flags = params.flags or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            safeUpdateViewLayout()
            attachLockCornerAnchor()
            flashCornerLockBriefly(durationMs = 1500L)
        } else {
            unlockOverlay()
        }
        updateForegroundNotification()
    }

    private fun unlockOverlay() {
        isLocked = false
        isLockedFlow.value = false
        cornerLockAutoHideJob?.cancel()
        cornerLockAutoHideJob = null
        isCornerLockVisibleFlow.value = false
        detachLockCornerAnchor()
        params.flags = (params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()) or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        safeUpdateViewLayout()
        Toast.makeText(this, "Panel Unlocked", Toast.LENGTH_SHORT).show()
        updateForegroundNotification()
    }

    private fun flashCornerLockBriefly(durationMs: Long) {
        cornerLockAutoHideJob?.cancel()
        isCornerLockVisibleFlow.value = true
        cornerLockAutoHideJob = serviceScope.launch {
            kotlinx.coroutines.delay(durationMs)
            if (isLockedFlow.value) {
                isCornerLockVisibleFlow.value = false
            }
        }
    }

    private fun attachLockCornerAnchor() {
        if (!::windowManager.isInitialized || !::params.isInitialized) return
        val owner = lifecycleOwnerInstance ?: return
        val density = resources.displayMetrics.density
        val anchorSizePx = (48 * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val cornerLp = WindowManager.LayoutParams(
            anchorSizePx,
            anchorSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = params.x
            y = params.y
        }
        lockCornerParams = cornerLp

        val existing = lockCornerView
        if (existing != null) {
            try {
                if (existing.isAttachedToWindow) {
                    windowManager.updateViewLayout(existing, cornerLp)
                } else {
                    windowManager.addView(existing, cornerLp)
                }
            } catch (_: Exception) {}
            return
        }

        val cornerCompose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val isVisible by isCornerLockVisibleFlow.collectAsState()
                val dynamicColorVal by MediaStateHolder.extractedColor.collectAsState()
                val accentColor = Color(dynamicColorVal)
                val iconAlpha by animateFloatAsState(
                    targetValue = if (isVisible) 1f else 0f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    label = "corner_lock_alpha"
                )

                var tapCount by remember { mutableStateOf(0) }
                var lastTapMs by remember { mutableStateOf(0L) }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .pointerInput(isVisible) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downPos = down.position
                                val downId = down.id
                                var maxTravelSq = 0f
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == downId }
                                    if (change == null || !change.pressed) break
                                    val dx = change.position.x - downPos.x
                                    val dy = change.position.y - downPos.y
                                    maxTravelSq = kotlin.math.max(maxTravelSq, dx * dx + dy * dy)
                                }
                                val slop = viewConfiguration.touchSlop * 2.5f
                                if (maxTravelSq <= slop * slop) {
                                    val now = SystemClock.uptimeMillis()
                                    if (isVisible) {
                                        // Clicking the visible left-corner lock unlocks the panel
                                        tapCount = 0
                                        lastTapMs = 0L
                                        unlockOverlay()
                                    } else {
                                        // Invisible lock wakes up after 2 quick taps (double-tap) in the left corner
                                        if (now - lastTapMs <= 1000L) {
                                            tapCount += 1
                                        } else {
                                            tapCount = 1
                                        }
                                        lastTapMs = now
                                        if (tapCount >= 2) {
                                            tapCount = 0
                                            lastTapMs = 0L
                                            flashCornerLockBriefly(durationMs = 4500L)
                                        }
                                    }
                                }
                            }
                        }
                        .testTag("floating_corner_lock_anchor"),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .graphicsLayer(alpha = iconAlpha)
                                .clip(CircleShape)
                                .background(Color(0xDD0B0C14))
                                .border(1.5.dp, accentColor.copy(alpha = 0.9f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Tap to unlock floating lyrics panel",
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        lockCornerView = cornerCompose
        try {
            windowManager.addView(cornerCompose, cornerLp)
        } catch (_: Exception) {}
    }

    private fun detachLockCornerAnchor() {
        val view = lockCornerView ?: return
        lockCornerView = null
        lockCornerParams = null
        try {
            if (::windowManager.isInitialized && view.isAttachedToWindow) {
                windowManager.removeView(view)
            }
        } catch (_: Exception) {}
    }

    private fun removeLockNotification() {
        // Notification is maintained as persistent foreground notification
        updateForegroundNotification()
    }

    fun updateOverlayDimensions(minimized: Boolean, widthDp: Float, isSettingsOpen: Boolean) {
        val changedMinimized = isMinimizedFlow.value != minimized
        isMinimizedFlow.value = minimized
        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        if (minimized) {
            if (isLockedFlow.value) {
                unlockOverlay()
            }
            params.width = (68 * density).toInt()
            params.height = (68 * density).toInt()
        } else {
            val widthPx = computeSafeOverlayWidthPx(
                requestedWidthDp = widthDp,
                density = density,
                screenWidth = screenWidth
            )
            params.width = widthPx
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            // Keep expanded popup within horizontal screen bounds
            val maxX = (screenWidth - widthPx).coerceAtLeast(0)
            params.x = params.x.coerceIn(0, maxX)
        }
        safeUpdateViewLayout()
        if (changedMinimized) {
            updateForegroundNotification()
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::windowManager.isInitialized || !::params.isInitialized) return
        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val overlayW = if (params.width > 0) params.width else (68 * density).toInt()
        params.x = params.x.coerceIn(0, (screenWidth - overlayW).coerceAtLeast(0))
        params.y = params.y.coerceIn((16 * density).toInt(), (screenHeight - (96 * density).toInt()).coerceAtLeast((16 * density).toInt()))
        safeUpdateViewLayout()

        val cornerView = lockCornerView
        val cornerLp = lockCornerParams
        if (isLockedFlow.value && cornerView != null && cornerLp != null && cornerView.isAttachedToWindow) {
            cornerLp.x = params.x.coerceAtLeast(0)
            cornerLp.y = params.y.coerceAtLeast(0)
            try {
                windowManager.updateViewLayout(cornerView, cornerLp)
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        MediaStateHolder.setSystemOverlayRunning(false)
        cornerLockAutoHideJob?.cancel()
        cornerLockAutoHideJob = null
        detachLockCornerAnchor()
        serviceScope.coroutineContext[Job]?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        lifecycleOwnerInstance?.let { owner ->
            owner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            owner.clear()
        }
        lifecycleOwnerInstance = null
        if (::composeView.isInitialized && composeView.isAttachedToWindow) {
            try {
                windowManager.removeView(composeView)
            } catch (e: Exception) {
                // Ignore if already removed
            }
        }
    }

    @Composable
    fun OverlayContent(
        lyrics: List<com.example.data.TimedLine>,
        progress: Long,
        title: String,
        artist: String,
        isPlaying: Boolean,
        dynamicColor: Color,
        isLocked: Boolean,
        collapseTrigger: Long = 0L,
        onClose: () -> Unit,
        onLock: () -> Unit
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val dao = remember { LyricsDatabase.getDatabase(context).lyricsDao() }
        val rawUserSettingsState by dao.getUserSettings().collectAsState(initial = null)
        val userSettingsState = remember(rawUserSettingsState) { rawUserSettingsState?.sanitized() }
        val scope = rememberCoroutineScope()
        val auraColors by MediaStateHolder.auraColors.collectAsState()

        // Start minimized as the draggable floating hub button at bottom-right (2 inches above bottom)
        var isMinimized by remember { mutableStateOf(true) }
        var isSettingsOpen by remember { mutableStateOf(false) }
        var sizePreset by remember { mutableStateOf("Standard") }
        var customWidthDp by remember { mutableStateOf(340f) }
        var customLyricsHeightDp by remember { mutableStateOf(150f) }
        var savedBubbleX by remember { mutableStateOf(params.x.toFloat()) }
        var savedBubbleY by remember { mutableStateOf(params.y.toFloat()) }

        LaunchedEffect(collapseTrigger) {
            if (collapseTrigger > 0L) {
                isMinimized = true
                isSettingsOpen = false
            }
        }

        val layoutMode = userSettingsState?.lyricsLayout ?: "Vertical Scroll"
        val opacity = userSettingsState?.overlayOpacity ?: 0.65f
        val overlayFontSizeVal = userSettingsState?.overlayFontSize ?: 22f
        val overlayFontWeightStr = userSettingsState?.overlayFontWeight ?: "Bold"
        val overlayPaletteStr = userSettingsState?.overlayColorPalette ?: "Dynamic Neon"
        val overlayBgStyle = userSettingsState?.overlayBackgroundStyle ?: "Frosted Glass"
        val overlayShadowEnabled = userSettingsState?.overlayShowShadow ?: true
        val floatingAlignment = userSettingsState?.floatingAlignment ?: "Center"
        val floatingLineMode = userSettingsState?.floatingLineMode ?: "MultiLine"
        val floatingDisplayStyle = userSettingsState?.lyricsDisplayStyle ?: "Spotlight"
        val selectedFontStr = userSettingsState?.selectedFont ?: "Outfit Geometric"
        val isPremiumMediaState by MediaStateHolder.isPremiumActive.collectAsState()
        val isQaTestOverride = com.example.BuildConfig.DEBUG && remember {
            try {
                context.getSharedPreferences("lyrics_premium_prefs", Context.MODE_PRIVATE)
                    .getBoolean("qa_test_premium_override", false)
            } catch (_: Throwable) {
                false
            }
        }
        val isServicePremium = isPremiumMediaState || isQaTestOverride
        val isGhostLockEnabled = (userSettingsState?.isGhostLockEnabled ?: true) && isServicePremium
        val overlayHexColor = userSettingsState?.overlayHexColor ?: "#00F2FE"

        val hAlignment = when (floatingAlignment) {
            "Left" -> Alignment.Start
            "Right" -> Alignment.End
            else -> Alignment.CenterHorizontally
        }
        val tAlignment = when (floatingAlignment) {
            "Left" -> TextAlign.Start
            "Right" -> TextAlign.End
            else -> TextAlign.Center
        }

        val effectiveOverlayPalette = if (
            isServicePremium || com.example.firebase.PremiumCatalog.isOverlayPaletteFree(overlayPaletteStr)
        ) {
            overlayPaletteStr
        } else {
            "Diamond White"
        }

        // Resolve colors, font weight, and shadow from user customization
        val resolvedFontWeight = com.example.ui.theme.OverlayThemeConfig.resolveFontWeight(overlayFontWeightStr)
        val (rawActiveColor, paletteInactiveColor) = com.example.ui.theme.OverlayThemeConfig.resolvePaletteColors(
            effectiveOverlayPalette,
            dynamicColor,
            overlayHexColor
        )
        val paletteActiveColor = if (effectiveOverlayPalette == "Custom Hex") {
            com.example.ui.theme.OverlayThemeConfig.parseHexColor(overlayHexColor, rawActiveColor)
        } else {
            rawActiveColor
        }
        val customFontFamily = remember(userSettingsState?.selectedFont) {
            LyricsFontSpecs.getFontFamily(userSettingsState?.selectedFont ?: "Outfit Geometric")
        }

        // Keep position tracker states
        var offsetX by remember { mutableStateOf(params.x.toFloat()) }
        var offsetY by remember { mutableStateOf(params.y.toFloat()) }

        // Apply dynamic width and position changes when toggling between Bubble and Resizable Popup Window
        LaunchedEffect(isMinimized, customWidthDp, customLyricsHeightDp, isSettingsOpen) {
            val density = resources.displayMetrics.density
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            if (isMinimized) {
                params.x = savedBubbleX.roundToInt().coerceIn(0, (screenWidth - (68 * density).toInt()).coerceAtLeast(0))
                params.y = savedBubbleY.roundToInt()
                offsetX = params.x.toFloat()
                offsetY = params.y.toFloat()
            } else {
                val widthPx = computeSafeOverlayWidthPx(
                    requestedWidthDp = customWidthDp,
                    density = density,
                    screenWidth = screenWidth
                )
                val centeredX = ((screenWidth - widthPx) / 2).coerceAtLeast(0)
                if (params.x + widthPx > screenWidth) {
                    params.x = centeredX
                    offsetX = centeredX.toFloat()
                }
                val estimatedCardHeightDp = (customLyricsHeightDp + (if (isSettingsOpen) 340f else 120f)).coerceAtLeast(220f)
                val maxY = (screenHeight - (estimatedCardHeightDp * density).toInt()).coerceAtLeast((24 * density).toInt())
                params.y = params.y.coerceIn((24 * density).toInt(), maxY)
                offsetY = params.y.toFloat()
            }
            updateOverlayDimensions(isMinimized, customWidthDp, isSettingsOpen)
        }

        // Active lyric with manual sync delay correction and crash-safe indexing
        val offsetState by MediaStateHolder.lyricsOffset.collectAsState()
        val correctedProgress = progress + offsetState
        val activeIndex = remember(lyrics, correctedProgress) {
            if (lyrics.isEmpty()) -1
            else {
                val i = lyrics.indexOfLast { it.timeMs <= correctedProgress }
                if (i == -1) 0 else i.coerceIn(0, lyrics.lastIndex)
            }
        }

        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

        val textShadow = if (overlayShadowEnabled) com.example.ui.theme.OverlayThemeConfig.READABILITY_SHADOW else null

        val textStyleActive = androidx.compose.ui.text.TextStyle(
            color = paletteActiveColor,
            fontWeight = resolvedFontWeight,
            fontSize = if (isLandscape) (overlayFontSizeVal - 2).sp else overlayFontSizeVal.sp,
            fontFamily = customFontFamily,
            shadow = textShadow,
            textAlign = tAlignment
        )

        val textStyleInactive = androidx.compose.ui.text.TextStyle(
            color = paletteInactiveColor,
            fontWeight = if (resolvedFontWeight == FontWeight.Black || resolvedFontWeight == FontWeight.ExtraBold) FontWeight.Medium else FontWeight.Normal,
            fontSize = if (isLandscape) (overlayFontSizeVal - 4).sp else (overlayFontSizeVal - 2).sp,
            fontFamily = customFontFamily,
            shadow = textShadow,
            textAlign = tAlignment
        )

        if (isMinimized) {
            // Always show the floating bubble immediately when launched (even before a song is detected)
            val infiniteTransition = rememberInfiniteTransition(label = "bubble_glow")
            val glowAlpha by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha"
            )
            val glowScale by infiniteTransition.animateFloat(
                initialValue = 0.95f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = EaseInOutQuad),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "scale"
            )

            val durationVal = MediaStateHolder.duration.collectAsState().value
            val progressFraction = if (durationVal > 0) progress.toFloat() / durationVal else 0f
            val artBitmapVal by MediaStateHolder.albumArtBitmap.collectAsState()
            val artUrlVal by MediaStateHolder.albumArtUrl.collectAsState()

            val screenWidthPx = resources.displayMetrics.widthPixels.toFloat()
            val screenHeightPx = resources.displayMetrics.heightPixels.toFloat()
            val isInBottomCenterDismissZone = remember(offsetX, offsetY, screenWidthPx, screenHeightPx) {
                offsetY > screenHeightPx * 0.70f &&
                    offsetX in (screenWidthPx * 0.10f)..(screenWidthPx * 0.90f)
            }

            Box(
                modifier = Modifier
                    .size(68.dp)
                    .graphicsLayer(scaleX = glowScale, scaleY = glowScale)
                    .pointerInput(isMinimized) {
                        detectDragGestures(
                            onDragEnd = {
                                val sw = resources.displayMetrics.widthPixels.toFloat()
                                val sh = resources.displayMetrics.heightPixels.toFloat()
                                if (offsetY > sh * 0.70f && offsetX in (sw * 0.10f)..(sw * 0.90f)) {
                                    Toast.makeText(context, "Floating lyrics closed", Toast.LENGTH_SHORT).show()
                                    onClose()
                                }
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            offsetX += dragAmount.x
                            offsetY += dragAmount.y

                            val density = resources.displayMetrics.density
                            val currentWidth = (68 * density).toInt()
                            val maxDragX = (resources.displayMetrics.widthPixels - currentWidth).toFloat().coerceAtLeast(0f)
                            val maxDragY = (resources.displayMetrics.heightPixels - currentWidth).toFloat().coerceAtLeast(0f)

                            offsetX = offsetX.coerceIn(0f, maxDragX)
                            offsetY = offsetY.coerceIn(0f, maxDragY)
                            savedBubbleX = offsetX
                            savedBubbleY = offsetY

                            params.x = offsetX.roundToInt()
                            params.y = offsetY.roundToInt()
                            safeUpdateViewLayout()
                        }
                    }
                    .clip(CircleShape)
                    .background(if (isInBottomCenterDismissZone) Color(0xCCFF3B5C) else Color(0xE60A0A0F))
                    .border(
                        2.dp,
                        if (isInBottomCenterDismissZone) Color.White else dynamicColor.copy(alpha = 0.85f),
                        CircleShape
                    )
                    .clickable { isMinimized = false }
                    .padding(4.dp)
                    .testTag("system_floating_bubble"),
                contentAlignment = Alignment.Center
            ) {
                // Outer glow halo and progress outline tracking song playback progress
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            // Subtle background glow
                            drawCircle(
                                color = dynamicColor.copy(alpha = 0.22f * glowAlpha),
                                radius = size.minDimension / 2f
                            )
                            // Track circle
                            drawArc(
                                color = Color.White.copy(alpha = 0.15f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.dp.toPx()
                                )
                            )
                            // Progress arc
                            drawArc(
                                color = dynamicColor,
                                startAngle = -90f,
                                sweepAngle = if (progressFraction > 0f) 360f * progressFraction else 90f,
                                useCenter = false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.dp.toPx(),
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            )
                        }
                )

                val safeBmp = remember(artBitmapVal) { artBitmapVal.toSafeImageBitmap() }
                var bubbleArtFailed by remember(artUrlVal) { mutableStateOf(false) }
                val hasValidHttpArtUrl = artUrlVal.startsWith("http://", ignoreCase = true) ||
                    artUrlVal.startsWith("https://", ignoreCase = true)
                if (isInBottomCenterDismissZone) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Release to close",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                } else if (safeBmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = safeBmp,
                        contentDescription = "Album Art",
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                } else if (hasValidHttpArtUrl && !bubbleArtFailed) {
                    val bubbleArtRequest = remember(artUrlVal) {
                        coil.request.ImageRequest.Builder(context)
                            .data(artUrlVal)
                            .allowHardware(false)
                            .build()
                    }
                    coil.compose.AsyncImage(
                        model = bubbleArtRequest,
                        contentDescription = "Album Art",
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        onSuccess = { successState ->
                            val drawable = successState.result.drawable
                            if (drawable is android.graphics.drawable.BitmapDrawable) {
                                MediaStateHolder.processAlbumArtBitmap(drawable.bitmap)
                            }
                        },
                        onError = {
                            bubbleArtFailed = true
                            MediaStateHolder.refreshTrackCoverArtIfFailed(artUrlVal)
                        }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        com.example.ui.components.AppLogoIcon(size = 24.dp, showGlow = false)
                        Text(
                            text = "LYRICS",
                            fontSize = 7.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = dynamicColor,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
        } else {
            val dynamicSecondary by MediaStateHolder.dynamicSecondaryColor.collectAsState()
            val resolvedSecondary = if (dynamicSecondary != Color.Unspecified) dynamicSecondary else dynamicColor.copy(alpha = 0.7f)

            // Highly Polished Glassmorphic Resizable Overlay Card with Dynamic Multi-Color Theme
            val dynamicOverlayGradient = remember(auraColors, dynamicColor, resolvedSecondary) {
                if (auraColors.size >= 2) {
                    Brush.linearGradient(
                        colors = listOf(
                            dynamicColor.copy(alpha = 0.9f),
                            resolvedSecondary.copy(alpha = 0.75f),
                            auraColors[0].copy(alpha = 0.8f)
                        )
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            dynamicColor,
                            resolvedSecondary,
                            dynamicColor.copy(alpha = 0.7f)
                        )
                    )
                }
            }

            // When locked, the floating panel is ALWAYS 100% transparent with exact unchanged lyric colors,
            // and FLAG_NOT_TOUCHABLE routes all touches directly through to apps/tabs behind it.
            val isLockedPanelInvisible = isLocked
            val effectiveActiveColor = paletteActiveColor

            val cardBorder = remember(overlayBgStyle, effectiveActiveColor, dynamicOverlayGradient, isLockedPanelInvisible) {
                if (isLockedPanelInvisible) {
                    BorderStroke(0.dp, Color.Transparent)
                } else {
                    when (overlayBgStyle) {
                        "Deep Obsidian" -> BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        "High Contrast Outline" -> BorderStroke(2.dp, dynamicColor)
                        "Minimal Edge" -> BorderStroke(0.5.dp, Color.White.copy(alpha = 0.1f))
                        else -> BorderStroke(1.5.dp, dynamicOverlayGradient)
                    }
                }
            }

            val cardContainerColor = remember(overlayBgStyle, opacity, isLockedPanelInvisible) {
                if (isLockedPanelInvisible) {
                    Color.Transparent
                } else {
                    when (overlayBgStyle) {
                        "Deep Obsidian" -> Color(0xFF000000).copy(alpha = (opacity + 0.15f).coerceAtMost(1f))
                        "High Contrast Outline" -> Color(0xFF050505).copy(alpha = opacity)
                        "Minimal Edge" -> Color(0xFF000000).copy(alpha = (opacity * 0.75f).coerceIn(0.1f, 1f))
                        else -> Color(0xF2090A12).copy(alpha = opacity)
                    }
                }
            }

            val isPlayingState = isPlaying
            val infinitePulse = rememberInfiniteTransition(label = "pulse")
            val playIndicatorPulse by infinitePulse.animateFloat(
                initialValue = 0.5f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1000, easing = EaseInOutQuad),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "play_pulse"
            )

            val useNativeScriptState by MediaStateHolder.useNativeScript.collectAsState()
            val showMeaningState by MediaStateHolder.showMeaning.collectAsState()
            val showTranslationState by MediaStateHolder.showTranslation.collectAsState()
            val isWordSyncEnabled by MediaStateHolder.isWordByWordSync.collectAsState()
            val hasOverlaySongWordSync = remember(lyrics) { lyrics.any { it.words.isNotEmpty() } }
            val isOverlayWordSyncUnavailable = lyrics.isNotEmpty() && !hasOverlaySongWordSync
            val effectiveWordSync = isWordSyncEnabled && isServicePremium && hasOverlaySongWordSync
            var overlayLockTapCount by remember(title, artist) { mutableStateOf(0) }
            var lastOverlayLockTapMs by remember(title, artist) { mutableStateOf(0L) }
            val effectiveShowTranslation = showTranslationState || (userSettingsState?.showTranslation == true)

            val dragModifier = if (!isLocked) {
                Modifier.pointerInput(isMinimized, customWidthDp) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y

                        val density = resources.displayMetrics.density
                        val currentWidth = (customWidthDp * density).toInt()

                        val maxDragX = (resources.displayMetrics.widthPixels - currentWidth).toFloat().coerceAtLeast(0f)
                        val maxDragY = (resources.displayMetrics.heightPixels - 180).toFloat().coerceAtLeast(0f)

                        offsetX = offsetX.coerceIn(0f, maxDragX)
                        offsetY = offsetY.coerceIn(0f, maxDragY)

                        params.x = offsetX.roundToInt()
                        params.y = offsetY.roundToInt()
                        safeUpdateViewLayout()
                    }
                }
            } else {
                Modifier
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(dragModifier),
                shape = RoundedCornerShape(20.dp),
                border = cardBorder,
                colors = CardDefaults.cardColors(
                    containerColor = cardContainerColor
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = if (isLockedPanelInvisible) 2.dp else 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!isLocked) {
                        // Modern handle indicator
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.2f), CircleShape)
                        )
                        
                        Spacer(modifier = Modifier.height(6.dp))

                        // Header Navigation Bar with Always-Responsive Lock/Unlock Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onLock,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("floating_overlay_lock_btn")
                            ) {
                                Icon(
                                    imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = if (isLocked) "Unlock floating overlay" else "Lock floating overlay",
                                    tint = if (isLocked) Color(0xFFFFB74D) else Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (isLocked) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Locked",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFFFB74D)
                                )
                            }
                            
                            Spacer(modifier = Modifier.width(4.dp))
                            
                            // Pulse dot matching audio playing state
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(
                                        color = if (isPlayingState) paletteActiveColor.copy(alpha = playIndicatorPulse) else Color.Gray,
                                        shape = CircleShape
                                    )
                            )
                        }

                        // Scrolling Metadata Information with App Logo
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
                            IconButton(onClick = { isMinimized = true }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Minimize,
                                    contentDescription = "Minimize",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(onClick = { isSettingsOpen = !isSettingsOpen }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Overlay appearance settings",
                                    tint = if (isSettingsOpen) paletteActiveColor else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    // Expandable scrollable quick options drawer
                    AnimatedVisibility(
                        visible = isSettingsOpen,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val ctrlFg = paletteActiveColor.contrastForeground()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 6.dp)
                                .heightIn(max = 240.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.78f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "PANEL OPTIONS",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = paletteActiveColor,
                                    letterSpacing = 1.4.sp
                                )
                                Text(
                                    text = "${customWidthDp.toInt()}×${customLyricsHeightDp.toInt()}dp",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            // 1. WINDOW SIZE PRESETS (Full-width non-crowded segmented row)
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("Window Size", fontSize = 10.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("Compact", "Standard", "Wide").forEach { preset ->
                                        val isSelected = sizePreset == preset
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) paletteActiveColor else Color.White.copy(alpha = 0.08f))
                                                .clickable {
                                                    sizePreset = preset
                                                    when (preset) {
                                                        "Compact" -> {
                                                            customWidthDp = 280f
                                                            customLyricsHeightDp = 115f
                                                        }
                                                        "Standard" -> {
                                                            customWidthDp = 340f
                                                            customLyricsHeightDp = 155f
                                                        }
                                                        "Wide" -> {
                                                            customWidthDp = 400f
                                                            customLyricsHeightDp = 220f
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = preset,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) ctrlFg else Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            // 2. LINE MODE & ALIGNMENT
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Lyrics Mode & Alignment", fontSize = 10.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("MultiLine" to "Multi-Line", "MonoLine" to "Single Line").forEach { (modeVal, label) ->
                                        val isSelected = floatingLineMode.equals(modeVal, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) paletteActiveColor else Color.White.copy(alpha = 0.08f))
                                                .clickable {
                                                    scope.launch(Dispatchers.IO) {
                                                        val current = userSettingsState ?: UserSettingsEntity()
                                                        dao.saveUserSettings(current.copy(floatingLineMode = modeVal))
                                                    }
                                                }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) ctrlFg else Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("Left", "Center", "Right").forEach { alignVal ->
                                        val isSelected = floatingAlignment.equals(alignVal, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) paletteActiveColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                                                .border(1.dp, if (isSelected) paletteActiveColor else Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                                .clickable {
                                                    scope.launch(Dispatchers.IO) {
                                                        val current = userSettingsState ?: UserSettingsEntity()
                                                        dao.saveUserSettings(current.copy(floatingAlignment = alignVal))
                                                    }
                                                }
                                                .padding(horizontal = 6.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = alignVal,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) paletteActiveColor else Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            // 3. TEXT SIZE & GHOST-LOCK TOGGLE
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Size", fontSize = 9.5.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.10f))
                                                .clickable {
                                                    val next = (overlayFontSizeVal - 2f).coerceIn(14f, 32f)
                                                    scope.launch(Dispatchers.IO) {
                                                        val current = userSettingsState ?: UserSettingsEntity()
                                                        dao.saveUserSettings(current.copy(overlayFontSize = next))
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("-", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                        Text("${overlayFontSizeVal.toInt()}sp", fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.10f))
                                                .clickable {
                                                    val next = (overlayFontSizeVal + 2f).coerceIn(14f, 32f)
                                                    scope.launch(Dispatchers.IO) {
                                                        val current = userSettingsState ?: UserSettingsEntity()
                                                        dao.saveUserSettings(current.copy(overlayFontSize = next))
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("+", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isGhostLockEnabled) paletteActiveColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                        .border(1.dp, if (isGhostLockEnabled) paletteActiveColor else Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (!isServicePremium) {
                                                Toast.makeText(
                                                    context,
                                                    "AuraLyrics Pro required for Ghost-Lock Mode. Sign in or enable QA Test Mode in Settings.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                scope.launch(Dispatchers.IO) {
                                                    val current = userSettingsState ?: UserSettingsEntity()
                                                    dao.saveUserSettings(current.copy(isGhostLockEnabled = !isGhostLockEnabled))
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VisibilityOff,
                                        contentDescription = "Ghost Lock",
                                        tint = if (isGhostLockEnabled) paletteActiveColor else Color.LightGray,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isGhostLockEnabled) "Ghost On" else "Ghost Off",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isGhostLockEnabled) paletteActiveColor else Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // 4. OPACITY SLIDER
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Panel Opacity", fontSize = 10.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${(opacity.coerceIn(0.2f, 0.95f) * 100).toInt()}%",
                                        fontSize = 10.sp,
                                        color = paletteActiveColor,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Slider(
                                    value = opacity.coerceIn(0.2f, 0.95f),
                                    onValueChange = { newVal ->
                                        scope.launch(Dispatchers.IO) {
                                            val current = userSettingsState ?: UserSettingsEntity()
                                            dao.saveUserSettings(current.copy(overlayOpacity = newVal.coerceIn(0.2f, 0.95f)))
                                        }
                                    },
                                    valueRange = 0.2f..0.95f,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = paletteActiveColor,
                                        activeTrackColor = paletteActiveColor,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                                    )
                                )
                            }

                            // 5. SYNC OFFSET ADJUSTMENT
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sync Offset",
                                        fontSize = 10.sp,
                                        color = Color.LightGray,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val textOffset = if (offsetState == 0L) "0ms" else String.format(java.util.Locale.getDefault(), "%+dms", offsetState)
                                        Text(
                                            text = textOffset,
                                            color = if (offsetState != 0L) paletteActiveColor else Color.White,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(end = if (offsetState != 0L) 4.dp else 0.dp)
                                        )
                                        if (offsetState != 0L) {
                                            IconButton(
                                                onClick = { MediaStateHolder.resetLyricsOffset() },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = "Reset offset",
                                                    tint = paletteActiveColor,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf(-500L to "-500ms", -100L to "-100ms", -50L to "-50ms").forEach { (delta, label) ->
                                        Button(
                                            onClick = { MediaStateHolder.adjustLyricsOffset(delta) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = 32.dp)
                                        ) {
                                            Text(label, fontSize = 10.sp, color = Color.White, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf(50L to "+50ms", 100L to "+100ms", 500L to "+500ms").forEach { (delta, label) ->
                                        Button(
                                            onClick = { MediaStateHolder.adjustLyricsOffset(delta) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = 32.dp)
                                        ) {
                                            Text(label, fontSize = 10.sp, color = Color.White, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                Slider(
                                    value = offsetState.toFloat().coerceIn(-3000f, 3000f),
                                    onValueChange = { MediaStateHolder.setLyricsOffset(it.toLong()) },
                                    valueRange = -3000f..3000f,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = paletteActiveColor,
                                        activeTrackColor = paletteActiveColor,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // QUICK SHORTCUTS BAR: Romanize • Translate • Meaning

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Romanize Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (!useNativeScriptState) Color(0xFF8B93FF).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (!useNativeScriptState) Color(0xFF8B93FF) else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable { MediaStateHolder.toggleUseNativeScript() }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (useNativeScriptState) "देव" else "Eng",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = paletteActiveColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (useNativeScriptState) "Romanize" else "Romanized",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // 2. Translate Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (effectiveShowTranslation) paletteActiveColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (effectiveShowTranslation) paletteActiveColor else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    val next = !effectiveShowTranslation
                                    MediaStateHolder.setShowTranslation(next)
                                    userSettingsState?.let { currentSettings ->
                                        scope.launch(Dispatchers.IO) {
                                            dao.saveUserSettings(currentSettings.copy(showTranslation = next))
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = "Translate",
                                tint = if (effectiveShowTranslation) paletteActiveColor else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Translate",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (effectiveShowTranslation) paletteActiveColor else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // 3. Context / Meaning Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (showMeaningState) paletteActiveColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (showMeaningState) paletteActiveColor else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    val next = !showMeaningState
                                    MediaStateHolder.setShowMeaning(next)
                                    userSettingsState?.let { currentSettings ->
                                        scope.launch(Dispatchers.IO) {
                                            dao.saveUserSettings(currentSettings.copy(showMeaning = next))
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Context & Meaning",
                                tint = if (showMeaningState) paletteActiveColor else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Context",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (showMeaningState) paletteActiveColor else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Word-by-Word Karaoke Sync Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (effectiveWordSync) paletteActiveColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (effectiveWordSync) paletteActiveColor else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    if (isOverlayWordSyncUnavailable || lyrics.isEmpty()) {
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - lastOverlayLockTapMs <= 1800L) {
                                            overlayLockTapCount += 1
                                        } else {
                                            overlayLockTapCount = 1
                                        }
                                        lastOverlayLockTapMs = now
                                        if (overlayLockTapCount >= 2) {
                                            overlayLockTapCount = 0
                                            Toast.makeText(
                                                context,
                                                "Word sync unavailable for this song • Playing in Line Sync",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    } else if (!isServicePremium) {
                                        Toast.makeText(
                                            context,
                                            "AuraLyrics Pro required for Word-by-Word Sync. Enable QA Test Mode in Settings.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        val next = !isWordSyncEnabled
                                        MediaStateHolder.setWordByWordSync(next)
                                        userSettingsState?.let { currentSettings ->
                                            scope.launch(Dispatchers.IO) {
                                                dao.saveUserSettings(currentSettings.copy(isWordByWordSyncEnabled = next))
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (!isServicePremium || isOverlayWordSyncUnavailable) Icons.Default.Lock else Icons.Default.SpatialAudio,
                                contentDescription = "Word Karaoke",
                                tint = if (effectiveWordSync) paletteActiveColor else Color.White.copy(alpha = 0.75f),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (effectiveWordSync) "Word Sync" else "Line Sync",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (effectiveWordSync) paletteActiveColor else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Re-Search Lyrics Shortcut Pill (Incorrect lyrics? Search again)
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.dp, paletteActiveColor.copy(alpha = 0.6f), RoundedCornerShape(50))
                                .clickable {
                                    MediaStateHolder.reSearchLyrics()
                                    Toast.makeText(context, "Re-searching synchronized lyrics...", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Re-Search Lyrics",
                                tint = paletteActiveColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Re-Search",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Refresh Lyrics Shortcut Pill
                        Row(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        val songKey = "${MediaStateHolder.currentArtist.value.trim().lowercase()} - ${MediaStateHolder.currentTitle.value.trim().lowercase()}"
                                        try {
                                            dao.deleteCachedLyrics(songKey)
                                        } catch (_: Exception) {}
                                        MediaNotificationListener.ensureConnectedAndRefresh(context)
                                        MediaStateHolder.forceRefreshLyrics()
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(context, "Refreshing synchronized lyrics...", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Lyrics",
                                tint = paletteActiveColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Refresh",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    }

                    // Real-time Lyrics Content Display Panel (Spotify / Apple ExtraBold High-Contrast Style)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (lyrics.isEmpty()) {
                        val isCapturingAudio by AudioCaptureService.isCapturing.collectAsState()
                        val captureStatusMsg by AudioCaptureService.captureStatusText.collectAsState()
                        val captureErrorMsg by AudioCaptureService.terminalError.collectAsState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when {
                                    isCapturingAudio -> captureStatusMsg.ifBlank { "Listening to audio around you..." }
                                    !captureErrorMsg.isNullOrBlank() -> captureErrorMsg!!
                                    else -> "No active lyrics sync detected yet.\nPlay a song or tap below to detect or re-search!"
                                },
                                color = if (!isCapturingAudio && !captureErrorMsg.isNullOrBlank()) Color(0xFFFFAB91) else Color.White.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center,
                                fontSize = 11.sp,
                                style = TextStyle(shadow = textShadow)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Solution 1: Acoustic Audio Radar Button (with runtime mic permission guard)
                                val identifierFg = paletteActiveColor.contrastForeground()
                                Button(
                                    enabled = !isLocked,
                                    onClick = {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            android.Manifest.permission.RECORD_AUDIO
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            MediaNotificationListener.ensureConnectedAndRefresh(context)
                                            AudioCaptureService.startCapture(context)
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "Microphone permission required for Song Identifier. Open AuraLyrics to grant.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = paletteActiveColor,
                                        contentColor = identifierFg
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = "Song Identifier", tint = identifierFg, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isCapturingAudio) "Listening..." else "Song Identifier",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = identifierFg,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                // Solution 2: Re-Search Lyrics Button (Search again if incorrect/missing)
                                OutlinedButton(
                                    enabled = !isLocked,
                                    onClick = {
                                        MediaNotificationListener.ensureConnectedAndRefresh(context)
                                        MediaStateHolder.reSearchLyrics()
                                        Toast.makeText(context, "Searching alternate lyrics...", Toast.LENGTH_SHORT).show()
                                    },
                                    border = BorderStroke(1.dp, paletteActiveColor.copy(alpha = 0.85f)),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = paletteActiveColor.copy(alpha = 0.15f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = "Re-Search Lyrics", tint = paletteActiveColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Re-Search",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    enabled = !isLocked,
                                    onClick = {
                                        MediaNotificationListener.ensureConnectedAndRefresh(context)
                                    },
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Sync",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        val listHeight = if (isLandscape) (customLyricsHeightDp * 0.65f).coerceIn(70f, 220f).dp else customLyricsHeightDp.dp
                        if (floatingLineMode == "MonoLine" || floatingDisplayStyle == "Mono Line") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(listHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = activeIndex,
                                    contentAlignment = Alignment.Center,
                                    transitionSpec = {
                                        (fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                                         slideInVertically(animationSpec = tween(450, easing = FastOutSlowInEasing)) { it / 8 })
                                            .togetherWith(
                                                fadeOut(animationSpec = tween(350, easing = FastOutSlowInEasing)) +
                                                slideOutVertically(animationSpec = tween(350, easing = FastOutSlowInEasing)) { -it / 8 }
                                            )
                                    },
                                    label = "overlay_single_line_crossfade",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                ) { targetIdx ->
                                val isCaps = userSettingsState?.isAllCapsLyrics == true || floatingDisplayStyle.equals("ALL CAPS", ignoreCase = true)
                                val activeLineObj = lyrics.getOrNull(targetIdx)
                                val rawText = activeLineObj?.text ?: ""
                                val rawRomanization = activeLineObj?.romanization ?: ""
                                val rawTranslation = activeLineObj?.translation ?: ""
                                val rawMeaning = activeLineObj?.meaning ?: ""

                                val activeRomanization = if (isCaps) rawRomanization.uppercase(java.util.Locale.getDefault()) else rawRomanization
                                val activeTextRaw = if (!useNativeScriptState && rawRomanization.isNotBlank()) rawRomanization else rawText
                                val activeText = if (isCaps) activeTextRaw.uppercase(java.util.Locale.getDefault()) else activeTextRaw
                                val activeTranslation = if (isCaps) rawTranslation.uppercase(java.util.Locale.getDefault()) else rawTranslation
                                val activeMeaning = if (isCaps) rawMeaning.uppercase(java.util.Locale.getDefault()) else rawMeaning

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = hAlignment
                                ) {
                                    if (useNativeScriptState && activeRomanization.isNotBlank() && activeRomanization != activeText) {
                                        Text(
                                            text = activeRomanization,
                                            textAlign = tAlignment,
                                            fontSize = (overlayFontSizeVal * 0.72f).coerceAtLeast(10f).sp,
                                            color = effectiveActiveColor.copy(alpha = 0.8f),
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = customFontFamily,
                                            style = TextStyle(shadow = textShadow),
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
                                        )
                                    }

                                    val lineToShow = if (floatingDisplayStyle == "Typewriter") {
                                        val timeSinceStart = (correctedProgress - (activeLineObj?.timeMs ?: 0L)).coerceAtLeast(0)
                                        val charsToShow = (timeSinceStart / 35f).toInt().coerceIn(0, activeText.length)
                                        activeText.take(charsToShow).ifEmpty { "♪" }
                                    } else {
                                        activeText
                                    }

                                    Text(
                                        text = lineToShow,
                                        textAlign = tAlignment,
                                        style = textStyleActive.copy(
                                            color = effectiveActiveColor,
                                            fontWeight = resolvedFontWeight,
                                            fontSize = (overlayFontSizeVal + 2f).sp
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (effectiveShowTranslation && activeTranslation.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        val formattedTrans = if (isCaps) activeTranslation.uppercase(java.util.Locale.getDefault()) else activeTranslation
                                        Text(
                                            text = "“$formattedTrans”",
                                            textAlign = tAlignment,
                                            fontSize = (overlayFontSizeVal * 0.78f).coerceAtLeast(10f).sp,
                                            color = Color(0xFFFFD54F).copy(alpha = 0.92f),
                                            fontWeight = FontWeight.Medium,
                                            fontStyle = FontStyle.Italic,
                                            fontFamily = customFontFamily,
                                            style = TextStyle(shadow = textShadow),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(paletteActiveColor.copy(alpha = 0.08f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }

                                    if (showMeaningState && activeMeaning.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val formattedMeaning = if (isCaps) activeMeaning.uppercase(java.util.Locale.getDefault()) else activeMeaning
                                        Text(
                                            text = formattedMeaning,
                                            fontSize = 10.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = paletteActiveColor.copy(alpha = 0.9f),
                                            lineHeight = 13.sp,
                                            fontFamily = customFontFamily,
                                            textAlign = tAlignment,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                            }
                        } else {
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
                                lyrics.size,
                                isUserInteracting,
                                activeItemSizePx,
                                viewportHeightPx,
                                beforePaddingPx,
                                isLocked,
                                isSettingsOpen,
                                customLyricsHeightDp,
                                floatingLineMode,
                                effectiveShowTranslation,
                                showMeaningState
                            ) {
                                if (lyrics.isNotEmpty() && activeIndex in lyrics.indices && !isUserInteracting && viewportHeightPx > 0) {
                                    try {
                                        val maxIdx = (lyrics.size - 1).coerceAtLeast(0)
                                        val targetIdx = activeIndex.coerceIn(0, maxIdx)
                                        val itemInfo = listState.layoutInfo.visibleItemsInfo.find { it.index == targetIdx }
                                        val itemSizePx = itemInfo?.size ?: with(density) { 40.dp.roundToPx() }
                                        val resolvedBeforePad = if (beforePaddingPx > 0) beforePaddingPx else viewportHeightPx / 2
                                        val scrollOffset = com.example.ui.components.computeCenterScrollOffsetPx(
                                            viewportHeightPx = viewportHeightPx,
                                            beforeContentPaddingPx = resolvedBeforePad,
                                            itemSizePx = itemSizePx
                                        )
                                        if (kotlin.math.abs(targetIdx - listState.firstVisibleItemIndex) > 6) {
                                            listState.scrollToItem(targetIdx, scrollOffset)
                                        } else {
                                            listState.animateScrollToItem(targetIdx, scrollOffset)
                                        }
                                    } catch (_: Throwable) {}
                                }
                            }

                            // Spotify / Apple Music Style High-Contrast Synced Lyrics Stage
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(listHeight)
                            ) {
                                val verticalCenterPad = com.example.ui.components.computeLyricsCenterContentPaddingDp(maxHeight)
                                LazyColumn(
                                    state = listState,
                                    userScrollEnabled = !isLocked,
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
                                    horizontalAlignment = hAlignment,
                                    contentPadding = PaddingValues(vertical = verticalCenterPad)
                                ) {
                                itemsIndexed(
                                    items = lyrics,
                                    key = { idx, line -> "${idx}_${line.timeMs}_${line.text.hashCode()}" }
                                ) { idx, line ->
                                    val isActive = idx == activeIndex
                                    val animatedColor by animateColorAsState(
                                        targetValue = if (isActive) effectiveActiveColor else paletteInactiveColor.copy(alpha = 0.45f),
                                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                                        label = "line_color"
                                    )
                                    val animatedAlpha by animateFloatAsState(
                                        targetValue = if (isActive) 1.0f else 0.45f,
                                        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
                                        label = "line_alpha"
                                    )
                                    val animatedScale by animateFloatAsState(
                                        targetValue = if (isActive) 1.04f else 1.0f,
                                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                        label = "line_scale"
                                    )

                                    val animatedBgColor by animateColorAsState(
                                        targetValue = if (isActive) effectiveActiveColor.copy(alpha = 0.14f) else Color.Transparent,
                                        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                                        label = "line_bg_color"
                                    )

                                    val isAllCaps = (userSettingsState?.isAllCapsLyrics == true) || floatingDisplayStyle.equals("ALL CAPS", ignoreCase = true)
                                    val rawLineText = if (!useNativeScriptState && line.romanization.isNotBlank()) {
                                        line.romanization
                                    } else {
                                        line.text
                                    }
                                    val lineDisplayText = if (isAllCaps) rawLineText.uppercase(java.util.Locale.getDefault()) else rawLineText

                                    // Clickable lyric card to sync timing mismatch by selecting line according to the song played
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer(scaleX = animatedScale, scaleY = animatedScale, alpha = animatedAlpha)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isLockedPanelInvisible) Color.Transparent else animatedBgColor)
                                            .clickable(enabled = !isLocked) {
                                                isUserInteracting = false
                                                val isExt = MediaStateHolder.isExternalStandaloneMode()
                                                MediaStateHolder.syncToLine(line.timeMs)
                                                val secs = line.timeMs / 1000L
                                                val timeFmt = "%d:%02d".format(secs / 60L, secs % 60L)
                                                Toast.makeText(
                                                    context,
                                                    if (isExt) "Jumped & playing from $timeFmt" else "Synced lyrics to line ($timeFmt)",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            .padding(vertical = 5.dp, horizontal = 8.dp),
                                        horizontalAlignment = hAlignment
                                    ) {
                                        if (useNativeScriptState && line.romanization.isNotBlank() && line.romanization != line.text && isActive) {
                                            Text(
                                                text = if (isAllCaps) line.romanization.uppercase(java.util.Locale.getDefault()) else line.romanization,
                                                fontSize = (overlayFontSizeVal * 0.72f).coerceAtLeast(10f).sp,
                                                color = effectiveActiveColor.copy(alpha = 0.85f),
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = customFontFamily,
                                                textAlign = tAlignment,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }

                                        if (isActive && effectiveWordSync) {
                                            com.example.ui.components.WordByWordLyricLine(
                                                line = line,
                                                displayText = lineDisplayText,
                                                currentProgressMs = correctedProgress,
                                                isActive = true,
                                                isWordSyncEnabled = true,
                                                primaryColor = effectiveActiveColor,
                                                secondaryColor = Color.White,
                                                fontSize = (overlayFontSizeVal + 2f).sp,
                                                fontWeight = resolvedFontWeight,
                                                fontFamily = customFontFamily,
                                                textAlign = tAlignment,
                                                isAllCaps = isAllCaps,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            Text(
                                                text = lineDisplayText,
                                                style = if (isActive) {
                                                    textStyleActive.copy(
                                                        color = animatedColor,
                                                        fontWeight = resolvedFontWeight,
                                                        fontSize = (overlayFontSizeVal + 2f).sp
                                                    )
                                                } else {
                                                    textStyleInactive.copy(
                                                        color = animatedColor
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                textAlign = tAlignment
                                            )
                                        }

                                        if (effectiveShowTranslation && isActive && line.translation.isNotBlank()) {
                                            val rawTrans = line.translation
                                            val formattedTrans = if (isAllCaps) rawTrans.uppercase(java.util.Locale.getDefault()) else rawTrans
                                            Text(
                                                text = "“$formattedTrans”",
                                                fontSize = (overlayFontSizeVal * 0.76f).coerceAtLeast(10f).sp,
                                                color = Color(0xFFFFD54F).copy(alpha = 0.92f),
                                                fontStyle = FontStyle.Italic,
                                                fontWeight = FontWeight.Medium,
                                                fontFamily = customFontFamily,
                                                textAlign = tAlignment,
                                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                            )
                                        }

                                        if (showMeaningState && isActive && line.meaning.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            val rawMeaning = line.meaning
                                            val formattedMeaning = if (isAllCaps) rawMeaning.uppercase(java.util.Locale.getDefault()) else rawMeaning
                                            Text(
                                                text = formattedMeaning,
                                                fontSize = 10.sp,
                                                fontStyle = FontStyle.Italic,
                                                color = paletteActiveColor.copy(alpha = 0.9f),
                                                lineHeight = 13.sp,
                                                fontFamily = customFontFamily,
                                                textAlign = tAlignment,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                    }

                    if (!isLocked) {
                        Spacer(modifier = Modifier.height(8.dp))

                        // Passive Sync Progress Indicator + Corner Resize Grip (No Play/Pause/Skip or Seek Slider)
                        val durationVal = MediaStateHolder.duration.collectAsState().value
                        val progressFraction = if (durationVal > 0) (progress.toFloat() / durationVal).coerceIn(0f, 1f) else 0f

                        fun formatTimeMs(ms: Long): String {
                            val totalSecs = (ms / 1000L).coerceAtLeast(0L)
                            val mins = totalSecs / 60
                            val secs = totalSecs % 60
                            return String.format("%02d:%02d", mins, secs)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTimeMs(progress),
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                fontWeight = FontWeight.SemiBold
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFraction)
                                        .fillMaxHeight()
                                        .background(dynamicColor, CircleShape)
                                )
                            }

                            Text(
                                text = formatTimeMs(durationVal),
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                fontWeight = FontWeight.SemiBold
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            // Interactive 2D Corner Resize Grip (Drag to resize Width & Height freely)
                            val densityVal = resources.displayMetrics.density
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(paletteActiveColor.copy(alpha = 0.14f))
                                    .border(1.dp, paletteActiveColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            sizePreset = "Custom"
                                            val deltaWidthDp = dragAmount.x / densityVal
                                            val deltaHeightDp = dragAmount.y / densityVal
                                            val maxScreenWidthDp = (resources.displayMetrics.widthPixels / densityVal) * 0.96f
                                            customWidthDp = (customWidthDp + deltaWidthDp).coerceIn(240f, maxScreenWidthDp)
                                            customLyricsHeightDp = (customLyricsHeightDp + deltaHeightDp).coerceIn(85f, 420f)
                                            updateOverlayDimensions(false, customWidthDp, isSettingsOpen)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInFull,
                                    contentDescription = "Drag to resize lyrics popup window",
                                    tint = paletteActiveColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
            }
        }
    }
}
}

// Minimal lifecycle hook class required by Jetpack Compose
class MyLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    fun handleLifecycleEvent(event: Lifecycle.Event) = lifecycleRegistry.handleLifecycleEvent(event)
    fun performRestore(state: android.os.Bundle?) = savedStateRegistryController.performRestore(state)
    fun clear() = store.clear()
}
