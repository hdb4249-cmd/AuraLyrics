package com.example

import com.example.api.LrcLibClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionSearchScoringTest {

    @Test
    fun sanitizeSearchQueryKeepVersion_preservesRemixAndSlowedWhileStrippingVideoNoise() {
        val remixInput = "Blinding Lights (Slowed + Reverb) [Official Lyric Video]"
        val cleaned = LrcLibClient.sanitizeSearchQueryKeepVersion(remixInput)
        assertEquals("Blinding Lights (Slowed + Reverb)", cleaned)

        val liveInput = "Hotel California - Live Version (Official Audio)"
        assertEquals("Hotel California - Live Version", LrcLibClient.sanitizeSearchQueryKeepVersion(liveInput))
    }

    @Test
    fun scoreLyricsCandidateForQuery_prefersRequestedRemixOverOriginalCut() {
        val originalScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "Starboy",
            candArtist = "The Weeknd",
            candAlbum = "Starboy",
            candDurationSecs = 230L,
            lineCount = 42,
            isSynced = true,
            query = "Starboy Remix",
            preferredDurationSecs = 215L
        )
        val remixScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "Starboy (Kygo Remix)",
            candArtist = "The Weeknd",
            candAlbum = "Starboy Remix",
            candDurationSecs = 214L,
            lineCount = 38,
            isSynced = true,
            query = "Starboy Remix",
            preferredDurationSecs = 215L
        )
        assertTrue("Expected remix score ($remixScore) > original score ($originalScore)", remixScore > originalScore)
    }

    @Test
    fun scoreLyricsCandidateForQuery_penalizesUnrequestedRemixForStudioQuery() {
        val studioScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "As It Was",
            candArtist = "Harry Styles",
            candAlbum = "Harry's House",
            candDurationSecs = 167L,
            lineCount = 34,
            isSynced = true,
            query = "As It Was Harry Styles",
            preferredDurationSecs = 167L
        )
        val unrequestedSpedUpScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "As It Was (Sped Up)",
            candArtist = "Harry Styles",
            candAlbum = "TikTok Edits",
            candDurationSecs = 135L,
            lineCount = 34,
            isSynced = true,
            query = "As It Was Harry Styles",
            preferredDurationSecs = 167L
        )
        assertTrue("Expected studio score ($studioScore) > unrequested sped-up score ($unrequestedSpedUpScore)", studioScore > unrequestedSpedUpScore)
    }

    @Test
    fun scoreLyricsCandidateForQuery_breaksTieUsingPreferredDurationProximity() {
        val exactLenScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "Save Your Tears",
            candArtist = "The Weeknd",
            candAlbum = "After Hours",
            candDurationSecs = 215L,
            lineCount = 36,
            isSynced = true,
            query = "Save Your Tears The Weeknd",
            preferredDurationSecs = 216L
        )
        val mismatchedLenScore = LrcLibClient.scoreLyricsCandidateForQuery(
            candTitle = "Save Your Tears",
            candArtist = "The Weeknd",
            candAlbum = "After Hours",
            candDurationSecs = 265L,
            lineCount = 36,
            isSynced = true,
            query = "Save Your Tears The Weeknd",
            preferredDurationSecs = 216L
        )
        assertTrue("Expected exact length score ($exactLenScore) > mismatched length score ($mismatchedLenScore)", exactLenScore > mismatchedLenScore)
    }
}
