package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.api.LrcLibClient
import com.example.api.SharedHttpClient
import com.example.data.SyncedLyricLine
import com.example.data.TimedLine
import com.example.security.AesGcmEndpointVault
import com.example.security.AesGcmEndpointVault.EndpointId
import com.example.service.AudioCaptureService
import com.example.service.FloatingOverlayService
import com.example.service.MediaStateHolder
import com.example.service.SessionStateStorage
import com.example.ui.components.splitGraphemeClusters
import com.example.ui.theme.AlbumArtThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AuditFixesRegressionTest {

    @Test
    fun splitGraphemeClusters_preservesEmojiSurrogatesAndDevanagariMatras() {
        val emojiClusters = splitGraphemeClusters("a🎵b")
        assertEquals(listOf("a", "🎵", "b"), emojiClusters)

        val hindiClusters = splitGraphemeClusters("मेरा")
        assertEquals(listOf("मे", "रा"), hindiClusters)
    }

    @Test
    fun devanagariPhonemeTable_mapsExtendedCharacters() {
        assertEquals("Om", SyncedLyricLine.transliterateToRoman("ॐ"))
        assertTrue(SyncedLyricLine.transliterateToRoman("ङ").lowercase().contains("ng"))
        assertTrue(SyncedLyricLine.transliterateToRoman("ञ").lowercase().contains("ny"))
        assertTrue(SyncedLyricLine.transliterateToRoman("ळ").lowercase().contains("l"))
        assertTrue(SyncedLyricLine.transliterateToRoman("ऑ").lowercase().contains("o"))
        assertTrue(SyncedLyricLine.transliterateToRoman("ऍ").lowercase().contains("e"))
    }

    @Test
    fun buildBetterOrBiniQueryUrl_selectsCorrectSeparator() {
        val plainUrl = LrcLibClient.buildBetterOrBiniQueryUrl(
            baseUrl = "https://example.com/getLyrics/",
            artist = "Artist",
            title = "Song",
            durationSecs = 180L
        )
        assertTrue(plainUrl.startsWith("https://example.com/getLyrics/?s=Song"))
        assertTrue(plainUrl.contains("&a=Artist"))
        assertTrue(plainUrl.contains("&d=180"))
        assertFalse(plainUrl.contains("??"))

        val existingQueryUrl = LrcLibClient.buildBetterOrBiniQueryUrl(
            baseUrl = "https://example.com/getLyrics?v=2",
            artist = "Artist",
            title = "Song",
            durationSecs = null
        )
        assertTrue(existingQueryUrl.startsWith("https://example.com/getLyrics?v=2&s=Song"))
        assertFalse(existingQueryUrl.contains("?s=Song"))
    }

    @Test
    fun overlayBoundsHelpers_doNotThrowOnTinyWindows() {
        val bubbleY = FloatingOverlayService.computeSafeBubbleY(
            preferredY = 50,
            screenHeight = 100,
            bubbleSizePx = 120,
            minMarginPx = 240
        )
        assertEquals(0, bubbleY)

        val widthPx = FloatingOverlayService.computeSafeOverlayWidthPx(
            requestedWidthDp = 340f,
            density = 3f,
            screenWidth = 200
        )
        assertTrue(widthPx in 1..192)
    }

    @Test
    fun sessionStateStorage_preserves15sOffsetAndGatesColdStartWrites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SessionStateStorage.attachContext(context)
        SessionStateStorage.clearSession(context)
        SessionStateStorage.resetRestoreGateForTest(completed = false)

        MediaStateHolder.updatePlayback(
            title = "Saved Track",
            artist = "Saved Artist",
            lengthMs = 180_000L,
            preloadedLyrics = listOf(TimedLine(0L, "Hello world"))
        )
        MediaStateHolder.setLyricsOffset(12_500L)

        // Write is ignored while restore gate is closed
        SessionStateStorage.flushSnapshot()
        assertNull(SessionStateStorage.readSnapshot(context))

        // Open gate and flush: full +12500ms offset must persist without clamping at 10000ms
        SessionStateStorage.resetRestoreGateForTest(completed = true)
        SessionStateStorage.flushSnapshot()
        val restored = SessionStateStorage.readSnapshot(context)
        assertEquals("Saved Track", restored?.title)
        assertEquals(12_500L, restored?.lyricsOffsetMs)

        // Out-of-bounds offset clamps to MAX_OFFSET_MS (15000L)
        MediaStateHolder.setLyricsOffset(30_000L)
        SessionStateStorage.flushSnapshot()
        assertEquals(SessionStateStorage.MAX_OFFSET_MS, SessionStateStorage.readSnapshot(context)?.lyricsOffsetMs)
    }

    @Test
    fun audioCaptureService_clearActiveMatchResetsState() {
        AudioCaptureService.clearActiveMatch()
        assertNull(AudioCaptureService.activeMatch.value)
    }

    @Test
    fun aesGcmEndpointVault_unsealIsStableAcrossRepeatedCalls() {
        val first = AesGcmEndpointVault.unseal(EndpointId.ITUNES_SEARCH)
        val second = AesGcmEndpointVault.unseal(EndpointId.ITUNES_SEARCH)
        assertTrue(first.startsWith("https://"))
        assertEquals(first, second)
    }

    @Test
    fun sharedHttpClient_executeCancellable_cancelsUnderlyingCallOnJobCancel() = runBlocking {
        val started = CountDownLatch(1)
        val callCanceled = AtomicBoolean(false)
        val testClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val call = chain.call()
                started.countDown()
                val deadline = System.currentTimeMillis() + 3_000L
                while (!call.isCanceled() && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(15L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
                callCanceled.set(call.isCanceled())
                throw IOException("aborted")
            }
            .build()

        val req = Request.Builder().url("https://example.invalid/slow").build()
        val job = launch(Dispatchers.IO) {
            SharedHttpClient.executeCancellable(testClient, req)
        }
        assertTrue("Request did not start in time", started.await(2, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        // Wait briefly for interceptor loop to observe cancellation flag
        var waitedMs = 0L
        while (!callCanceled.get() && waitedMs < 1_000L) {
            delay(20L)
            waitedMs += 20L
        }
        assertTrue("Expected OkHttp call to be canceled when coroutine was canceled", callCanceled.get())
    }

    @Test
    fun albumArtThemeManager_onTrackMetadataChanged_appliesNewTrackDeterministically() {
        AlbumArtThemeManager.clearCaches()
        AlbumArtThemeManager.onTrackMetadataChanged("Track One", "Artist A")
        val firstArgb = AlbumArtThemeManager.extractedColorArgb.value
        AlbumArtThemeManager.onTrackMetadataChanged("Completely Different Song", "Artist Z")
        val secondArgb = AlbumArtThemeManager.extractedColorArgb.value
        assertTrue(firstArgb != 0L)
        assertTrue(secondArgb != 0L)
    }
}
