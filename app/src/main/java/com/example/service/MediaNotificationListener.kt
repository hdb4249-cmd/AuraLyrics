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

        /**
         * Ensures the NotificationListenerService is bound when permission is granted
         * and immediately queries active MediaSessionManager sessions & status bar notifications.
         */
        fun ensureConnectedAndRefresh(context: Context) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                ensureConnectedAndRefreshInternal(appCtx)
            }
        }

        private fun ensureConnectedAndRefreshInternal(context: Context) {
            if (!isNotificationServiceEnabled(context)) {
                MediaStateHolder.setListenerConnectionState(connected = false, activeSessions = 0)
                return
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(ComponentName(context, MediaNotificationListener::class.java))
                }
            } catch (e: Exception) {
                Log.w(TAG, "requestRebind failed", e)
            }

            val currentInstance = instance
            if (currentInstance != null) {
                Handler(Looper.getMainLooper()).post {
                    currentInstance.refreshActiveMediaSessions()
                }
            } else {
                // Direct MediaSessionManager query fallback while service is binding
                try {
                    val mgr = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    val component = ComponentName(context, MediaNotificationListener::class.java)
                    val controllers = mgr?.getActiveSessions(component)?.filter { it.packageName != context.packageName } ?: emptyList()
                    MediaStateHolder.setListenerConnectionState(connected = true, activeSessions = controllers.size)
                    val best = controllers.firstOrNull {
                        it.playbackState?.state == PlaybackState.STATE_PLAYING
                    } ?: controllers.firstOrNull {
                        it.metadata != null
                    } ?: controllers.firstOrNull()

                    if (best != null) {
                        val metadata = best.metadata
                        val playbackState = best.playbackState
                        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
                        val rawArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
                        val rawAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
                        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 180000L
                        val rawArtBitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                        val artBitmap = try {
                            if (rawArtBitmap != null && !rawArtBitmap.isRecycled) {
                                rawArtBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            } else null
                        } catch (_: Throwable) {
                            null
                        }
                        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
                        val pos = playbackState?.position?.coerceAtLeast(0L) ?: 0L
                        if (rawTitle.isNotBlank()) {
                            MediaStateHolder.updateFromNotification(
                                title = rawTitle.trim(),
                                artist = rawArtist.ifBlank { "Music Player" }.trim(),
                                album = rawAlbum.trim(),
                                position = pos,
                                isPlaying = isPlaying,
                                receivedDuration = duration,
                                artBitmap = artBitmap,
                                sourceApp = best.packageName ?: "Music Player",
                                sourcePackage = best.packageName ?: ""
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

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) {
            instance = null
        }
        Log.d(TAG, "NotificationListenerService disconnected")
        MediaStateHolder.setListenerConnectionState(connected = false, activeSessions = 0)
        MediaStateHolder.onRefreshSessionsAction = null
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
            promoteToActiveController(bestController)
            syncControllerToMediaState(bestController)
        }
    }

    private fun createControllerCallback(controller: MediaController): MediaController.Callback {
        return object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                try {
                    val isPlaying = state?.state == PlaybackState.STATE_PLAYING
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
                        refreshActiveMediaSessions()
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
                val state = activeController?.playbackState?.state
                if (state == PlaybackState.STATE_PLAYING) {
                    activeController?.transportControls?.pause()
                } else {
                    activeController?.transportControls?.play()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls play/pause error: ${e.message}")
            }
        }
        MediaStateHolder.onNextTrackAction = {
            try {
                activeController?.transportControls?.skipToNext()
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls skipToNext error: ${e.message}")
            }
        }
        MediaStateHolder.onPreviousTrackAction = {
            try {
                activeController?.transportControls?.skipToPrevious()
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls skipToPrevious error: ${e.message}")
            }
        }
        MediaStateHolder.onSeekToAction = { targetPos ->
            try {
                activeController?.transportControls?.seekTo(targetPos)
            } catch (e: Throwable) {
                Log.w(TAG, "Transport controls seekTo error: ${e.message}")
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

            val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 180000L

            val rawBitmap = try {
                metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                    ?: fallbackIcon
            } catch (_: Throwable) {
                fallbackIcon
            }

            // Defensively copy bitmap so third-party app recycling it never crashes our process
            val artBitmap = try {
                if (rawBitmap != null && !rawBitmap.isRecycled) {
                    rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else null
            } catch (_: Throwable) {
                null
            }

            val artUri = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                ?: ""

            val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
            val speed = playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1.0f

            val calculatedPosition = if (playbackState != null) {
                if (isPlaying && playbackState.lastPositionUpdateTime > 0) {
                    val delta = SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime
                    (playbackState.position + (delta * speed).toLong()).coerceAtLeast(0L)
                } else {
                    playbackState.position.coerceAtLeast(0L)
                }
            } else {
                0L
            }

            val pkgName = try { controller.packageName ?: "" } catch (_: Throwable) { "" }
            val appName = resolveAppName(pkgName)

            if (rawTitle.isNotBlank()) {
                val cleanArtist = if (rawArtist.isBlank()) appName else rawArtist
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
            } else {
                MediaStateHolder.setPlaying(isPlaying)
                if (playbackState != null) {
                    MediaStateHolder.setProgress(calculatedPosition)
                }
            }

            managePolling(isPlaying)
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

        val isMediaApp = mediaSessionToken != null ||
                isMediaStyle ||
                statusBarNotification.notification.category == Notification.CATEGORY_TRANSPORT ||
                pkgName.contains("spotify", ignoreCase = true) ||
                pkgName.contains("music", ignoreCase = true) ||
                pkgName.contains("player", ignoreCase = true) ||
                pkgName.contains("audio", ignoreCase = true) ||
                pkgName.contains("youtube", ignoreCase = true) ||
                pkgName.contains("deezer", ignoreCase = true) ||
                pkgName.contains("soundcloud", ignoreCase = true) ||
                pkgName.contains("tidal", ignoreCase = true) ||
                pkgName.contains("pandora", ignoreCase = true) ||
                pkgName.contains("amazon", ignoreCase = true) ||
                pkgName.contains("apple", ignoreCase = true) ||
                pkgName.contains("vlc", ignoreCase = true) ||
                pkgName.contains("poweramp", ignoreCase = true) ||
                pkgName.contains("gaana", ignoreCase = true) ||
                pkgName.contains("jiosaavn", ignoreCase = true) ||
                pkgName.contains("wynk", ignoreCase = true) ||
                pkgName.contains("resso", ignoreCase = true) ||
                pkgName.contains("musicolet", ignoreCase = true) ||
                pkgName.contains("blackplayer", ignoreCase = true) ||
                pkgName.contains("retro", ignoreCase = true) ||
                pkgName.contains("bandcamp", ignoreCase = true)

        if (!isMediaApp) return

        val notifTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras?.getCharSequence("android.title")?.toString() ?: ""
        val notifArtist = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence("android.text")?.toString() ?: ""
        val notifAlbum = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""

        @Suppress("DEPRECATION")
        val rawLargeIcon = extras?.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
        val largeIconBitmap = try {
            if (rawLargeIcon != null && !rawLargeIcon.isRecycled) {
                rawLargeIcon.copy(Bitmap.Config.ARGB_8888, false)
            } else null
        } catch (_: Throwable) {
            null
        }

        if (mediaSessionToken != null) {
            try {
                val controller = trackedControllers[mediaSessionToken]?.first ?: MediaController(this, mediaSessionToken).also { ctrl ->
                    val cb = createControllerCallback(ctrl)
                    ctrl.registerCallback(cb, mainHandler)
                    trackedControllers[mediaSessionToken] = Pair(ctrl, cb)
                    MediaStateHolder.setActiveSessionCount(trackedControllers.size)
                }
                promoteToActiveController(controller)
                syncControllerToMediaState(
                    controller = controller,
                    fallbackTitle = notifTitle,
                    fallbackArtist = notifArtist,
                    fallbackAlbum = notifAlbum,
                    fallbackIcon = largeIconBitmap
                )
                return
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind MediaController from notification token", e)
            }
        }

        // Fallback if notification had no MediaSession.Token
        if (notifTitle.isNotBlank()) {
            val appName = resolveAppName(pkgName)
            val cleanArtist = if (notifArtist.isBlank()) appName else notifArtist
            MediaStateHolder.updateFromNotification(
                title = notifTitle.trim(),
                artist = cleanArtist.trim(),
                album = notifAlbum.trim(),
                position = MediaStateHolder.playbackProgress.value,
                isPlaying = true,
                receivedDuration = 180000L,
                artBitmap = largeIconBitmap,
                speed = 1.0f,
                sourceApp = appName,
                sourcePackage = pkgName
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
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
                pollingJob = scope.launch(Dispatchers.Default) {
                    var lastSeekRetryMs = 0L
                    while (isActive) {
                        try {
                            val ctrl = activeController
                            val state = try { ctrl?.playbackState } catch (_: Throwable) { null }
                            if (state != null && state.state == PlaybackState.STATE_PLAYING) {
                                val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1.0f
                                val calculated = if (state.lastPositionUpdateTime > 0) {
                                    val delta = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
                                    (state.position + (delta * speed).toLong()).coerceAtLeast(0L)
                                } else {
                                    state.position.coerceAtLeast(0L)
                                }
                                val oldProgress = MediaStateHolder.playbackProgress.value
                                val isLooped = calculated < 2500L && oldProgress > 10000L
                                val isSeekJump = kotlin.math.abs(calculated - oldProgress) > 3000L
                                MediaStateHolder.setProgress(calculated)

                                // Check if song metadata advanced to next track during active playback
                                val currentMeta = try { ctrl?.metadata } catch (_: Throwable) { null }
                                val metaTitle = currentMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                    ?: currentMeta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
                                val metaArtist = currentMeta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                                    ?: currentMeta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""

                                val isTitleChanged = metaTitle.isNotBlank() &&
                                    !metaTitle.trim().equals(MediaStateHolder.currentTitle.value.trim(), ignoreCase = true)
                                val isArtistChanged = metaArtist.isNotBlank() &&
                                    !metaArtist.trim().equals(MediaStateHolder.currentArtist.value.trim(), ignoreCase = true)

                                if ((isTitleChanged || isArtistChanged || isLooped) && ctrl != null) {
                                    syncControllerToMediaState(ctrl, overrideMetadata = currentMeta, overrideState = state)
                                } else if (isSeekJump && MediaStateHolder.lyrics.value.isEmpty() && ctrl != null) {
                                    val nowMs = SystemClock.elapsedRealtime()
                                    if (nowMs - lastSeekRetryMs >= 4000L) {
                                        lastSeekRetryMs = nowMs
                                        syncControllerToMediaState(ctrl, overrideMetadata = currentMeta, overrideState = state)
                                    }
                                }
                            } else if (state != null && (state.state == PlaybackState.STATE_STOPPED || state.state == PlaybackState.STATE_PAUSED)) {
                                MediaStateHolder.setPlaying(false)
                                if (state.position >= 0L) {
                                    MediaStateHolder.setProgress(state.position)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Error in managePolling loop: ${t.message}")
                        }
                        delay(100) // 100ms drift-correction sync check against active MediaController
                    }
                }
            }
        } else {
            pollingJob?.cancel()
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
