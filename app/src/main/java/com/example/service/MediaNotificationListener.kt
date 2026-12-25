package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Android NotificationListenerService to intercept live MediaController metadata updates,
 * playback state transitions, and high-precision progress timestamps from third-party music apps
 * (Spotify, YouTube Music, Apple Music, SoundCloud, Deezer, TIDAL, etc.) to trigger real-time UI changes.
 */
class MediaNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "MediaNotificationListener"
        @Volatile
        private var instance: MediaNotificationListener? = null

        fun isNotificationServiceEnabled(context: Context): Boolean {
            return try {
                val flat = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: ""
                flat.contains(context.packageName)
            } catch (e: Exception) {
                false
            }
        }

        private val refreshExceptionHandler = CoroutineExceptionHandler { _, t ->
            Log.w(TAG, "Media refresh coroutine error: ${t.message}")
        }
        private val refreshScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + refreshExceptionHandler)
        @Volatile
        private var refreshJob: Job? = null

        /**
         * Ensures the NotificationListenerService is bound when permission is granted
         * and immediately queries active MediaSessionManager sessions & status bar notifications.
         */
        fun ensureConnectedAndRefresh(context: Context) {
            val appCtx = context.applicationContext
            if (refreshJob?.isActive == true) return
            refreshJob = refreshScope.launch {
                ensureConnectedAndRefreshInternal(appCtx)
            }
        }

        private fun extractDownscaledBitmap(rawBitmap: Bitmap?, maxDim: Int = 256): Bitmap? {
            if (rawBitmap == null || rawBitmap.isRecycled || rawBitmap.width <= 0 || rawBitmap.height <= 0) {
                return null
            }
            var tempSoftware: Bitmap? = null
            return try {
                val workSource = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    rawBitmap.config == Bitmap.Config.HARDWARE
                ) {
                    rawBitmap.copy(Bitmap.Config.ARGB_8888, false)?.also { tempSoftware = it }
                } else {
                    rawBitmap
                }
                if (workSource == null || workSource.isRecycled) {
                    null
                } else if (workSource.width > maxDim || workSource.height > maxDim) {
                    val scale = maxDim.toFloat() / maxOf(workSource.width, workSource.height).toFloat()
                    val targetW = (workSource.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (workSource.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(workSource, targetW, targetH, true)
                } else {
                    workSource.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (_: Throwable) {
                null
            } finally {
                if (tempSoftware != null && tempSoftware !== rawBitmap && tempSoftware?.isRecycled == false) {
                    try { tempSoftware?.recycle() } catch (_: Throwable) {}
                }
            }
        }

        private fun drawableToBitmap(drawable: android.graphics.drawable.Drawable?, maxDim: Int = 256): Bitmap? {
            if (drawable == null) return null
            if (drawable is android.graphics.drawable.BitmapDrawable) {
                return extractDownscaledBitmap(drawable.bitmap, maxDim)
            }
            return try {
                val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxDim) ?: maxDim
                val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxDim) ?: maxDim
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            } catch (_: Throwable) {
                null
            }
        }

        private fun extractNotificationLargeIcon(
            context: Context,
            notification: Notification?,
            extras: android.os.Bundle?
        ): Bitmap? {
            @Suppress("DEPRECATION")
            val rawBitmap = try {
                extras?.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
            } catch (_: Throwable) {
                null
            }
            if (rawBitmap != null) {
                extractDownscaledBitmap(rawBitmap)?.let { return it }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val icon = notification?.getLargeIcon()
                    val drawable = icon?.loadDrawable(context)
                    drawableToBitmap(drawable)?.let { return it }
                } catch (_: Throwable) {}
                try {
                    @Suppress("DEPRECATION")
                    val extraIcon = extras?.getParcelable<android.graphics.drawable.Icon>(Notification.EXTRA_LARGE_ICON)
                    val drawable = extraIcon?.loadDrawable(context)
                    drawableToBitmap(drawable)?.let { return it }
                } catch (_: Throwable) {}
            }
            return null
        }

        private fun extractArtBitmapAndHttpUrl(
            context: Context,
            metadata: MediaMetadata?,
            fallbackIcon: Bitmap?,
            needArt: Boolean
        ): Pair<Bitmap?, String> {
            val rawUri = (
                metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)
                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                    ?: ""
                ).trim()

            var artBitmap: Bitmap? = if (needArt) {
                val rawBitmap = try {
                    metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                        ?: fallbackIcon
                } catch (_: Throwable) {
                    fallbackIcon
                }
                extractDownscaledBitmap(rawBitmap)
            } else {
                null
            }

            if (artBitmap == null && needArt && rawUri.startsWith("content://", ignoreCase = true)) {
                artBitmap = try {
                    val uri = android.net.Uri.parse(rawUri)
                    val maxDim = 256
                    val boundsOptions = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        android.graphics.BitmapFactory.decodeStream(stream, null, boundsOptions)
                    }
                    var sampleSize = 1
                    val outW = boundsOptions.outWidth
                    val outH = boundsOptions.outHeight
                    if (outW > 0 && outH > 0) {
                        while ((outW / sampleSize) > maxDim * 2 || (outH / sampleSize) > maxDim * 2) {
                            sampleSize *= 2
                        }
                    }
                    val decodeOptions = android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val decoded = android.graphics.BitmapFactory.decodeStream(stream, null, decodeOptions)
                        val downscaled = extractDownscaledBitmap(decoded, maxDim = maxDim)
                        if (decoded != null && decoded !== downscaled && !decoded.isRecycled) {
                            decoded.recycle()
                        }
                        downscaled
                    }
                } catch (_: Throwable) {
                    null
                }
            }

            val httpUrl = if (rawUri.startsWith("http://", ignoreCase = true) ||
                rawUri.startsWith("https://", ignoreCase = true)
            ) {
                rawUri
            } else {
                ""
            }
            return artBitmap to httpUrl
        }

        fun isAnyExternalSessionPlaying(context: Context): Boolean {
            val currentInstance = instance
            if (currentInstance != null) {
                val trackedPlaying = currentInstance.trackedControllers.values.any { (ctrl, _) ->
                    try {
                        ctrl.packageName != context.packageName &&
                            ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                    } catch (_: Throwable) {
                        false
                    }
                }
                if (trackedPlaying) return true
            }
            if (!isNotificationServiceEnabled(context)) return false
            return try {
                val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                val component = ComponentName(context, MediaNotificationListener::class.java)
                val controllers = mgr?.getActiveSessions(component) ?: emptyList()
                controllers.any { ctrl ->
                    try {
                        ctrl.packageName != context.packageName &&
                            ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                    } catch (_: Throwable) {
                        false
                    }
                }
            } catch (_: Throwable) {
                false
            }
        }

        private fun ensureConnectedAndRefreshInternal(context: Context) {
            if (!isNotificationServiceEnabled(context)) {
                Handler(Looper.getMainLooper()).post {
                    MediaStateHolder.setListenerConnectionState(connected = false, activeSessions = 0)
                }
                return
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(ComponentName(context, MediaNotificationListener::class.java))
                }
            } catch (e: Exception) {
                Log.w(TAG, "requestRebind failed", e)
            }

            val main = Handler(Looper.getMainLooper())
            val currentInstance = instance
            if (currentInstance != null) {
                main.post {
                    currentInstance.refreshActiveMediaSessions()
                }
            } else {
                // Direct MediaSessionManager query fallback while service is binding
                try {
                    val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    val component = ComponentName(context, MediaNotificationListener::class.java)
                    val controllers = mgr?.getActiveSessions(component)?.filter { it.packageName != context.packageName } ?: emptyList()
                    val best = controllers.firstOrNull {
                        it.playbackState?.state == PlaybackState.STATE_PLAYING
                    } ?: controllers.firstOrNull {
                        it.metadata != null
                    } ?: controllers.firstOrNull()

                    val metadata = try { best?.metadata } catch (_: Throwable) { null }
                    val playbackState = try { best?.playbackState } catch (_: Throwable) { null }
                    val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
                    val rawArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                        ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
                    val rawAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
                    val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L

                    val existingArt = MediaStateHolder.albumArtBitmap.value
                    val needArt = !rawTitle.trim().equals(MediaStateHolder.currentTitle.value.trim(), ignoreCase = true) ||
                        existingArt == null || existingArt.isRecycled
                    val (artBitmap, artHttpUrl) = extractArtBitmapAndHttpUrl(
                        context = context,
                        metadata = metadata,
                        fallbackIcon = null,
                        needArt = needArt
                    )
                    val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
                    val pos = playbackState?.position?.takeIf { it >= 0L } ?: MediaStateHolder.playbackProgress.value
                    val pkg = best?.packageName ?: ""

                    main.post {
                        MediaStateHolder.setListenerConnectionState(connected = true, activeSessions = controllers.size)
                        if (rawTitle.isNotBlank() && (!MediaStateHolder.isExternalAudioSessionActive() || isPlaying)) {
                            MediaStateHolder.updateFromNotification(
                                title = rawTitle.trim(),
                                artist = rawArtist.trim(),
                                album = rawAlbum.trim(),
                                position = pos,
                                isPlaying = isPlaying,
                                receivedDuration = duration,
                                artBitmap = artBitmap,
                                artUrl = artHttpUrl,
                                sourceApp = pkg.ifBlank { "Music Player" },
                                sourcePackage = pkg
                            )
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Direct MediaSession query fallback error", e)
                }
            }
        }
    }

    @Volatile
    private var activeController: MediaController? = null
    private val trackedControllers = ConcurrentHashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var pollingJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        Log.w(TAG, "Coroutine exception in MediaNotificationListener: ${t.message}")
    }
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + exceptionHandler)
    private var sessionManager: MediaSessionManager? = null
    @Volatile
    private var lastRefreshTimestampMs: Long = 0L

    private val activeSessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        handleActiveControllersUpdated(controllers ?: emptyList())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        Log.d(TAG, "NotificationListenerService connected")
        MediaStateHolder.setListenerConnectionState(connected = true)
        AodLockscreenManager.ensureRegistered(this)

        MediaStateHolder.onRefreshSessionsAction = {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                refreshActiveMediaSessions()
            } else {
                mainHandler.post { refreshActiveMediaSessions() }
            }
        }

        try {
            sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val component = ComponentName(this, MediaNotificationListener::class.java)
            sessionManager?.addOnActiveSessionsChangedListener(activeSessionsListener, component, mainHandler)
            refreshActiveMediaSessions()
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException accessing MediaSessionManager", e)
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing MediaSessionManager", e)
        }
    }

    private fun clearTransportCallbacks() {
        MediaStateHolder.onPlayPauseAction = null
        MediaStateHolder.onNextTrackAction = null
        MediaStateHolder.onPreviousTrackAction = null
        MediaStateHolder.onSeekToAction = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) {
            instance = null
        }
        Log.d(TAG, "NotificationListenerService disconnected")
        MediaStateHolder.setListenerConnectionState(connected = false, activeSessions = 0)
        MediaStateHolder.onRefreshSessionsAction = null
        clearTransportCallbacks()
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (e: Exception) {
            // Ignored
        }
        clearTrackedControllers()
        pollingJob?.cancel()
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (_: Exception) {
            // Ignored
        }
        MediaStateHolder.onRefreshSessionsAction = null
        clearTransportCallbacks()
        super.onDestroy()
        clearTrackedControllers()
        pollingJob?.cancel()
        scope.cancel()
    }

    /**
     * Queries MediaSessionManager and active notifications to discover and bind all active
     * third-party MediaController instances.
     */
    fun refreshActiveMediaSessions() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRefreshTimestampMs < 250L) {
            return
        }
        lastRefreshTimestampMs = now
        MediaStateHolder.setListenerConnectionState(connected = true)
        try {
            val component = ComponentName(this, MediaNotificationListener::class.java)
            if (sessionManager == null) {
                sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            }
            val controllers = sessionManager?.getActiveSessions(component) ?: emptyList()
            handleActiveControllersUpdated(controllers)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to query active sessions", e)
        }

        try {
            val notifications = activeNotifications
            if (notifications != null) {
                for (sbn in notifications) {
                    inspectStatusBarNotification(sbn)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inspect active notifications", e)
        }
    }

    private fun handleActiveControllersUpdated(controllers: List<MediaController>) {
        val externalControllers = controllers.filter { it.packageName != packageName }
        MediaStateHolder.setActiveSessionCount(externalControllers.size)

        // Remove callbacks for controllers that are no longer active
        val activeTokens = externalControllers.map { it.sessionToken }.toSet()
        val removedTokens = trackedControllers.keys.filter { it !in activeTokens }
        for (token in removedTokens) {
            trackedControllers.remove(token)?.let { (ctrl, cb) ->
                try {
                    ctrl.unregisterCallback(cb)
                } catch (_: Exception) {}
            }
        }

        // Register callbacks for every active third-party MediaController on main Looper
        for (controller in externalControllers) {
            if (!trackedControllers.containsKey(controller.sessionToken)) {
                val controllerCallback = createControllerCallback(controller)
                try {
                    controller.registerCallback(controllerCallback, mainHandler)
                    trackedControllers[controller.sessionToken] = Pair(controller, controllerCallback)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to register callback for ${controller.packageName}", e)
                }
            }
        }

        // Select primary active controller: prioritize currently playing, then buffering, then any with metadata
        val bestController = externalControllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: externalControllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_BUFFERING
        } ?: externalControllers.firstOrNull {
            it.metadata != null
        } ?: externalControllers.firstOrNull()

        if (bestController != null) {
            val isBestPlaying = try {
                bestController.playbackState?.state == PlaybackState.STATE_PLAYING
            } catch (_: Throwable) {
                false
            }
            if (!MediaStateHolder.isExternalAudioSessionActive() || isBestPlaying) {
                promoteToActiveController(bestController)
                syncControllerToMediaState(bestController)
            }
        } else {
            activeController = null
            pollingJob?.cancel()
            pollingJob = null
            clearTransportCallbacks()
            if (!MediaStateHolder.isExternalAudioSessionActive() && MediaStateHolder.isPlaying.value) {
                MediaStateHolder.setPlaying(false)
            }
        }
    }

    private fun createControllerCallback(controller: MediaController): MediaController.Callback {
        return object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                try {
                    val isPlaying = state?.state == PlaybackState.STATE_PLAYING
                    if (MediaStateHolder.isExternalAudioSessionActive() && !isPlaying) {
                        return
                    }
                    if (isPlaying || activeController?.sessionToken == controller.sessionToken || activeController == null) {
                        promoteToActiveController(controller)
                        syncControllerToMediaState(controller, overrideState = state)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error in onPlaybackStateChanged: ${e.message}")
                }
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                try {
                    val isPlaying = try { controller.playbackState?.state == PlaybackState.STATE_PLAYING } catch (_: Throwable) { false }
                    if (MediaStateHolder.isExternalAudioSessionActive() && !isPlaying) {
                        return
                    }
                    if (isPlaying || activeController?.sessionToken == controller.sessionToken || activeController == null) {
                        promoteToActiveController(controller)
                        syncControllerToMediaState(controller, overrideMetadata = metadata)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error in onMetadataChanged: ${e.message}")
                }
            }

            override fun onExtrasChanged(extras: Bundle?) {
                try {
                    if (MediaStateHolder.isExternalAudioSessionActive()) return
                    if (activeController?.sessionToken == controller.sessionToken) {
                        syncControllerToMediaState(controller)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error in onExtrasChanged: ${e.message}")
                }
            }

            override fun onSessionDestroyed() {
                try {
                    super.onSessionDestroyed()
                    trackedControllers.remove(controller.sessionToken)?.let { (ctrl, cb) ->
                        try {
                            ctrl.unregisterCallback(cb)
                        } catch (_: Throwable) {}
                    }
                    MediaStateHolder.setActiveSessionCount(trackedControllers.size)
                    if (activeController?.sessionToken == controller.sessionToken) {
                        activeController = null
                        pollingJob?.cancel()
                        pollingJob = null
                        if (!MediaStateHolder.isExternalAudioSessionActive()) {
                            if (trackedControllers.isEmpty()) {
                                clearTransportCallbacks()
                                if (MediaStateHolder.isPlaying.value) {
                                    MediaStateHolder.setPlaying(false)
                                }
                            }
                            refreshActiveMediaSessions()
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error in onSessionDestroyed: ${e.message}")
                }
            }
        }
    }

    private fun promoteToActiveController(controller: MediaController) {
        activeController = controller

        // Bind MediaController transport controls to MediaStateHolder for two-way UI control with safety
        MediaStateHolder.onPlayPauseAction = {
            try {
                val ctrl = activeController
                if (ctrl == null) {
                    refreshActiveMediaSessions()
                } else {
                    val state = ctrl.playbackState?.state
                    if (state == PlaybackState.STATE_PLAYING) {
                        ctrl.transportControls.pause()
                    } else {
                        ctrl.transportControls.play()
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls play/pause error: ${e.message}")
                refreshActiveMediaSessions()
            }
        }
        MediaStateHolder.onNextTrackAction = {
            try {
                val ctrl = activeController
                if (ctrl == null) {
                    refreshActiveMediaSessions()
                } else {
                    ctrl.transportControls.skipToNext()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls skipToNext error: ${e.message}")
                refreshActiveMediaSessions()
            }
        }
        MediaStateHolder.onPreviousTrackAction = {
            try {
                val ctrl = activeController
                if (ctrl == null) {
                    refreshActiveMediaSessions()
                } else {
                    ctrl.transportControls.skipToPrevious()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls skipToPrevious error: ${e.message}")
                refreshActiveMediaSessions()
            }
        }
        MediaStateHolder.onSeekToAction = { targetPos ->
            try {
                val ctrl = activeController
                if (ctrl == null) {
                    refreshActiveMediaSessions()
                } else {
                    ctrl.transportControls.seekTo(targetPos.coerceAtLeast(0L))
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls seekTo error: ${e.message}")
                refreshActiveMediaSessions()
            }
        }
    }

    /**
     * Extracts metadata and playback state from the given [MediaController] and triggers
     * real-time UI updates via [MediaStateHolder]. Wrapped in complete try-catch isolation.
     */
    private fun syncControllerToMediaState(
        controller: MediaController,
        overrideMetadata: MediaMetadata? = null,
        overrideState: PlaybackState? = null,
        fallbackTitle: String = "",
        fallbackArtist: String = "",
        fallbackAlbum: String = "",
        fallbackIcon: Bitmap? = null
    ) {
        try {
            val metadata = overrideMetadata ?: try { controller.metadata } catch (_: Throwable) { null }
            val playbackState = overrideState ?: try { controller.playbackState } catch (_: Throwable) { null }

            val metaTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: ""

            val metaArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_WRITER)
                ?: ""

            val currentAppTitle = MediaStateHolder.currentTitle.value.trim()

            // If incoming notification fallbackTitle is non-blank and indicates a new song,
            // while metadata is lagging behind with the old song title, prioritize the fresh notification data!
            val rawTitle = if (fallbackTitle.isNotBlank() &&
                !fallbackTitle.trim().equals(currentAppTitle, ignoreCase = true) &&
                (metaTitle.isBlank() || metaTitle.trim().equals(currentAppTitle, ignoreCase = true))) {
                fallbackTitle
            } else {
                metaTitle.ifBlank { fallbackTitle }
            }

            val rawArtist = if (fallbackArtist.isNotBlank() &&
                !fallbackTitle.trim().equals(currentAppTitle, ignoreCase = true) &&
                metaArtist.isBlank()) {
                fallbackArtist
            } else {
                metaArtist.ifBlank { fallbackArtist }
            }

            val rawAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
                ?: fallbackAlbum

            val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L

            val isSameTitle = rawTitle.isNotBlank() && rawTitle.trim().equals(currentAppTitle, ignoreCase = true)
            val currentArt = MediaStateHolder.albumArtBitmap.value
            val needArtExtraction = !isSameTitle || currentArt == null || currentArt.isRecycled

            val (artBitmap, artUri) = extractArtBitmapAndHttpUrl(
                context = this,
                metadata = metadata,
                fallbackIcon = fallbackIcon,
                needArt = needArtExtraction
            )

            val stateCode = playbackState?.state ?: PlaybackState.STATE_NONE
            val isPlaying = stateCode == PlaybackState.STATE_PLAYING
            val isTransitionalState = stateCode == PlaybackState.STATE_BUFFERING ||
                stateCode == PlaybackState.STATE_SKIPPING_TO_NEXT ||
                stateCode == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
            val speed = playbackState?.playbackSpeed?.takeIf { it.isFinite() && it > 0f } ?: 1.0f

            val validPlaybackState = playbackState?.takeIf { it.position >= 0L }
            val hasValidPosition = validPlaybackState != null
            val calculatedPosition = if (validPlaybackState != null) {
                if (isPlaying && validPlaybackState.lastPositionUpdateTime > 0) {
                    val delta = (SystemClock.elapsedRealtime() - validPlaybackState.lastPositionUpdateTime).coerceAtLeast(0L)
                    (validPlaybackState.position + (delta * speed).toLong()).coerceAtLeast(0L)
                } else {
                    validPlaybackState.position.coerceAtLeast(0L)
                }
            } else if (!isSameTitle) {
                0L
            } else {
                MediaStateHolder.playbackProgress.value
            }

            val pkgName = try { controller.packageName ?: "" } catch (_: Throwable) { "" }
            val appName = resolveAppName(pkgName)

            if (MediaStateHolder.isExternalAudioSessionActive() && !isPlaying) {
                return
            }

            if (rawTitle.isNotBlank()) {
                val cleanArtist = if (rawArtist.isBlank()) "" else rawArtist
                MediaStateHolder.updateFromNotification(
                    title = rawTitle.trim(),
                    artist = cleanArtist.trim(),
                    album = rawAlbum.trim(),
                    position = calculatedPosition,
                    isPlaying = isPlaying,
                    receivedDuration = duration,
                    artBitmap = artBitmap,
                    artUrl = artUri,
                    speed = speed,
                    sourceApp = appName,
                    sourcePackage = pkgName
                )
            } else if (!isTransitionalState && !MediaStateHolder.isExternalAudioSessionActive()) {
                MediaStateHolder.setPlaying(isPlaying)
                if (hasValidPosition) {
                    MediaStateHolder.setProgress(calculatedPosition)
                }
            }

            managePolling(isPlaying || isTransitionalState)
        } catch (e: Throwable) {
            Log.w(TAG, "Error in syncControllerToMediaState: ${e.message}")
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn != null) {
            inspectStatusBarNotification(sbn)
        }
    }

    private fun inspectStatusBarNotification(statusBarNotification: StatusBarNotification) {
        val pkgName = statusBarNotification.packageName ?: ""
        if (pkgName == packageName) return

        val extras = statusBarNotification.notification.extras
        @Suppress("DEPRECATION")
        val mediaSessionToken = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras?.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
                ?: (extras?.get("android.mediaSession") as? MediaSession.Token)
        } else {
            (extras?.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token)
                ?: (extras?.get("android.mediaSession") as? MediaSession.Token)
        }

        val template = extras?.getString(Notification.EXTRA_TEMPLATE) ?: ""
        val isMediaStyle = template.contains("MediaStyle", ignoreCase = true) ||
                extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
                extras?.containsKey("android.mediaSession") == true
        val isTransport = statusBarNotification.notification.category == Notification.CATEGORY_TRANSPORT
        val isOngoing = (statusBarNotification.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val hasMediaMetadataExtras = extras?.containsKey(Notification.EXTRA_TITLE) == true &&
                (extras.containsKey(Notification.EXTRA_TEXT) || extras.containsKey(Notification.EXTRA_SUB_TEXT)) &&
                extras.containsKey(Notification.EXTRA_LARGE_ICON)

        val isMediaNotification = mediaSessionToken != null ||
                isMediaStyle ||
                isTransport ||
                (isOngoing && hasMediaMetadataExtras && statusBarNotification.notification.actions?.isNotEmpty() == true)

        if (!isMediaNotification) return

        val notifTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras?.getCharSequence("android.title")?.toString() ?: ""
        val notifArtist = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence("android.text")?.toString() ?: ""
        val notifAlbum = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""

        val existingArt = MediaStateHolder.albumArtBitmap.value
        val needNotifArt = !notifTitle.trim().equals(MediaStateHolder.currentTitle.value.trim(), ignoreCase = true) ||
            existingArt == null || existingArt.isRecycled

        val largeIconBitmap = if (needNotifArt) {
            extractNotificationLargeIcon(this, statusBarNotification.notification, extras)
        } else {
            null
        }

        if (mediaSessionToken != null) {
            try {
                val existingPair = trackedControllers[mediaSessionToken]
                val controller = if (existingPair != null) {
                    existingPair.first
                } else {
                    val created = MediaController(this, mediaSessionToken)
                    val cb = createControllerCallback(created)
                    val prior = trackedControllers.putIfAbsent(mediaSessionToken, Pair(created, cb))
                    if (prior != null) {
                        prior.first
                    } else {
                        try {
                            created.registerCallback(cb, mainHandler)
                        } catch (regErr: Exception) {
                            trackedControllers.remove(mediaSessionToken)
                            throw regErr
                        }
                        runOnMain { MediaStateHolder.setActiveSessionCount(trackedControllers.size) }
                        created
                    }
                }
                val isCtrlPlaying = try { controller.playbackState?.state == PlaybackState.STATE_PLAYING } catch (_: Throwable) { false }
                if (MediaStateHolder.isExternalAudioSessionActive() && !isCtrlPlaying) {
                    return
                }
                runOnMain {
                    promoteToActiveController(controller)
                    syncControllerToMediaState(
                        controller = controller,
                        fallbackTitle = notifTitle,
                        fallbackArtist = notifArtist,
                        fallbackAlbum = notifAlbum,
                        fallbackIcon = largeIconBitmap
                    )
                }
                return
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind MediaController from notification token", e)
            }
        }

        // Fallback if notification had no MediaSession.Token: strictly require real media cues
        val allowTokenlessFallback = isMediaStyle || isTransport || (isOngoing && hasMediaMetadataExtras)
        if (allowTokenlessFallback && notifTitle.isNotBlank() && !MediaStateHolder.isExternalAudioSessionActive()) {
            val appName = resolveAppName(pkgName)
            val cleanArtist = if (notifArtist.isBlank()) "" else notifArtist
            runOnMain {
                if (!MediaStateHolder.isExternalAudioSessionActive()) {
                    MediaStateHolder.updateFromNotification(
                        title = notifTitle.trim(),
                        artist = cleanArtist.trim(),
                        album = notifAlbum.trim(),
                        position = MediaStateHolder.playbackProgress.value,
                        isPlaying = true,
                        receivedDuration = 0L,
                        artBitmap = largeIconBitmap,
                        speed = 1.0f,
                        sourceApp = appName,
                        sourcePackage = pkgName
                    )
                }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (MediaStateHolder.isExternalAudioSessionActive()) return
        sbn?.let { statusBarNotification ->
            val pkgName = statusBarNotification.packageName ?: ""
            val isMatchingApp = try { activeController?.packageName == pkgName } catch (_: Throwable) { false }
            if (isMatchingApp) {
                val isStillPlaying = try {
                    activeController?.playbackState?.state == PlaybackState.STATE_PLAYING
                } catch (_: Throwable) {
                    false
                }
                if (!isStillPlaying) {
                    MediaStateHolder.setPlaying(false)
                }
            }
        }
    }

    private fun managePolling(isPlaying: Boolean) {
        if (isPlaying) {
            if (pollingJob?.isActive != true) {
                // Run polling on scope's Main.immediate dispatcher to eliminate cross-thread state races
                pollingJob = scope.launch {
                    var lastSeekRetryMs = 0L
                    while (isActive) {
                        try {
                            val ctrl = activeController
                            val state = try { ctrl?.playbackState } catch (_: Throwable) { null }
                            if (ctrl != null && state != null) {
                                val stateCode = state.state
                                if (MediaStateHolder.isExternalAudioSessionActive() && stateCode != PlaybackState.STATE_PLAYING) {
                                    pollingJob?.cancel()
                                    break
                                }
                                if (stateCode == PlaybackState.STATE_PLAYING) {
                                    val speed = if (state.playbackSpeed.isFinite() && state.playbackSpeed > 0f) state.playbackSpeed else 1.0f
                                    if (state.position >= 0L) {
                                        val calculated = if (state.lastPositionUpdateTime > 0) {
                                            val delta = (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L)
                                            (state.position + (delta * speed).toLong()).coerceAtLeast(0L)
                                        } else {
                                            state.position.coerceAtLeast(0L)
                                        }
                                        val oldProgress = MediaStateHolder.playbackProgress.value
                                        val isLooped = calculated < 2500L && oldProgress > 10000L
                                        val isSeekJump = kotlin.math.abs(calculated - oldProgress) > 3000L
                                        MediaStateHolder.setProgress(calculated)

                                        val currentMeta = try { ctrl.metadata } catch (_: Throwable) { null }
                                        val metaTitle = currentMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                            ?: currentMeta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
                                        val metaArtist = currentMeta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                                            ?: currentMeta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""

                                        val isTitleChanged = metaTitle.isNotBlank() &&
                                            !metaTitle.trim().equals(MediaStateHolder.currentTitle.value.trim(), ignoreCase = true)
                                        val isArtistChanged = metaArtist.isNotBlank() &&
                                            !metaArtist.trim().equals(MediaStateHolder.currentArtist.value.trim(), ignoreCase = true)

                                        if (isTitleChanged || isArtistChanged || isLooped) {
                                            syncControllerToMediaState(ctrl, overrideMetadata = currentMeta, overrideState = state)
                                        } else if (isSeekJump && MediaStateHolder.lyrics.value.isEmpty()) {
                                            val nowMs = SystemClock.elapsedRealtime()
                                            if (nowMs - lastSeekRetryMs >= 4000L) {
                                                lastSeekRetryMs = nowMs
                                                syncControllerToMediaState(ctrl, overrideMetadata = currentMeta, overrideState = state)
                                            }
                                        }
                                    }
                                } else if (stateCode == PlaybackState.STATE_STOPPED || stateCode == PlaybackState.STATE_PAUSED) {
                                    if (!MediaStateHolder.isExternalAudioSessionActive()) {
                                        MediaStateHolder.setPlaying(false)
                                        if (state.position >= 0L) {
                                            MediaStateHolder.setProgress(state.position)
                                        }
                                    }
                                    pollingJob?.cancel()
                                    break
                                } else if (stateCode == PlaybackState.STATE_SKIPPING_TO_NEXT ||
                                    stateCode == PlaybackState.STATE_SKIPPING_TO_PREVIOUS ||
                                    stateCode == PlaybackState.STATE_BUFFERING
                                ) {
                                    // Track transition in progress: check metadata safely without resetting on PLAYBACK_POSITION_UNKNOWN (-1)
                                    val currentMeta = try { ctrl.metadata } catch (_: Throwable) { null }
                                    val metaTitle = currentMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                        ?: currentMeta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
                                    if (metaTitle.isNotBlank() &&
                                        !metaTitle.trim().equals(MediaStateHolder.currentTitle.value.trim(), ignoreCase = true)
                                    ) {
                                        syncControllerToMediaState(ctrl, overrideMetadata = currentMeta, overrideState = state)
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Error in managePolling loop: ${t.message}")
                        }
                        delay(150) // 150ms drift-correction sync check against active MediaController
                    }
                }
            }
        } else {
            pollingJob?.cancel()
            pollingJob = null
        }
    }

    private fun clearTrackedControllers() {
        for ((_, pair) in trackedControllers) {
            try {
                pair.first.unregisterCallback(pair.second)
            } catch (_: Exception) {}
        }
        trackedControllers.clear()
        activeController = null
    }

    private fun resolveAppName(pkgName: String): String {
        if (pkgName.isBlank()) return "Music Player"
        val lower = pkgName.lowercase()
        return when {
            lower.contains("spotify") -> "Spotify"
            lower.contains("youtube.music") || lower.contains("youtubemusic") -> "YouTube Music"
            lower.contains("youtube") -> "YouTube"
            lower.contains("apple.android.music") || lower.contains("apple") -> "Apple Music"
            lower.contains("soundcloud") -> "SoundCloud"
            lower.contains("deezer") -> "Deezer"
            lower.contains("tidal") -> "TIDAL"
            lower.contains("amazon.mp3") || lower.contains("amazon") -> "Amazon Music"
            lower.contains("pandora") -> "Pandora"
            lower.contains("poweramp") -> "Poweramp"
            lower.contains("vlc") -> "VLC"
            lower.contains("sec.android.app.music") || lower.contains("samsung") -> "Samsung Music"
            else -> {
                try {
                    val appInfo = packageManager.getApplicationInfo(pkgName, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (e: Exception) {
                    "Music Player"
                }
            }
        }
    }
}
