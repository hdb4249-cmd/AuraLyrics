package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.api.GeminiClient
import com.example.api.LrcLibClient
import com.example.data.TimedLine
import com.example.data.TimedWord
import com.example.data.UserSettingsEntity
import com.example.service.AudioCaptureService
import com.example.service.MediaStateHolder
import com.example.service.SessionStateStorage
import com.example.ui.components.computeCenterScrollOffsetPx
import com.example.ui.components.computeLyricsCenterContentPaddingDp
import com.example.ui.components.resolveEffectiveAodEffect
import com.example.ui.theme.AlbumArtThemeManager
import com.example.util.DominantColorExtractor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackAndPersistenceRegressionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        MediaStateHolder.resetForTest()
        SessionStateStorage.clearSession(context)
    }

    @After
    fun tearDown() {
        MediaStateHolder.resetForTest()
        SessionStateStorage.clearSession(context)
    }

    @Test
    fun sessionStateStorage_roundtripRestoresFullPlaybackAndLyricsSnapshot() {
        // 1. Populate MediaStateHolder with rich playback and word-synced lyrics
        val testWords = listOf(
            TimedWord(word = "Starboy", startMs = 12000L, endMs = 12800L),
            TimedWord(word = "vibes", startMs = 12800L, endMs = 13500L)
        )
        val testLines = listOf(
            TimedLine(
                timeMs = 12000L,
                text = "Starboy vibes",
                translation = "Feeling energetic",
                romanization = "",
                durationMs = 2500L,
                meaning = "Confidence",
                nativeText = "Starboy vibes",
                words = testWords
            ),
            TimedLine(
                timeMs = 15000L,
                text = "Next line in chorus",
                translation = "Next chorus",
                romanization = "",
                durationMs = 3000L,
                meaning = "",
                nativeText = "Next line in chorus",
                words = emptyList()
            )
        )

        MediaStateHolder.updateFromNotification(
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy Deluxe",
            position = 45000L,
            isPlaying = true,
            receivedDuration = 230000L,
            artUrl = "https://example.com/starboy.jpg",
            sourceApp = "Spotify",
            sourcePackage = "com.spotify.music"
        )
        MediaStateHolder.setLyricsList(testLines)
        MediaStateHolder.setLyricsOffset(350L)
        MediaStateHolder.setWordByWordSync(true)
        MediaStateHolder.setUseNativeScript(true)
        MediaStateHolder.setShowMeaning(true)
        MediaStateHolder.setShowTranslation(true)

        // 2. Flush snapshot to SharedPreferences (simulating onTrimMemory or onStop)
        SessionStateStorage.flushSnapshotForTest(context)

        // 3. Simulate process termination and recreation by resetting state holder
        MediaStateHolder.resetForTest()
        assertEquals("", MediaStateHolder.currentTitle.value)
        assertTrue(MediaStateHolder.lyrics.value.isEmpty())
        assertEquals(0L, MediaStateHolder.playbackProgress.value)

        // 4. Restore session via SessionStateStorage
        SessionStateStorage.initAndRestore(context)

        // 5. Assert all critical playback and lyric details survived process death
        assertEquals("Starboy", MediaStateHolder.currentTitle.value)
        assertEquals("The Weeknd", MediaStateHolder.currentArtist.value)
        assertEquals("Starboy Deluxe", MediaStateHolder.currentAlbum.value)
        assertEquals("https://example.com/starboy.jpg", MediaStateHolder.albumArtUrl.value)
        assertEquals(230000L, MediaStateHolder.duration.value)
        assertEquals(45000L, MediaStateHolder.playbackProgress.value)
        assertEquals(350L, MediaStateHolder.lyricsOffset.value)
        assertEquals("Spotify", MediaStateHolder.sourceAppName.value)
        assertTrue(MediaStateHolder.useNativeScript.value)
        assertTrue(MediaStateHolder.showMeaning.value)
        assertTrue(MediaStateHolder.showTranslation.value)
        assertTrue(MediaStateHolder.isWordByWordSync.value)

        val restoredLyrics = MediaStateHolder.lyrics.value
        assertEquals(2, restoredLyrics.size)
        assertEquals("Starboy vibes", restoredLyrics[0].text)
        assertEquals("Feeling energetic", restoredLyrics[0].translation)
        assertEquals(2, restoredLyrics[0].words.size)
        assertEquals("Starboy", restoredLyrics[0].words[0].word)
        assertEquals(12000L, restoredLyrics[0].words[0].startMs)
        assertEquals(12800L, restoredLyrics[0].words[0].endMs)
    }

    @Test
    fun aodQuickSettings_survivesSaveAndReadWithoutBlockingCoroutines() {
        val original = UserSettingsEntity(
            selectedTheme = "Neon Horizon",
            isDynamicTheme = true,
            selectedFont = "Caveat",
            aodStyle = "Cyber Deck",
            lyricsFontSize = 26f,
            lyricsFontWeight = "Bold",
            lyricsDisplayStyle = "Compact",
            aodLyricsAlignment = "Center",
            aodLyricsLineMode = "Single Line",
            aodBackgroundEffect = "comets",
            aodEffectsEnabled = false,
            screenSaver = "Purple Aurora Waves",
            aodBrightnessMode = "Adaptive",
            aodManualBrightness = 0.45f,
            aodRespectBatterySaver = true,
            aodRespectSystemAod = false,
            aodForceWhenNoSystemAod = true,
            aodOledPowerSaver = true,
            isAllCapsLyrics = true,
            showTranslationInAod = true,
            showMeaningInAod = false
        )

        SessionStateStorage.saveAodQuickSettings(context, original)
        val restored = SessionStateStorage.loadAodQuickSettings(context)

        assertEquals(original.selectedTheme, restored.selectedTheme)
        assertEquals(original.isDynamicTheme, restored.isDynamicTheme)
        assertEquals(original.selectedFont, restored.selectedFont)
        assertEquals(original.aodStyle, restored.aodStyle)
        assertEquals(original.lyricsFontSize, restored.lyricsFontSize, 0.01f)
        assertEquals(original.lyricsFontWeight, restored.lyricsFontWeight)
        assertEquals(original.aodLyricsLineMode, restored.aodLyricsLineMode)
        assertEquals(original.aodBackgroundEffect, restored.aodBackgroundEffect)
        assertEquals(original.aodEffectsEnabled, restored.aodEffectsEnabled)
        assertEquals(original.screenSaver, restored.screenSaver)
        assertEquals(original.aodBrightnessMode, restored.aodBrightnessMode)
        assertEquals(original.aodManualBrightness, restored.aodManualBrightness, 0.01f)
        assertEquals(original.aodRespectBatterySaver, restored.aodRespectBatterySaver)
        assertEquals(original.aodForceWhenNoSystemAod, restored.aodForceWhenNoSystemAod)
        assertTrue(restored.aodOledPowerSaver)
        assertEquals(original.isAllCapsLyrics, restored.isAllCapsLyrics)
        assertTrue(restored.showTranslationInAod)
        assertFalse(restored.showMeaningInAod)
    }

    @Test
    fun lyricsScrollCentering_computesCenteredOffsetsAndSymmetricPadding() {
        // Tiny container clamps to minimum 20.dp
        assertEquals(20.dp, computeLyricsCenterContentPaddingDp(32.dp))
        // Standard 140.dp floating panel -> exact half height (70.dp) so index 0 centers cleanly
        assertEquals(70.dp, computeLyricsCenterContentPaddingDp(140.dp))

        // Floating panel where viewport = 420px, beforeContentPadding = 210px (half height), itemHeight = 90px
        // Desired top from viewport start = 210 - 45 = 165px
        // Desired offset relative to content start (210px) = -45px -> scrollOffset = +45 (non-negative, never clamped at index 0!)
        assertEquals(
            45,
            computeCenterScrollOffsetPx(
                viewportHeightPx = 420,
                beforeContentPaddingPx = 210,
                itemSizePx = 90
            )
        )

        // Fullscreen / custom padding where viewport = 600px, padding = 200px, itemHeight = 80px
        assertEquals(
            -60,
            computeCenterScrollOffsetPx(
                viewportHeightPx = 600,
                beforeContentPaddingPx = 200,
                itemSizePx = 80
            )
        )

        // When viewportHeightPx is invalid (0), cleanly returns 0
        assertEquals(0, computeCenterScrollOffsetPx(0, 100, 60))
    }

    @Test
    fun resolveEffectiveAodEffect_respectsToggleSyncAndOledOffModes() {
        assertEquals(
            "None",
            resolveEffectiveAodEffect(
                aodEffectsEnabled = false,
                aodBackgroundEffect = "Sync with In-App",
                inAppEffect = "Spectrum Waves"
            )
        )
        assertEquals(
            "None",
            resolveEffectiveAodEffect(
                aodEffectsEnabled = true,
                aodBackgroundEffect = "OLED Black",
                inAppEffect = "Spectrum Waves"
            )
        )
        assertEquals(
            "None",
            resolveEffectiveAodEffect(
                aodEffectsEnabled = true,
                aodBackgroundEffect = "None",
                inAppEffect = "Spectrum Waves"
            )
        )
        assertEquals(
            "Spectrum Waves",
            resolveEffectiveAodEffect(
                aodEffectsEnabled = true,
                aodBackgroundEffect = "Sync with In-App",
                inAppEffect = "Spectrum Waves"
            )
        )
        assertEquals(
            "Velvet Aura",
            resolveEffectiveAodEffect(
                aodEffectsEnabled = true,
                aodBackgroundEffect = "Velvet Aura",
                inAppEffect = "Spectrum Waves"
            )
        )
    }

    @Test
    fun transportControls_shieldThrowingExceptionsAndSafelyClampValues() {
        MediaStateHolder.updateFromNotification(
            title = "Track A",
            artist = "Artist A",
            position = 20000L,
            isPlaying = true,
            receivedDuration = 180000L
        )

        // 1. Exception shielding on all transport actions
        MediaStateHolder.onPlayPauseAction = { throw RuntimeException("Dead binder") }
        MediaStateHolder.onNextTrackAction = { throw IllegalStateException("Controller invalid") }
        MediaStateHolder.onPreviousTrackAction = { throw NullPointerException("Session gone") }
        MediaStateHolder.onSeekToAction = { throw UnsupportedOperationException("Seek unhandled") }

        var refreshInvoked = 0
        MediaStateHolder.onRefreshSessionsAction = { refreshInvoked++ }

        // Must not crash when callbacks throw
        MediaStateHolder.triggerPlayPause()
        MediaStateHolder.triggerNextTrack()
        MediaStateHolder.triggerPreviousTrack()

        assertTrue("Refreshing active sessions must be attempted when callbacks fail", refreshInvoked > 0)

        // 2. Seeking clamps boundary values cleanly
        MediaStateHolder.triggerSeekTo(-5000L)
        assertEquals(0L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.triggerSeekTo(9999999L)
        assertEquals(180000L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.triggerSeekTo(60000L)
        assertEquals(60000L, MediaStateHolder.playbackProgress.value)
    }

    @Test
    fun demoPlayer_handlesNextAndPreviousTransitionsWithoutCrashing() {
        MediaStateHolder.loadDemoTrack(0)
        assertEquals("Blinding Lights", MediaStateHolder.currentTitle.value)
        assertEquals("Demo Player", MediaStateHolder.sourceAppName.value)

        // Pause Demo Player and trigger next — should advance even while paused
        MediaStateHolder.setPlaying(false)
        MediaStateHolder.triggerNextTrack()
        assertEquals("Stay", MediaStateHolder.currentTitle.value)

        MediaStateHolder.triggerNextTrack()
        assertEquals("As It Was", MediaStateHolder.currentTitle.value)

        MediaStateHolder.triggerPreviousTrack()
        assertEquals("Stay", MediaStateHolder.currentTitle.value)
    }

    @Test
    fun albumArtThemeManager_enforcesBoundedLruCacheAndTrimsOnLowMemory() {
        // Insert 35 tracks to exceed MAX_PALETTE_CACHE_SIZE (24)
        for (i in 1..35) {
            AlbumArtThemeManager.onTrackMetadataChanged("Song $i", "Artist $i")
        }

        val cacheSize = AlbumArtThemeManager.cacheSizeForTest()
        assertTrue("Cache size must be bounded by MAX_PALETTE_CACHE_SIZE (24), but was $cacheSize", cacheSize <= 24)

        // Complete memory trim should purge palette cache
        @Suppress("DEPRECATION")
        AlbumArtThemeManager.trimCaches(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(0, AlbumArtThemeManager.cacheSizeForTest())
    }

    @Test
    fun dominantColorExtractor_handlesRecycledAndHardwareBitmapsSafely() = runBlocking {
        val testBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val palette = DominantColorExtractor.extractFromBitmap(testBmp)
        assertNotNull(palette)
        assertNotNull(palette.dominantColor)
        assertNotNull(palette.vibrantPrimary)

        // Mark recycled and verify fallback without crashing
        testBmp.recycle()
        assertTrue(testBmp.isRecycled)

        val fallbackPalette = DominantColorExtractor.extractFromBitmap(testBmp)
        assertEquals(DominantColorExtractor.defaultPalette, fallbackPalette)
    }

    @Test
    fun externalLiveSync_acceptsBlankArtistJumpsToLineAndExtendsDuration() {
        MediaStateHolder.updatePlayback(
            title = "Blinding Lights",
            artist = "",
            lengthMs = 180000L,
            sourceLabel = "Manual Search"
        )
        assertEquals("", MediaStateHolder.currentArtist.value)
        assertTrue(MediaStateHolder.isExternalStandaloneMode())
        assertTrue(MediaStateHolder.isExternalAudioSessionActive())

        val longLines = listOf(
            TimedLine(timeMs = 10000L, text = "Intro line", durationMs = 4000L),
            TimedLine(timeMs = 92000L, text = "Mid chorus line", durationMs = 5000L),
            TimedLine(timeMs = 215000L, text = "Outro line", durationMs = 5000L)
        )
        MediaStateHolder.setLyricsList(longLines)
        assertTrue(
            "Duration must automatically extend past final lyric line",
            MediaStateHolder.duration.value >= 215000L + 5000L + 8000L
        )

        MediaStateHolder.setLyricsOffset(2400L)
        MediaStateHolder.setPlaying(false)
        MediaStateHolder.syncToLine(92000L)

        assertEquals(92000L, MediaStateHolder.playbackProgress.value)
        assertEquals(0L, MediaStateHolder.lyricsOffset.value)
        assertTrue(MediaStateHolder.isPlaying.value)
    }

    @Test
    fun externalStandaloneMode_isolatesTransportControlsFromThirdPartyPlayers() {
        var thirdPartyPlayPauseCalled = 0
        var thirdPartySeekCalled = 0
        var thirdPartyNextCalled = 0
        var thirdPartyPrevCalled = 0

        MediaStateHolder.onPlayPauseAction = { thirdPartyPlayPauseCalled++ }
        MediaStateHolder.onSeekToAction = { thirdPartySeekCalled++ }
        MediaStateHolder.onNextTrackAction = { thirdPartyNextCalled++ }
        MediaStateHolder.onPreviousTrackAction = { thirdPartyPrevCalled++ }

        MediaStateHolder.updatePlayback(
            title = "Custom External Song",
            artist = "Live Artist",
            lengthMs = 200000L,
            sourceLabel = "Manual Search"
        )
        assertTrue(MediaStateHolder.isPlaying.value)

        MediaStateHolder.triggerPlayPause()
        assertFalse(MediaStateHolder.isPlaying.value)

        MediaStateHolder.triggerSeekTo(45000L)
        assertEquals(45000L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.nudgePlaybackProgress(5000L)
        assertEquals(50000L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.triggerNextTrack()
        assertEquals(55000L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.triggerPreviousTrack()
        assertEquals(50000L, MediaStateHolder.playbackProgress.value)

        assertEquals(0, thirdPartyPlayPauseCalled)
        assertEquals(0, thirdPartySeekCalled)
        assertEquals(0, thirdPartyNextCalled)
        assertEquals(0, thirdPartyPrevCalled)
    }

    @Test
    fun metadataSanitizer_stripsPlaceholderTokensWhilePreservingRealArtists() {
        assertEquals("", LrcLibClient.sanitizeMetadataToken("Unknown Artist"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("unknown"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("Music Player"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("External Source"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("Manual Search"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("Song Identifier"))
        assertEquals("", LrcLibClient.sanitizeMetadataToken("Various Artists"))
        assertEquals("The Weeknd", LrcLibClient.sanitizeMetadataToken("The Weeknd"))
        assertEquals("Starboy", LrcLibClient.sanitizeMetadataToken("Starboy (feat. Daft Punk)"))
    }

    @Test
    fun audioCaptureHelpers_buildValidWavHeaderComputeRmsAndMatchLyricPhrase() {
        val samples = ShortArray(400) { idx -> if (idx % 2 == 0) 20000 else -20000 }
        val wav = AudioCaptureService.buildPcmWavBytes(samples, AudioCaptureService.WAV_SAMPLE_RATE_HZ)

        assertEquals(44 + samples.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val sampleRate = (wav[24].toInt() and 0xFF) or
            ((wav[25].toInt() and 0xFF) shl 8) or
            ((wav[26].toInt() and 0xFF) shl 16) or
            ((wav[27].toInt() and 0xFF) shl 24)
        assertEquals(14700, sampleRate)

        val dataSize = (wav[40].toInt() and 0xFF) or
            ((wav[41].toInt() and 0xFF) shl 8) or
            ((wav[42].toInt() and 0xFF) shl 16) or
            ((wav[43].toInt() and 0xFF) shl 24)
        assertEquals(samples.size * 2, dataSize)

        val silentRms = AudioCaptureService.computePcmRms(ShortArray(128), 128)
        assertEquals(0f, silentRms, 0.0001f)

        val loudRms = AudioCaptureService.computePcmRms(samples, samples.size)
        assertTrue("Expected high RMS for loud signal, was $loudRms", loudRms > 0.5f)

        val lines = listOf(
            TimedLine(timeMs = 10000L, text = "I look around and"),
            TimedLine(timeMs = 34000L, text = "Sin City's cold and empty"),
            TimedLine(timeMs = 62000L, text = "I said ooh I'm blinded by the lights")
        )
        val estimatedOffset = AudioCaptureService.estimateLyricOffsetFromPhrase(
            lines = lines,
            matchedLyric = "blinded by the lights",
            fallbackDurationMs = 200000L
        )
        assertEquals(64500L, estimatedOffset)
    }

    @Test
    fun geminiClient_parsesIdentifiedTrackJsonWithAndWithoutMarkdownFences() {
        val fenced = """
            ```json
            {"recognized":true,"title":"Blinding Lights","artist":"The Weeknd","album":"After Hours","matchedLyric":"blinded by the lights","confidence":0.94}
            ```
        """.trimIndent()
        val parsed = GeminiClient.parseIdentifiedTrackJson(fenced)
        assertNotNull(parsed)
        assertEquals("Blinding Lights", parsed?.title)
        assertEquals("The Weeknd", parsed?.artist)
        assertEquals("After Hours", parsed?.album)
        assertEquals("blinded by the lights", parsed?.matchedLyric)
        assertEquals(0.94f, parsed?.confidence ?: 0f, 0.001f)

        val unrecognized = """{"recognized":false,"title":"Blinding Lights","artist":"The Weeknd","confidence":0.9}"""
        assertNull(GeminiClient.parseIdentifiedTrackJson(unrecognized))

        val lowConfidence = """{"recognized":true,"title":"Unknown","artist":"","confidence":0.15}"""
        assertNull(GeminiClient.parseIdentifiedTrackJson(lowConfidence))
    }
}
