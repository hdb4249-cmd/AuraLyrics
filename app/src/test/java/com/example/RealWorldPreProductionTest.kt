package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.TimedLine
import com.example.service.AudioCaptureService
import com.example.service.MediaStateHolder
import com.example.service.SystemAodSyncManager
import org.junit.After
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
class RealWorldPreProductionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        MediaStateHolder.resetForTest()
    }

    @After
    fun tearDown() {
        AudioCaptureService.stopCapture(context)
        MediaStateHolder.resetForTest()
    }

    @Test
    fun secondaryNotificationWithoutDurationPreservesLongTrackDuration() {
        // Initial MediaSession reports a 5-minute track (300,000 ms)
        MediaStateHolder.updateFromNotification(
            title = "Bohemian Rhapsody",
            artist = "Queen",
            album = "A Night at the Opera",
            position = 210_000L,
            isPlaying = true,
            receivedDuration = 354_000L,
            sourceApp = "Spotify"
        )
        assertEquals(354_000L, MediaStateHolder.duration.value)
        assertEquals(210_000L, MediaStateHolder.playbackProgress.value)

        // Secondary notification or broadcast omits duration (0L)
        MediaStateHolder.updateFromNotification(
            title = "Bohemian Rhapsody",
            artist = "Queen",
            position = 215_000L,
            isPlaying = true,
            receivedDuration = 0L,
            sourceApp = "Spotify"
        )
        assertEquals(
            "Same-track update without duration must preserve existing 354s duration instead of shrinking to 180s",
            354_000L,
            MediaStateHolder.duration.value
        )
        assertEquals(215_000L, MediaStateHolder.playbackProgress.value)

        // Brand-new track with unknown duration safely falls back to 180s
        MediaStateHolder.updateFromNotification(
            title = "Another One Bites the Dust",
            artist = "Queen",
            position = 1_000L,
            isPlaying = true,
            receivedDuration = 0L,
            sourceApp = "Spotify"
        )
        assertEquals(180_000L, MediaStateHolder.duration.value)
    }

    @Test
    fun builtInCatalogNeverHijacksUnrelatedSubstringTitles() {
        // Must NOT hijack unrelated songs whose titles are substrings of built-in tracks
        assertFalse(
            MediaStateHolder.matchesBuiltInCatalog("Blinding Lights", "The Weeknd", "Lights", "Ellie Goulding")
        )
        assertFalse(
            MediaStateHolder.matchesBuiltInCatalog("Love Me Not", "Ravyn Lenae", "Love", "Kendrick Lamar")
        )
        assertFalse(
            MediaStateHolder.matchesBuiltInCatalog("Love Me Not", "Ravyn Lenae", "Love Me", "Lil Wayne")
        )
        assertFalse(
            MediaStateHolder.matchesBuiltInCatalog("Blinding Lights", "The Weeknd", "Blinding Lights", "Cover Band")
        )

        // Must match exact title + compatible artist or exact title when artist is absent
        assertTrue(
            MediaStateHolder.matchesBuiltInCatalog("Blinding Lights", "The Weeknd", "blinding lights", "the weeknd")
        )
        assertTrue(
            MediaStateHolder.matchesBuiltInCatalog("Choo Lo", "The Local Train", "Choo Lo", "")
        )
    }

    @Test
    fun offlinePreloadedFavoriteAndCandidateLyricsAreNotOverwritten() {
        val savedLines = listOf(
            TimedLine(timeMs = 5_000L, text = "First saved offline line", durationMs = 4_000L),
            TimedLine(timeMs = 195_000L, text = "Final chorus past 3 minutes", durationMs = 6_000L)
        )

        MediaStateHolder.updatePlayback(
            title = "Offline Favorite Song",
            artist = "Indie Artist",
            lengthMs = 180_000L,
            sourceLabel = "Saved Favorite",
            preloadedLyrics = savedLines
        )

        assertEquals(2, MediaStateHolder.lyrics.value.size)
        assertEquals("First saved offline line", MediaStateHolder.lyrics.value[0].text)
        assertFalse("Preloaded offline favorite should not show loading spinner", MediaStateHolder.isLoadingLyrics.value)
        assertTrue(
            "Duration should automatically cover final lyric line past 3 minutes",
            MediaStateHolder.duration.value >= 201_000L
        )

        // Applying user-selected candidate cancels loading and retains candidate lines
        val chosenCandidate = listOf(
            TimedLine(timeMs = 1_000L, text = "Acoustic version line 1", durationMs = 3_000L),
            TimedLine(timeMs = 4_000L, text = "Acoustic version line 2", durationMs = 3_000L)
        )
        MediaStateHolder.updateFromNotification(
            title = "Acoustic Track",
            artist = "Singer",
            position = 0L,
            isPlaying = true,
            receivedDuration = 210_000L,
            sourceApp = "Manual Search"
        )
        MediaStateHolder.applyCandidateLyrics(chosenCandidate)
        assertFalse(MediaStateHolder.isLoadingLyrics.value)
        assertEquals(2, MediaStateHolder.lyrics.value.size)
        assertEquals("Acoustic version line 1", MediaStateHolder.lyrics.value[0].text)
    }

    @Test
    fun aodSensorsAreReferenceCountedAndOffOutsideAod() {
        SystemAodSyncManager.init(context)
        assertFalse("Sensors must not stay registered outside AOD", SystemAodSyncManager.isSensorsActiveForTest())

        SystemAodSyncManager.acquireAodSensors(context)
        assertTrue("Sensors should activate when AOD opens", SystemAodSyncManager.isSensorsActiveForTest())

        // Second concurrent AOD client (e.g., preview + activity transition)
        SystemAodSyncManager.acquireAodSensors(context)
        SystemAodSyncManager.releaseAodSensors()
        assertTrue("Sensors should stay active until last AOD surface disposes", SystemAodSyncManager.isSensorsActiveForTest())

        SystemAodSyncManager.releaseAodSensors()
        assertFalse("Sensors must unregister once all AOD surfaces close", SystemAodSyncManager.isSensorsActiveForTest())

        // Lux tier quantization covers dark bedroom -> daylight transitions
        assertEquals(0, SystemAodSyncManager.ambientLuxTier(1.5f))
        assertEquals(1, SystemAodSyncManager.ambientLuxTier(15f))
        assertEquals(2, SystemAodSyncManager.ambientLuxTier(60f))
        assertEquals(3, SystemAodSyncManager.ambientLuxTier(250f))
        assertEquals(4, SystemAodSyncManager.ambientLuxTier(1000f))
    }

    @Test
    fun audioCaptureWithoutMicPermissionFallsBackSafelyWithoutCrashing() {
        // Without RECORD_AUDIO granted in Robolectric default environment, startCapture must not crash
        // or throw SecurityException trying to launch a microphone foreground service on Android 14+.
        AudioCaptureService.startCapture(context)
        AudioCaptureService.stopCapture(context)
        assertFalse(AudioCaptureService.isCapturing.value)
    }
}
