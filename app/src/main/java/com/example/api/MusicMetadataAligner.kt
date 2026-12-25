package com.example.api

import android.util.Log
import com.example.data.TimedLine
import com.example.security.AesGcmEndpointVault
import com.example.security.AesGcmEndpointVault.EndpointId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

data class AlignedTrackMetadata(
    val title: String,
    val artist: String,
    val album: String = "",
    val albumArtUrl: String = "",
    val durationSecs: Long = 0L,
    val versionTag: String = "",
    val sourceSummary: String = "Aligned Music Catalog"
)

data class MetadataCandidate(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSecs: Long = 0L,
    val coverUrl: String = "",
    val providerName: String,
    val popularityRank: Int = 0
)

data class TimestampAlignmentResult(
    val estimatedOffsetMs: Long,
    val matchedLineIndex: Int = -1,
    val matchConfidence: Float = 0f,
    val alignmentMethod: String = "none"
)

/**
 * Free Zero-API-Key Multi-Provider Music Metadata & Timestamp Alignment Engine.
 *
 * Aligns canonical song titles, artist credits, remix/version tags, exact track durations,
 * and high-resolution cover artwork across three open public music APIs in parallel:
 * 1. iTunes / Apple Music Search API
 * 2. Deezer Public Search API
 * 3. MusicBrainz Public Recording API
 *
 * Also performs multi-script lyric phrase + sequence triangulation to lock onto the exact
 * playback millisecond timestamp (handling repeated choruses and live capture latency).
 */
object MusicMetadataAligner {

    private const val TAG = "MusicMetadataAligner"
    private const val DEEZER_SEARCH_URL = "https://api.deezer.com/search?q="
    private const val MUSICBRAINZ_RECORDING_URL = "https://musicbrainz.org/ws/2/recording/?query="

    private val VERSION_KEYWORDS = listOf(
        "remix", "slowed", "sped up", "speed up", "nightcore", "reverb",
        "acoustic", "live", "unplugged", "cover", "instrumental",
        "radio edit", "extended", "club mix", "vip", "lofi", "lo-fi", "mashup"
    )

    private val SPURIOUS_COVER_KEYWORDS = listOf(
        "karaoke", "tribute", "originally performed", "made famous", "ringtone", "8-bit"
    )

    private val client: OkHttpClient get() = SharedHttpClient.metadataClient

    /**
     * Queries iTunes, Deezer, and MusicBrainz in parallel to verify and align exact
     * track title, artist, album, duration, and high-res cover art.
     */
    suspend fun resolveAlignedMetadata(
        artistHint: String,
        titleHint: String,
        versionHint: String = "",
        durationHintSecs: Long? = null
    ): AlignedTrackMetadata? = withContext(Dispatchers.IO) {
        val cleanTitle = LrcLibClient.sanitizeSearchQueryKeepVersion(titleHint)
        val cleanArtist = LrcLibClient.sanitizeMetadataToken(artistHint)
        val cleanVersion = versionHint.trim()
        val combinedQuery = listOf(cleanArtist, cleanTitle, cleanVersion)
            .filter { it.isNotBlank() && !it.equals("Original", ignoreCase = true) }
            .joinToString(" ")
            .trim()
        if (combinedQuery.isBlank()) return@withContext null

        val allCandidates = coroutineScope {
            val itunesDeferred = async { queryItunesCandidates(combinedQuery, 5) }
            val deezerDeferred = async { queryDeezerCandidates(combinedQuery, 5) }
            val mbDeferred = async {
                val mbQuery = buildMusicBrainzQuery(cleanTitle, cleanArtist, combinedQuery)
                queryMusicBrainzCandidates(mbQuery, 4)
            }
            itunesDeferred.await() + deezerDeferred.await() + mbDeferred.await()
        }

        if (allCandidates.isEmpty()) return@withContext null

        val scored = allCandidates
            .map { cand ->
                cand to scoreMetadataCandidate(
                    candidate = cand,
                    titleHint = cleanTitle,
                    artistHint = cleanArtist,
                    versionHint = cleanVersion,
                    durationHintSecs = durationHintSecs
                )
            }
            .sortedByDescending { it.second }

        val best = scored.firstOrNull()?.takeIf { it.second >= 10 } ?: return@withContext null
        val winner = best.first

        // Pick best cover art & non-empty album from compatible top candidates
        val compatible = scored
            .filter { it.second >= (best.second - 25) }
            .map { it.first }
        val resolvedCover = compatible.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl.orEmpty()
        val resolvedAlbum = winner.album.ifBlank {
            compatible.firstOrNull { it.album.isNotBlank() }?.album.orEmpty()
        }
        val resolvedDuration = winner.durationSecs.takeIf { it > 0L }
            ?: compatible.firstOrNull { it.durationSecs > 0L }?.durationSecs
            ?: durationHintSecs
            ?: 0L

        val providers = compatible.map { it.providerName }.distinct().joinToString(" + ")

        AlignedTrackMetadata(
            title = winner.title,
            artist = winner.artist.ifBlank { cleanArtist },
            album = resolvedAlbum,
            albumArtUrl = resolvedCover,
            durationSecs = resolvedDuration,
            versionTag = cleanVersion,
            sourceSummary = providers.ifBlank { winner.providerName }
        )
    }

