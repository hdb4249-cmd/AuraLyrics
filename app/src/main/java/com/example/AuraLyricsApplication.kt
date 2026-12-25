package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Looper
import android.util.Log
import com.example.service.SessionStateStorage
import com.example.ui.theme.AlbumArtThemeManager

/**
 * Custom Application class for AuraLyrics.
 *
 * - Restores persisted playback & synchronized lyrics session on cold process restart.
 * - Trims in-memory palette/artwork caches when backgrounded or under memory pressure.
 * - Shields transient background/binder system exceptions while never leaving the Main Looper dead.
 */
class AuraLyricsApplication : Application() {

    private var appStartElapsedMs: Long = 0L

    private var startedMainActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        appStartElapsedMs = android.os.SystemClock.elapsedRealtime()

        // Asynchronously restore last playback & lyrics snapshot off the main thread so cold start renders immediately
        SessionStateStorage.initAndRestoreAsync(this)

        // Ensure automatic lock screen AOD triggers and playback observer are armed whenever app is running
        com.example.service.AodLockscreenManager.ensureRegistered(this)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {
                if (activity !is LockScreenAodActivity) {
                    startedMainActivityCount++
                    com.example.service.AodLockscreenManager.setMainAppForeground(startedMainActivityCount > 0)
                }
            }
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {
                if (activity !is LockScreenAodActivity) {
                    startedMainActivityCount = (startedMainActivityCount - 1).coerceAtLeast(0)
                    com.example.service.AodLockscreenManager.setMainAppForeground(startedMainActivityCount > 0)
                }
            }
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val message = throwable.message.orEmpty()
            val isMainThread = thread === Looper.getMainLooper().thread
            val isRecoverableSystemException =
                !isMainThread && (
                    throwable is android.view.WindowManager.BadTokenException ||
                    (throwable is IllegalArgumentException && message.contains("not attached to window manager", ignoreCase = true)) ||
                    (throwable is IllegalArgumentException && message.contains("View=", ignoreCase = true)) ||
                    (throwable is IllegalStateException && message.contains("MediaSession", ignoreCase = true)) ||
                    (throwable is SecurityException && message.contains("SYSTEM_ALERT_WINDOW", ignoreCase = true)) ||
                    (throwable is NullPointerException && thread.name.contains("MediaController", ignoreCase = true))
                )

            if (isRecoverableSystemException) {
                Log.w("AuraLyricsApp", "Defensively caught transient system exception on thread [${thread.name}]: $message")
                return@setDefaultUncaughtExceptionHandler
            }

            // Crash-loop circuit breaker: if a fatal crash occurs during early startup (< 5s),
            // purge the persisted session snapshot so corrupted state can never cause a crash loop.
            val uptimeMs = (android.os.SystemClock.elapsedRealtime() - appStartElapsedMs).coerceAtLeast(0L)
            try {
                if (uptimeMs < 5000L) {
                    SessionStateStorage.clearSession(this)
                } else {
                    SessionStateStorage.flushSnapshot()
                }
            } catch (_: Throwable) {}

            Log.e("AuraLyricsApp", "Uncaught exception on thread [${thread.name}]: $message", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            SessionStateStorage.flushSnapshotAsync()
        }
        AlbumArtThemeManager.trimCaches(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        SessionStateStorage.flushSnapshotAsync()
        AlbumArtThemeManager.clearCaches()
    }
}
