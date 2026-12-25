package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.service.AodAutoPolicy
import com.example.service.AodLockscreenManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AodAutoLifecycleTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AodLockscreenManager.setAutoAodEnabled(context, false)
        AodLockscreenManager.setMainAppForeground(false)
        AodLockscreenManager.setAutoAodActivityActive(false)
        AodLockscreenManager.setDreamServiceActive(false)
    }

    @Test
    fun screenOffLaunchesOnlyWhenAutoEnabledAndMusicActivelyPlaying() {
        assertTrue(
            AodAutoPolicy.shouldLaunchOnScreenOff(
                autoEnabled = true,
                isMusicPlaying = true,
                canLaunchByPolicy = true
            )
        )
        assertFalse(
            "Must NOT launch AOD on screen-off when music is paused/stopped even with a cached song title",
            AodAutoPolicy.shouldLaunchOnScreenOff(
                autoEnabled = true,
                isMusicPlaying = false,
                canLaunchByPolicy = true
            )
        )
        assertFalse(
            AodAutoPolicy.shouldLaunchOnScreenOff(
                autoEnabled = false,
                isMusicPlaying = true,
                canLaunchByPolicy = true
            )
        )
        assertFalse(
            AodAutoPolicy.shouldLaunchOnScreenOff(
                autoEnabled = true,
                isMusicPlaying = true,
                canLaunchByPolicy = false
            )
        )
    }

    @Test
    fun playbackStartLaunchesOnlyWhenLockedAndRunningInBackground() {
        // Ideal case: phone locked, AuraLyrics running in background, AOD not yet visible
        assertTrue(
            AodAutoPolicy.shouldLaunchOnPlaybackStart(
                autoEnabled = true,
                isMusicPlaying = true,
                isDeviceLockedOrScreenOff = true,
                isMainAppForeground = false,
                isAodAlreadyVisible = false,
                canLaunchByPolicy = true
            )
        )
        // Phone unlocked -> do not hijack screen
        assertFalse(
            AodAutoPolicy.shouldLaunchOnPlaybackStart(
                autoEnabled = true,
                isMusicPlaying = true,
                isDeviceLockedOrScreenOff = false,
                isMainAppForeground = false,
                isAodAlreadyVisible = false,
                canLaunchByPolicy = true
            )
        )
        // AuraLyrics is already visible in foreground -> do not pop AOD over it
        assertFalse(
            AodAutoPolicy.shouldLaunchOnPlaybackStart(
                autoEnabled = true,
                isMusicPlaying = true,
                isDeviceLockedOrScreenOff = true,
                isMainAppForeground = true,
                isAodAlreadyVisible = false,
                canLaunchByPolicy = true
            )
        )
        // AOD already visible -> do not re-launch
        assertFalse(
            AodAutoPolicy.shouldLaunchOnPlaybackStart(
                autoEnabled = true,
                isMusicPlaying = true,
                isDeviceLockedOrScreenOff = true,
                isMainAppForeground = false,
                isAodAlreadyVisible = true,
                canLaunchByPolicy = true
            )
        )
    }

    @Test
    fun autoDismissClosesOnlyAutoLaunchedAodWhenPlaybackStops() {
        assertTrue(AodAutoPolicy.shouldDismissOnPlaybackStop(isManualPreview = false, isMusicPlaying = false))
        assertFalse(AodAutoPolicy.shouldDismissOnPlaybackStop(isManualPreview = false, isMusicPlaying = true))
        assertFalse(
            "Manual AOD preview opened by user must remain visible even when music stops",
            AodAutoPolicy.shouldDismissOnPlaybackStop(isManualPreview = true, isMusicPlaying = false)
        )
    }

    @Test
    fun dreamServiceDismissesOnlyAfterMusicPlayedAndStopped() {
        assertFalse(AodAutoPolicy.shouldDreamDismissOnPlaybackStop(sawPlaybackDuringSession = false, isMusicPlaying = false))
        assertFalse(AodAutoPolicy.shouldDreamDismissOnPlaybackStop(sawPlaybackDuringSession = true, isMusicPlaying = true))
        assertTrue(AodAutoPolicy.shouldDreamDismissOnPlaybackStop(sawPlaybackDuringSession = true, isMusicPlaying = false))
        assertEquals(2_500L, AodAutoPolicy.AUTO_DISMISS_GRACE_MS)
    }

    @Test
    fun autoAodManagerPersistsToggleAndTracksLifecycleFlags() {
        assertFalse(AodLockscreenManager.isAutoAodEnabled(context))
        AodLockscreenManager.setAutoAodEnabled(context, true)
        assertTrue(AodLockscreenManager.isAutoAodEnabled(context))
        assertTrue(AodLockscreenManager.isAutoAodTriggerEnabled.value)

        AodLockscreenManager.setAutoAodActivityActive(true)
        assertTrue(AodLockscreenManager.isAutoAodActivityActive.value)
        AodLockscreenManager.setAutoAodActivityActive(false)
        assertFalse(AodLockscreenManager.isAutoAodActivityActive.value)

        AodLockscreenManager.setMainAppForeground(true)
        assertTrue(AodLockscreenManager.isMainAppForeground.value)
        AodLockscreenManager.setMainAppForeground(false)
        assertFalse(AodLockscreenManager.isMainAppForeground.value)
    }
}