    internal fun scoreMetadataCandidate(
        candidate: MetadataCandidate,
        titleHint: String,
        artistHint: String,
        versionHint: String = "",
        durationHintSecs: Long? = null
    ): Int {
        var score = 0
        val candTitleLower = candidate.title.lowercase().trim()
        val candArtistLower = candidate.artist.lowercase().trim()
        val candCombined = "$candTitleLower $candArtistLower ${candidate.album.lowercase()}"

        val normTargetTitle = normalizeTokens(titleHint)
        val normCandTitle = normalizeTokens(candTitleLower)
        if (candTitleLower == titleHint.lowercase().trim() && titleHint.isNotBlank()) {
            score += 90
        } else if (normTargetTitle.isNotEmpty()) {
            val overlap = normTargetTitle.intersect(normCandTitle).size
            val ratio = overlap.toFloat() / normTargetTitle.size.coerceAtLeast(1)
            score += (ratio * 75f).toInt()
            if (overlap == 0) score -= 50
        }

        val normTargetArtist = normalizeTokens(artistHint)
        val normCandArtist = normalizeTokens(candArtistLower)
        if (normTargetArtist.isNotEmpty()) {
            if (candArtistLower == artistHint.lowercase().trim()) {
                score += 60
            } else {
                val overlap = normTargetArtist.intersect(normCandArtist).size
                val ratio = overlap.toFloat() / normTargetArtist.size.coerceAtLeast(1)
                score += (ratio * 50f).toInt()
                if (overlap == 0) score -= 25
            }
        }

        // Version/remix alignment
        val requestedModifiers = VERSION_KEYWORDS.filter {
            titleHint.lowercase().contains(it) || versionHint.lowercase().contains(it)
        }
        val candModifiers = VERSION_KEYWORDS.filter { candCombined.contains(it) }
        if (requestedModifiers.isNotEmpty()) {
            val matched = requestedModifiers.count { candCombined.contains(it) }
            score += matched * 45
            if (matched == 0 && candModifiers.isNotEmpty()) score -= 20
        } else if (candModifiers.isNotEmpty()) {
            score -= 28
        }

        // Penalize karaoke / tribute covers unless explicitly requested
        val wantsCoverOrKaraoke = titleHint.lowercase().contains("karaoke") ||
            titleHint.lowercase().contains("tribute") ||
            versionHint.lowercase().contains("karaoke")
        if (!wantsCoverOrKaraoke && SPURIOUS_COVER_KEYWORDS.any { candCombined.contains(it) }) {
            score -= 80
        }

        if (durationHintSecs != null && durationHintSecs > 0L && candidate.durationSecs > 0L) {
            val diff = abs(durationHintSecs - candidate.durationSecs)
            score += when {
                diff <= 4L -> 35
                diff <= 10L -> 18
                diff > 35L -> -25
                else -> 0
            }
        }

        if (candidate.coverUrl.isNotBlank()) score += 10
        if (candidate.durationSecs > 0L) score += 8
        return score
    }

