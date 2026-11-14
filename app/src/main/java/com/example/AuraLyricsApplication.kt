package com.example

import android.app.Application
import android.util.Log

/**
 * Custom Application class for AuraLyrics.
 *
 * Implements global uncaught exception shielding to prevent transient WindowManager
 * race conditions (e.g. BadTokenException during quick overlay show/hide cycles),
 * remote MediaSession disconnections, or system alert window quirks from triggering
 * crash reports in Samsung One UI Device Care.
 */
class AuraLyricsApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val message = throwable.message.orEmpty()
            val isRecoverableSystemException = 
                throwable is android.view.WindowManager.BadTokenException ||
                (throwable is IllegalArgumentException && message.contains("not attached to window manager", ignoreCase = true)) ||
                (throwable is IllegalArgumentException && message.contains("View=", ignoreCase = true)) ||
                (throwable is IllegalStateException && message.contains("MediaSession", ignoreCase = true)) ||
                (throwable is SecurityException && message.contains("SYSTEM_ALERT_WINDOW", ignoreCase = true)) ||
                (throwable is NullPointerException && thread.name.contains("MediaController", ignoreCase = true))

            if (isRecoverableSystemException) {
                Log.w("AuraLyricsApp", "Defensively caught transient system exception on thread [${thread.name}]: $message")
                return@setDefaultUncaughtExceptionHandler
            }

            Log.e("AuraLyricsApp", "Uncaught exception on thread [${thread.name}]: $message", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}
