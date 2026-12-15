package com.example

import com.example.api.GeminiClient
import com.example.api.MetadataCandidate
import com.example.api.MusicMetadataAligner
import com.example.data.TimedLine
import com.example.service.AudioCaptureService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SongIdentifierAlignmentTest {

    @Test
    fun scoreMetadataCandidate_prefersRequestedVersionAndPenalizesKaraoke() {
        val original = MetadataCandidate(
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationSecs = 200L,
            coverUrl = "https://example.com/orig.jpg",
            providerName = "iTunes"
        )
        val remix = MetadataCandidate(
            title = "Blinding Lights (Slowed + Reverb)",
            artist = "The Weeknd",
            album = "After Hours Remixes",
            durationSecs = 235L,
            coverUrl = "https://example.com/remix.jpg",
            providerName = "Deezer"
        )
        val karaoke = MetadataCandidate(
            title = "Blinding Lights (Karaoke Tribute)",
            artist = "Karaoke Stars",
            album = "Top Karaoke Hits",
            durationSecs = 200L,
            coverUrl = "",
            providerName = "MusicBrainz"
        )

        val studioOrigScore = MusicMetadataAligner.scoreMetadataCandidate(
            candidate = original,
            titleHint = "Blinding Lights",
            artistHint = "The Weeknd"
        )
        val studioKaraokeScore = MusicMetadataAligner.scoreMetadataCandidate(
            candidate = karaoke,
            titleHint = "Blinding Lights",
            artistHint = "The Weeknd"
        )
        assertTrue(
            "Studio track ($studioOrigScore) must outscore karaoke tribute ($studioKaraokeScore)",
            studioOrigScore > studioKaraokeScore
        )

        val remixQueryOrigScore = MusicMetadataAligner.scoreMetadataCandidate(
            candidate = original,
            titleHint = "Blinding Lights",
            artistHint = "The Weeknd",
            versionHint = "Slowed"
        )
        val remixQueryRemixScore = MusicMetadataAligner.scoreMetadataCandidate(
            candidate = remix,
            titleHint = "Blinding Lights",
            artistHint = "The Weeknd",
            versionHint = "Slowed"
        )
        assertTrue(
            "Slowed cut ($remixQueryRemixScore) must outscore studio cut ($remixQueryOrigScore) when Slowed requested",
            remixQueryRemixScore > remixQueryOrigScore
        )
    }

    @Test
    fun alignPlaybackTimestampMs_disambiguatesRepeatedChorusAndCompensatesLatency() {
        val lines = listOf(
            TimedLine(timeMs = 15_000L, text = "Verse one intro line", durationMs = 4000L),
            TimedLine(timeMs = 45_000L, text = "Ooh I'm blinded by the lights", durationMs = 4000L),
            TimedLine(timeMs = 49_000L, text = "No I can't sleep until I feel your touch", durationMs = 4000L),
            TimedLine(timeMs = 105_000L, text = "Second verse comes in now", durationMs = 4000L),
            TimedLine(timeMs = 135_000L, text = "Ooh I'm blinded by the lights", durationMs = 4000L),
            TimedLine(timeMs = 139_000L, text = "No I can't sleep until I feel your touch", durationMs = 4000L)
        )

        // Repeated chorus near 136s + 1500ms latency since capture midpoint -> should lock onto index 4 (135s chorus), NOT 45s
        val result = MusicMetadataAligner.alignPlaybackTimestampMs(
            lines = lines,
            matchedLyric = "blinded by the lights",
            secondaryLyric = "can't sleep until I feel your touch",
            aiEstimatedTimestampMs = 136_000L,
            fallbackDurationMs = 200_000L,
            elapsedSinceClipMidpointMs = 1500L
        )

        assertEquals(4, result.matchedLineIndex)
        assertEquals("lyric_sequence_chorus_disambiguated", result.alignmentMethod)
        // Expected: line 135_000 + midpoint (2000) + latency (1500) = 138_500
        assertEquals(138_500L, result.estimatedOffsetMs)
    }

    @Test
    fun alignPlaybackTimestampMs_matchesMultiScriptRomanizationAndAiFallback() {
        val multiScriptLines = listOf(
            TimedLine(
                timeMs = 28_000L,
                text = "夜に駆ける",
                nativeText = "夜に駆ける",
                romanization = "Yoru ni kakeru",
                translation = "Racing into the night",
                durationMs = 3600L
            ),
            TimedLine(
                timeMs = 32_000L,
                text = "騒がしい日々に",
                nativeText = "騒がしい日々に",
                romanization = "Sawagashii hibi ni",
                translation = "In these noisy days",
                durationMs = 3800L
            )
        )

        val scriptResult = MusicMetadataAligner.alignPlaybackTimestampMs(
            lines = multiScriptLines,
            matchedLyric = "Yoru ni kakeru",
            secondaryLyric = "Sawagashii hibi ni",
            aiEstimatedTimestampMs = -1L,
            fallbackDurationMs = 220_000L,
            elapsedSinceClipMidpointMs = 1000L
        )

        assertEquals(0, scriptResult.matchedLineIndex)
        // Line 28_000 + midpoint(1800) + latency(1000) = 30_800
        assertEquals(30_800L, scriptResult.estimatedOffsetMs)

        // When lines are empty, AI estimated timestamp + elapsed delay is used directly
        val aiOnly = MusicMetadataAligner.alignPlaybackTimestampMs(
            lines = emptyList(),
            matchedLyric = "Instrumental drop",
            aiEstimatedTimestampMs = 74_000L,
            fallbackDurationMs = 200_000L,
            elapsedSinceClipMidpointMs = 2000L
        )
        assertEquals("ai_timestamp_only", aiOnly.alignmentMethod)
        assertEquals(76_000L, aiOnly.estimatedOffsetMs)
    }

    @Test
    fun geminiClient_parsesExtendedAudioIdentificationAndStructuredTimedLyrics() {
        val identifiedJson = """
            {
              "recognized": true,
              "title": "Levitating",
              "artist": "Dua Lipa",
              "album": "Future Nostalgia",
              "versionModifier": "Remix",
              "matchedLyric": "You want me I want you baby",
              "secondaryLyric": "My sugarboo I'm levitating",
              "estimatedTimestampMs": 58400,
              "confidence": 0.92
            }
        """.trimIndent()

        val track = GeminiClient.parseIdentifiedTrackJson(identifiedJson)
        assertNotNull(track)
        assertEquals("Levitating", track?.title)
        assertEquals("Dua Lipa", track?.artist)
        assertEquals("Remix", track?.versionModifier)
        assertEquals("You want me I want you baby", track?.matchedLyric)
        assertEquals("My sugarboo I'm levitating", track?.secondaryLyric)
        assertEquals(58400L, track?.estimatedTimestampMs)

        val lyricsJson = """
            {
              "lines": [
                {"timeMs": 12000, "text": "If you wanna run away with me"},
                {"timeMs": 16500, "text": "I know a galaxy"}
              ]
            }
        """.trimIndent()

        val parsedLyrics = GeminiClient.parseStructuredTimedLyrics(lyricsJson)
        assertEquals(3, parsedLyrics.size)
        assertEquals("[Music Playing]", parsedLyrics[0].text)
        assertEquals(12000L, parsedLyrics[1].timeMs)
        assertEquals(4500L, parsedLyrics[1].durationMs)
        assertEquals("I know a galaxy", parsedLyrics[2].text)
    }

    @Test
    fun normalizePcmGain_boostsQuietSignalSafelyAndPreservesSilence() {
        val silence = ShortArray(64) { 0 }
        val normalizedSilence = AudioCaptureService.normalizePcmGain(silence)
        assertTrue(normalizedSilence.all { it == 0.toShort() })

        val quietSignal = ShortArray(100) { idx -> if (idx % 2 == 0) 1500 else -1500 }
        val boosted = AudioCaptureService.normalizePcmGain(quietSignal)
        val peakBoosted = boosted.maxOf { abs(it.toInt()) }
        assertTrue("Expected boosted peak >= 12000, was $peakBoosted", peakBoosted >= 12_000)
        assertTrue("Expected boosted peak within 16-bit non-clipping range", peakBoosted <= Short.MAX_VALUE)
    }

    @Test
    fun auddClient_parsesTimecodeAndTrackMetadataCorrectly() {
        val auddPayload = """
            {
              "status": "success",
              "result": {
                "artist": "Test Artist",
                "title": "Midnight Horizon (Remix)",
                "album": "Horizon EP",
                "timecode": "01:24"
              }
            }
        """.trimIndent()

        val parsed = GeminiClient.parseAudDResponseJson(auddPayload)
        assertNotNull(parsed)
        assertEquals("Midnight Horizon (Remix)", parsed?.title)
        assertEquals("Test Artist", parsed?.artist)
        assertEquals("Horizon EP", parsed?.album)
        assertEquals("Remix", parsed?.versionModifier)
        assertEquals(84_000L, parsed?.estimatedTimestampMs)
    }
}