    /**
     * Aligns the exact playback timestamp from recognized audio lyrics and AI timestamp estimate.
     *
     * Supports:
     * - Multi-script matching across [TimedLine.text], [TimedLine.nativeText],
     *   [TimedLine.romanization], and [TimedLine.translation].
     * - Adjacent line sequence confirmation ([secondaryLyric]) to eliminate accidental single-line collisions.
     * - Repeated-chorus disambiguation using [aiEstimatedTimestampMs].
     * - Real-time capture + network latency compensation ([elapsedSinceClipMidpointMs]).
     */
    fun alignPlaybackTimestampMs(
        lines: List<TimedLine>,
        matchedLyric: String,
        secondaryLyric: String = "",
        aiEstimatedTimestampMs: Long = -1L,
        fallbackDurationMs: Long = 180_000L,
        elapsedSinceClipMidpointMs: Long = 0L
    ): TimestampAlignmentResult {
        val safeMaxDuration = maxOf(
            fallbackDurationMs,
            lines.lastOrNull()?.let { it.timeMs + it.durationMs.coerceAtLeast(4000L) } ?: 0L,
            180_000L
        )

        if (lines.isEmpty()) {
            return if (aiEstimatedTimestampMs in 1L..safeMaxDuration) {
                val livePos = (aiEstimatedTimestampMs + elapsedSinceClipMidpointMs.coerceIn(0L, 18_000L))
                    .coerceIn(0L, safeMaxDuration)
                TimestampAlignmentResult(
                    estimatedOffsetMs = livePos,
                    matchedLineIndex = -1,
                    matchConfidence = 0.55f,
                    alignmentMethod = "ai_timestamp_only"
                )
            } else {
                TimestampAlignmentResult(0L, -1, 0f, "none")
            }
        }

        val query1 = matchedLyric.trim().lowercase()
        val query2 = secondaryLyric.trim().lowercase()
        val q1Tokens = normalizeTokens(query1)
        val q2Tokens = normalizeTokens(query2)

        if (query1.isNotBlank() && (q1Tokens.isNotEmpty() || query1.length >= 4)) {
            data class CandidateHit(val index: Int, val score: Float, val matchedTokenCount: Int)
            val scoredHits = ArrayList<CandidateHit>(lines.size)

            for (i in lines.indices) {
                val (s1, tokCount) = scoreLineAgainstPhrase(lines[i], query1, q1Tokens)
                if (s1 <= 0f) continue

                var totalScore = s1
                if (query2.isNotBlank() && (q2Tokens.isNotEmpty() || query2.length >= 4)) {
                    val nextBonus = if (i + 1 < lines.size) {
                        scoreLineAgainstPhrase(lines[i + 1], query2, q2Tokens).first
                    } else 0f
                    val prevBonus = if (i - 1 >= 0) {
                        scoreLineAgainstPhrase(lines[i - 1], query2, q2Tokens).first * 0.7f
                    } else 0f
                    totalScore += 0.45f * maxOf(nextBonus, prevBonus)
                }

                scoredHits.add(CandidateHit(i, totalScore, tokCount))
            }

            val topScore = scoredHits.maxOfOrNull { it.score } ?: 0f
            val bestHits = scoredHits.filter { it.score >= (topScore - 0.10f) && (it.score >= 0.42f || it.matchedTokenCount >= 2) }

            if (bestHits.isNotEmpty()) {
                // If multiple chorus occurrences score similarly, pick closest to AI timestamp estimate
                val chosen = if (aiEstimatedTimestampMs >= 0L && bestHits.size > 1) {
                    bestHits.minByOrNull { abs(lines[it.index].timeMs - aiEstimatedTimestampMs) } ?: bestHits.first()
                } else {
                    bestHits.first()
                }

                val matchedLine = lines[chosen.index]
                val nextLine = lines.getOrNull(chosen.index + 1)
                val lineSpan = when {
                    matchedLine.durationMs > 0L -> matchedLine.durationMs
                    nextLine != null -> (nextLine.timeMs - matchedLine.timeMs).coerceIn(1500L, 8000L)
                    else -> 4000L
                }
                val midpointInLine = (lineSpan / 2L).coerceIn(1200L, 2600L)
                val anchorMs = matchedLine.timeMs + midpointInLine
                val compensatedMs = (anchorMs + elapsedSinceClipMidpointMs.coerceIn(0L, 18_000L))
                    .coerceIn(0L, safeMaxDuration)

                return TimestampAlignmentResult(
                    estimatedOffsetMs = compensatedMs,
                    matchedLineIndex = chosen.index,
                    matchConfidence = (topScore / 1.45f).coerceIn(0.45f, 0.99f),
                    alignmentMethod = if (bestHits.size > 1 && aiEstimatedTimestampMs >= 0L) {
                        "lyric_sequence_chorus_disambiguated"
                    } else {
                        "lyric_phrase_synced"
                    }
                )
            }
        }

        // Fallback to Gemini's timestamp estimation if instrumental or unindexed lyric section
        if (aiEstimatedTimestampMs in 1L..safeMaxDuration) {
            val compensatedMs = (aiEstimatedTimestampMs + elapsedSinceClipMidpointMs.coerceIn(0L, 18_000L))
                .coerceIn(0L, safeMaxDuration)
            val nearestIdx = lines.indexOfLast { it.timeMs <= compensatedMs }.coerceAtLeast(0)
            return TimestampAlignmentResult(
                estimatedOffsetMs = compensatedMs,
                matchedLineIndex = nearestIdx,
                matchConfidence = 0.60f,
                alignmentMethod = "ai_audio_timestamp"
            )
        }

        return TimestampAlignmentResult(0L, -1, 0f, "none")
    }

    private fun scoreLineAgainstPhrase(
        line: TimedLine,
        queryLower: String,
        queryTokens: Set<String>
    ): Pair<Float, Int> {
        val representations = listOf(
            line.text,
            line.nativeText,
            line.romanization,
            line.translation
        ).filter { it.isNotBlank() }.distinct()

        var bestScore = 0f
        var bestOverlap = 0
        for (raw in representations) {
            val cand = raw.lowercase().trim()
            if (cand.isEmpty()) continue
            if (cand == queryLower) {
                return 1.0f to queryTokens.size.coerceAtLeast(3)
            }
            if (cand.contains(queryLower) || (queryLower.length >= 8 && queryLower.contains(cand) && cand.length >= 6)) {
                val lenRatio = minOf(cand.length, queryLower.length).toFloat() /
                    maxOf(cand.length, queryLower.length).coerceAtLeast(1)
                val subScore = (0.78f + 0.20f * lenRatio).coerceIn(0.75f, 0.98f)
                if (subScore > bestScore) {
                    bestScore = subScore
                    bestOverlap = queryTokens.size.coerceAtLeast(2)
                }
            }
            if (queryTokens.isNotEmpty()) {
                val candTokens = normalizeTokens(cand)
                if (candTokens.isNotEmpty()) {
                    val overlap = queryTokens.intersect(candTokens).size
                    if (overlap > 0) {
                        val precision = overlap.toFloat() / candTokens.size
                        val recall = overlap.toFloat() / queryTokens.size
                        val f1 = (2f * precision * recall) / (precision + recall).coerceAtLeast(0.01f)
                        if (f1 > bestScore) {
                            bestScore = f1
                            bestOverlap = overlap
                        }
                    }
                }
            }
        }
        return bestScore to bestOverlap
    }

    private fun normalizeTokens(input: String): Set<String> {
        if (input.isBlank()) return emptySet()
        return input.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .toSet()
    }

    internal suspend fun queryItunesCandidates(query: String, limit: Int = 5): List<MetadataCandidate> {
        if (query.isBlank()) return emptyList()
        return try {
            val encoded = urlEncode(query)
            val url = "${AesGcmEndpointVault.unseal(EndpointId.ITUNES_SEARCH)}$encoded&media=music&entity=song&limit=$limit"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AuraLyrics/2.0")
                .build()
            SharedHttpClient.executeCancellable(client, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
                val out = ArrayList<MetadataCandidate>(results.length())
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val title = obj.optString("trackName", "").trim()
                    val artist = obj.optString("artistName", "").trim()
                    val album = obj.optString("collectionName", "").trim()
                    val durSecs = obj.optLong("trackTimeMillis", 0L) / 1000L
                    val art100 = obj.optString("artworkUrl100", "")
                    val art600 = if (art100.isNotBlank()) art100.replace("100x100bb", "600x600bb") else ""
                    if (title.isNotBlank()) {
                        out.add(
                            MetadataCandidate(
                                title = title,
                                artist = artist,
                                album = album,
                                durationSecs = durSecs,
                                coverUrl = art600,
                                providerName = "iTunes",
                                popularityRank = limit - i
                            )
                        )
                    }
                }
                out
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.w(TAG, "iTunes query skipped: ${e.message}")
            emptyList()
        }
    }

    internal suspend fun queryDeezerCandidates(query: String, limit: Int = 5): List<MetadataCandidate> {
        if (query.isBlank()) return emptyList()
        return try {
            val encoded = urlEncode(query)
            val url = "$DEEZER_SEARCH_URL$encoded&limit=$limit"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AuraLyrics/2.0")
                .build()
            SharedHttpClient.executeCancellable(client, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
                val out = ArrayList<MetadataCandidate>(data.length())
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val artistObj = obj.optJSONObject("artist")
                    val albumObj = obj.optJSONObject("album")
                    val artist = artistObj?.optString("name", "")?.trim().orEmpty()
                    val album = albumObj?.optString("title", "")?.trim().orEmpty()
                    val durSecs = obj.optLong("duration", 0L)
                    val cover = albumObj?.optString("cover_xl", "").orEmpty()
                        .ifBlank { albumObj?.optString("cover_big", "").orEmpty() }
                        .ifBlank { albumObj?.optString("cover_medium", "").orEmpty() }
                    val rank = obj.optInt("rank", 0)
                    if (title.isNotBlank()) {
                        out.add(
                            MetadataCandidate(
                                title = title,
                                artist = artist,
                                album = album,
                                durationSecs = durSecs,
                                coverUrl = cover,
                                providerName = "Deezer",
                                popularityRank = rank
                            )
                        )
                    }
                }
                out
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.w(TAG, "Deezer query skipped: ${e.message}")
            emptyList()
        }
    }

    internal suspend fun queryMusicBrainzCandidates(query: String, limit: Int = 4): List<MetadataCandidate> {
        if (query.isBlank()) return emptyList()
        return try {
            val encoded = urlEncode(query)
            val url = "$MUSICBRAINZ_RECORDING_URL$encoded&fmt=json&limit=$limit"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AuraLyrics/2.0 (support@auralyrics.app)")
                .header("Accept", "application/json")
                .build()
            SharedHttpClient.executeCancellable(client, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val recordings = JSONObject(body).optJSONArray("recordings") ?: return emptyList()
                val out = ArrayList<MetadataCandidate>(recordings.length())
                for (i in 0 until recordings.length()) {
                    val obj = recordings.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val artistCredits = obj.optJSONArray("artist-credit")
                    val artistName = buildString {
                        if (artistCredits != null) {
                            for (aIdx in 0 until artistCredits.length()) {
                                val ac = artistCredits.optJSONObject(aIdx) ?: continue
                                val name = ac.optString("name", "")
                                    .ifBlank { ac.optJSONObject("artist")?.optString("name", "").orEmpty() }
                                if (name.isNotBlank()) {
                                    append(name)
                                    append(ac.optString("joinphrase", ""))
                                }
                            }
                        }
                    }.trim()
                    val releases = obj.optJSONArray("releases")
                    val album = releases?.optJSONObject(0)?.optString("title", "")?.trim().orEmpty()
                    val durSecs = obj.optLong("length", 0L) / 1000L
                    val mbScore = obj.optInt("score", 0)
                    if (title.isNotBlank()) {
                        out.add(
                            MetadataCandidate(
                                title = title,
                                artist = artistName,
                                album = album,
                                durationSecs = durSecs,
                                coverUrl = "",
                                providerName = "MusicBrainz",
                                popularityRank = mbScore
                            )
                        )
                    }
                }
                out
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.w(TAG, "MusicBrainz query skipped: ${e.message}")
            emptyList()
        }
    }

    private fun buildMusicBrainzQuery(title: String, artist: String, fallback: String): String {
        return when {
            title.isNotBlank() && artist.isNotBlank() ->
                "recording:\"${title.replace("\"", "")}\" AND artist:\"${artist.replace("\"", "")}\""
            else -> fallback
        }
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
