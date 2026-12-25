package com.example.api

import android.util.Base64
import android.util.Log
import com.example.data.SyncedLyricLine
import com.example.data.TimedLine
import com.example.security.AesGcmEndpointVault
import com.example.security.AesGcmEndpointVault.EndpointId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

data class LyricsSearchResult(
    val title: String,
    val artist: String,
    val album: String = "",
    val albumArtUrl: String = "",
    val durationSecs: Long = 0L,
    val lyrics: List<TimedLine> = emptyList(),
    val source: String = "Synced Lyrics Network"
)

data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSecs: Long = 0L,
    val lineCount: Int = 0,
    val isSynced: Boolean = false,
    val lyrics: List<TimedLine> = emptyList(),
    val source: String = "Verified Sync Engine"
)

/**
 * Clean-Room Multi-Tier Lyrics Resolution Pipeline.
 *
 * Strictly prioritizes verified, rate-limit-free open providers first, followed by
 * community word/line sync indexes, public Asian endpoints (NetEase & KuGou), and plain archives:
 *
 * Tier 1 (Verified Free & Open):
 *   1. LRCLIB Direct (`/api/get`) — fast, exact metadata match, zero rate limits.
 *   2. AMLL TTML DB — open community word/line-synced TTML & LRC repository.
 *   3. LRCLIB Search (`/api/search`) — invoked only as fallback when `/api/get` returns no match.
 *
 * Tier 2 (Community Open Sync Resolvers):
 *   4. SimpMusic Lyrics API, BetterLyrics, BiniLyrics, lrc.red, LRCMux, Unison.
 *
 * Tier 3 (Multilingual & Asian Open Endpoints):
 *   5. NetEase Public Endpoint: multi-script translations, phonetic Romanizations.
 *   6. KuGou Public Lyrics Endpoint: public LRC search & Base64 stream decoder.
 *
 * Tier 4 (Open Plain Archive):
 *   7. Lyrics.ovh with duration-interpolated timestamp synthesis.
 *
 * Metadata & Artwork:
 *   8. Apple iTunes Search API for 600x600 high-res cover art & track duration.
 */
object LrcLibClient {

    private const val TAG = "LyricsPipeline"

    // User-configurable toggles for failover tiers (stored via SharedPreferences)
    @Volatile
    var isPublicAsianEndpointsEnabled: Boolean = true

    @Volatile
    var isCommunityResolversEnabled: Boolean = true

    private val client: OkHttpClient get() = SharedHttpClient.standardClient

    private val fastFallbackClient: OkHttpClient get() = SharedHttpClient.fastFallbackClient

    /**
     * Resolves synchronized lyrics along with aligned metadata (canonical title, artist, album,
     * cover artwork, and duration) across iTunes, Deezer, and MusicBrainz.
     */
    suspend fun fetchLyricsWithMetadata(
        artist: String,
        title: String,
        durationSecs: Long? = null
    ): LyricsSearchResult? = withContext(Dispatchers.IO) {
        val cleanArtist = sanitizeMetadataToken(artist)
        val cleanTitle = sanitizeSearchQueryKeepVersion(title).ifBlank { sanitizeMetadataToken(title) }
        if (cleanTitle.isBlank() && cleanArtist.isBlank()) return@withContext null

        val alignedMeta = try {
            MusicMetadataAligner.resolveAlignedMetadata(
                artistHint = cleanArtist,
                titleHint = cleanTitle,
                durationHintSecs = durationSecs
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }

        val queryTitle = alignedMeta?.title?.ifBlank { cleanTitle } ?: cleanTitle
        val queryArtist = alignedMeta?.artist?.ifBlank { cleanArtist } ?: cleanArtist
        val queryDuration = alignedMeta?.durationSecs?.takeIf { it > 0L } ?: durationSecs

        val lines = fetchLyrics(
            artist = queryArtist,
            title = queryTitle,
            durationSecs = queryDuration,
            preAlignedMeta = alignedMeta,
            skipAlignedRetry = true
        ).ifEmpty {
            if (!queryTitle.equals(cleanTitle, ignoreCase = true) || !queryArtist.equals(cleanArtist, ignoreCase = true)) {
                fetchLyrics(
                    artist = cleanArtist,
                    title = cleanTitle,
                    durationSecs = durationSecs,
                    preAlignedMeta = alignedMeta,
                    skipAlignedRetry = true
                )
            } else {
                emptyList()
            }
        }
        if (lines.isEmpty()) return@withContext null

        val resolvedTitle = alignedMeta?.title?.ifBlank { cleanTitle } ?: cleanTitle
        val resolvedArtist = alignedMeta?.artist?.ifBlank { cleanArtist } ?: cleanArtist
        val resolvedAlbum = alignedMeta?.album.orEmpty()
        val maxLyricSecs = lines.lastOrNull()?.let { ((it.timeMs + it.durationMs.coerceAtLeast(4000L)) / 1000L) + 4L } ?: 0L
        val resolvedDurationSecs = maxOf(durationSecs ?: 0L, alignedMeta?.durationSecs ?: 0L, maxLyricSecs)

        LyricsSearchResult(
            title = resolvedTitle,
            artist = resolvedArtist,
            album = resolvedAlbum,
            albumArtUrl = alignedMeta?.albumArtUrl.orEmpty(),
            durationSecs = resolvedDurationSecs,
            lyrics = lines,
            source = alignedMeta?.sourceSummary?.let { "Synced Lyrics ($it)" } ?: "Synced Lyrics Network"
        )
    }

    private data class ItunesTrackMeta(
        val first: String,
        val second: String,
        val third: String,
        val fourth: Long,
        val fifth: String
    )

    private suspend fun queryItunesTrackMeta(query: String): ItunesTrackMeta? {
        if (query.isBlank()) return null
        return try {
            val encoded = urlEncode(query)
            val url = "${AesGcmEndpointVault.unseal(EndpointId.ITUNES_SEARCH)}$encoded&media=music&entity=song&limit=1"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val results = JSONObject(body).optJSONArray("results") ?: return null
                if (results.length() == 0) return null
                val obj = results.getJSONObject(0)
                val tName = obj.optString("trackName", "").trim()
                val aName = obj.optString("artistName", "").trim()
                val cName = obj.optString("collectionName", "").trim()
                val durSecs = obj.optLong("trackTimeMillis", 0L) / 1000L
                val art100 = obj.optString("artworkUrl100", "")
                val art600 = if (art100.isNotBlank()) art100.replace("100x100bb", "600x600bb") else ""
                if (tName.isNotBlank()) ItunesTrackMeta(tName, aName, cName, durSecs, art600) else null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        durationSecs: Long? = null,
        preAlignedMeta: AlignedTrackMetadata? = null,
        skipAlignedRetry: Boolean = false
    ): List<TimedLine> = withContext(Dispatchers.IO) {
        val cleanArtist = sanitizeMetadataToken(artist)
        val cleanTitle = sanitizeMetadataToken(title)

        if (cleanTitle.isBlank() && cleanArtist.isBlank()) {
            return@withContext emptyList()
        }

        coroutineScope {
            // Launch asynchronous multi-script & editorial context resolver in parallel
            // so translations, Romanizations, and meanings are ready without blocking Tier 1
            val multiScriptDeferred = async {
                if (isPublicAsianEndpointsEnabled) {
                    queryEncryptedMultiScriptResolver(cleanArtist, cleanTitle)
                } else {
                    emptyList()
                }
            }
            val editorialMeaningDeferred = async {
                queryEncryptedEditorialSummary(cleanArtist, cleanTitle)
            }

            suspend fun awaitOptionalMultiScript(): List<TimedLine> {
                val result = withTimeoutOrNull(1800L) { multiScriptDeferred.await() }
                if (result == null) multiScriptDeferred.cancel()
                return result ?: emptyList()
            }

            suspend fun awaitOptionalEditorial(): String {
                val result = withTimeoutOrNull(1500L) { editorialMeaningDeferred.await() }
                if (result == null) editorialMeaningDeferred.cancel()
                return result.orEmpty()
            }

            fun cancelPendingEnrichment() {
                if (multiScriptDeferred.isActive) multiScriptDeferred.cancel()
                if (editorialMeaningDeferred.isActive) editorialMeaningDeferred.cancel()
            }

            try {
                // =========================================================================
                // TIER 1A: LRCLIB PRIMARY (/api/get) — Fast & Exact (Official Recommended)
                // =========================================================================
                val lrclibDirect = fetchLrcLibDirectGet(cleanArtist, cleanTitle, durationSecs)
                if (lrclibDirect.isNotEmpty()) {
                    Log.d(TAG, "Tier 1A matched via LRCLIB /api/get: $cleanTitle")
                    val supplementary = awaitOptionalMultiScript()
                    val editorial = awaitOptionalEditorial()
                    val merged = fuseMultiScriptStreams(lrclibDirect, supplementary)
                    return@coroutineScope finalizeEnrichedLines(merged, editorial)
                }

                // =========================================================================
                // TIER 1B: AMLL TTML DB (Open Community Word/Line Sync Repository)
                // =========================================================================
                val amllLines = fetchAmllTtmlCatalog(cleanArtist, cleanTitle)
                if (amllLines.isNotEmpty()) {
                    Log.d(TAG, "Tier 1B matched via AMLL TTML DB: $cleanTitle")
                    val supplementary = awaitOptionalMultiScript()
                    val editorial = awaitOptionalEditorial()
                    val merged = fuseMultiScriptStreams(amllLines, supplementary)
                    return@coroutineScope finalizeEnrichedLines(merged, editorial)
                }

                // =========================================================================
                // TIER 1C: LRCLIB FALLBACK (/api/search) — Only when /api/get misses
                // =========================================================================
                val combinedQuery = "$cleanArtist $cleanTitle".trim()
                val lrclibSearch = fetchLrcLibFallbackSearch(combinedQuery, durationSecs)
                if (lrclibSearch.isNotEmpty()) {
                    Log.d(TAG, "Tier 1C matched via LRCLIB /api/search fallback: $combinedQuery")
                    val supplementary = awaitOptionalMultiScript()
                    val editorial = awaitOptionalEditorial()
                    val merged = fuseMultiScriptStreams(lrclibSearch, supplementary)
                    return@coroutineScope finalizeEnrichedLines(merged, editorial)
                }

                // =========================================================================
                // TIER 2: COMMUNITY OPEN SYNC PROVIDERS (SimpMusic, BetterLyrics, Bini, lrc.red)
                // =========================================================================
                if (isCommunityResolversEnabled) {
                    val communitySynced = fetchTier2CommunityProviders(cleanArtist, cleanTitle, durationSecs)
                    if (communitySynced.isNotEmpty()) {
                        Log.d(TAG, "Tier 2 matched via Open Sync Engine community tier: $cleanTitle")
                        val supplementary = awaitOptionalMultiScript()
                        val editorial = awaitOptionalEditorial()
                        val merged = fuseMultiScriptStreams(communitySynced, supplementary)
                        return@coroutineScope finalizeEnrichedLines(merged, editorial)
                    }
                }

                // =========================================================================
                // TIER 3A: MULTILINGUAL & ASIAN RESOLVER (NetEase Public Endpoints)
                // =========================================================================
                if (isPublicAsianEndpointsEnabled) {
                    val multiScriptLines = multiScriptDeferred.await()
                    if (multiScriptLines.isNotEmpty()) {
                        Log.d(TAG, "Tier 3A matched via NetEase multi-script resolver: $cleanTitle")
                        val editorial = awaitOptionalEditorial()
                        return@coroutineScope finalizeEnrichedLines(multiScriptLines, editorial)
                    }

                    // =========================================================================
                    // TIER 3B: KUGOU PUBLIC LYRICS ENDPOINT (Public LRC Search & Base64 Decoder)
                    // =========================================================================
                    val kugouLines = fetchKuGouLyrics(cleanArtist, cleanTitle, durationSecs)
                    if (kugouLines.isNotEmpty()) {
                        Log.d(TAG, "Tier 3B matched via KuGou public lyrics endpoint: $cleanTitle")
                        val editorial = awaitOptionalEditorial()
                        return@coroutineScope finalizeEnrichedLines(kugouLines, editorial)
                    }
                }

                // =========================================================================
                // TIER 4: LYRICS.OVH OPEN ARCHIVE (Duration-Proportional Synthesis)
                // =========================================================================
                val ovhBackup = fetchLyricsOvhArchive(cleanArtist, cleanTitle, durationSecs)
                if (ovhBackup.isNotEmpty()) {
                    Log.d(TAG, "Tier 4 matched via Lyrics.ovh open archive: $cleanTitle")
                    val editorial = awaitOptionalEditorial()
                    return@coroutineScope finalizeEnrichedLines(ovhBackup, editorial)
                }

                // =========================================================================
                // TIER 5: ALIGNED CATALOG RETRY (iTunes + Deezer + MusicBrainz normalization)
                // =========================================================================
                if (!skipAlignedRetry) {
                    val alignedMeta = preAlignedMeta ?: try {
                        MusicMetadataAligner.resolveAlignedMetadata(
                            artistHint = cleanArtist,
                            titleHint = cleanTitle,
                            durationHintSecs = durationSecs
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                    if (alignedMeta != null &&
                        (!alignedMeta.title.equals(cleanTitle, ignoreCase = true) ||
                            (cleanArtist.isBlank() && alignedMeta.artist.isNotBlank()))
                    ) {
                        val alignedDuration = alignedMeta.durationSecs.takeIf { it > 0L } ?: durationSecs
                        val retryDirect = fetchLrcLibDirectGet(alignedMeta.artist, alignedMeta.title, alignedDuration)
                        if (retryDirect.isNotEmpty()) {
                            val editorial = awaitOptionalEditorial()
                            return@coroutineScope finalizeEnrichedLines(retryDirect, editorial)
                        }
                        val retrySearch = fetchLrcLibFallbackSearch("${alignedMeta.artist} ${alignedMeta.title}".trim(), alignedDuration)
                        if (retrySearch.isNotEmpty()) {
                            val editorial = awaitOptionalEditorial()
                            return@coroutineScope finalizeEnrichedLines(retrySearch, editorial)
                        }
                    }
                }

                cancelPendingEnrichment()
                emptyList()
            } finally {
                cancelPendingEnrichment()
            }
        }
    }

    /**
     * Fetches high-resolution album artwork via aligned iTunes + Deezer metadata endpoints.
     */
    suspend fun fetchTrackCoverArt(artist: String, title: String): String = withContext(Dispatchers.IO) {
        val cleanArtist = sanitizeMetadataToken(artist)
        val cleanTitle = sanitizeMetadataToken(title)
        val query = "$cleanArtist $cleanTitle".trim()
        if (query.isBlank()) return@withContext ""

        try {
            val aligned = MusicMetadataAligner.resolveAlignedMetadata(cleanArtist, cleanTitle)
            if (aligned != null && aligned.albumArtUrl.isNotBlank()) {
                return@withContext aligned.albumArtUrl
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {}

        try {
            val encodedQuery = urlEncode(query)
            val url = "${AesGcmEndpointVault.unseal(EndpointId.ITUNES_SEARCH)}$encodedQuery&media=music&entity=song&limit=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()

            SharedHttpClient.executeCancellable(client, request).use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val results = JSONObject(body).optJSONArray("results")
                    if (results != null && results.length() > 0) {
                        val artwork100 = results.getJSONObject(0).optString("artworkUrl100", "")
                        if (artwork100.isNotEmpty()) {
                            return@withContext artwork100.replace("100x100bb", "600x600bb")
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Cover art lookup skipped for $query: ${e.message}")
        }
        ""
    }

    // =========================================================================
    // TIER 1 IMPLEMENTATIONS: LRCLIB (/api/get -> /api/search) & AMLL TTML DB
    // =========================================================================

    private suspend fun fetchLrcLibDirectGet(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        if (artist.isBlank() || title.isBlank()) return emptyList()
        val encodedArtist = urlEncode(artist)
        val encodedTitle = urlEncode(title)
        val endpoint = buildString {
            append(AesGcmEndpointVault.unseal(EndpointId.LRCLIB_GET))
            append(encodedArtist)
            append("&track_name=")
            append(encodedTitle)
            if (durationSecs != null && durationSecs > 0L) {
                append("&duration=").append(durationSecs)
            }
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", AesGcmEndpointVault.unseal(EndpointId.LRCLIB_UA))
            .build()

        return try {
            SharedHttpClient.executeCancellable(client, request).use { response ->
                if (!response.isSuccessful) return emptyList()
                val payload = response.body?.string() ?: return emptyList()
                decodeLrcLibJsonObject(JSONObject(payload), durationSecs)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB /api/get exception for $title: ${e.message}")
            emptyList()
        }
    }

    private suspend fun fetchLrcLibFallbackSearch(
        query: String,
        durationSecs: Long?
    ): List<TimedLine> {
        if (query.isBlank()) return emptyList()
        val encodedQuery = urlEncode(query)
        val endpoint = "${AesGcmEndpointVault.unseal(EndpointId.LRCLIB_SEARCH)}$encodedQuery"

        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", AesGcmEndpointVault.unseal(EndpointId.LRCLIB_UA))
            .build()

        return try {
            SharedHttpClient.executeCancellable(client, request).use { response ->
                if (!response.isSuccessful) return emptyList()
                val payload = response.body?.string() ?: return emptyList()
                val array = JSONArray(payload)
                var plainCandidate: List<TimedLine> = emptyList()
                var bestSyncedLines: List<TimedLine> = emptyList()
                var bestSyncedScore = Int.MIN_VALUE
                val cleanTarget = query.trim().lowercase()
                val targetTokens = cleanTarget.split(Regex("""[\s\-_,.()\[\]]+""")).filter { it.length > 1 }

                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val candTrack = obj.optString("trackName", "").trim()
                    val candArtist = obj.optString("artistName", "").trim()
                    val candAlbum = obj.optString("albumName", "").trim()
                    val candDur = obj.optLong("duration", 0L)
                    val candCombined = "${candTrack.lowercase()} ${candArtist.lowercase()}"

                    // Strict metadata match check: candidate must share major keywords with the search query
                    val isCandidateMatch = targetTokens.isEmpty() || targetTokens.any { token ->
                        candCombined.contains(token)
                    }
                    if (!isCandidateMatch) continue

                    val synced = obj.optString("syncedLyrics", "").trim()
                    if (synced.isNotEmpty()) {
                        val parsed = parseLrcText(synced)
                        if (parsed.isNotEmpty()) {
                            val score = scoreLyricsCandidateForQuery(
                                candTitle = candTrack,
                                candArtist = candArtist,
                                candAlbum = candAlbum,
                                candDurationSecs = candDur,
                                lineCount = parsed.size,
                                isSynced = true,
                                query = query,
                                preferredDurationSecs = durationSecs
                            )
                            if (score > bestSyncedScore) {
                                bestSyncedScore = score
                                bestSyncedLines = parsed
                            }
                        }
                    }
                    if (plainCandidate.isEmpty()) {
                        val plain = obj.optString("plainLyrics", "").trim()
                        if (plain.isNotEmpty()) {
                            plainCandidate = synthesizeProportionalTimestamps(plain, durationSecs)
                        }
                    }
                }
                if (bestSyncedLines.isNotEmpty()) bestSyncedLines else plainCandidate
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB /api/search exception for $query: ${e.message}")
            emptyList()
        }
    }

    /**
     * Searches all candidate synchronized and plain lyrics options for user selection,
     * preserving remix/version modifiers (e.g. Remix, Slowed, Sped Up, Acoustic, Live),
     * scoring duration/version alignment, and allowing users to fix out-of-sync or mismatched mixes.
     */
    suspend fun searchLyricsCandidates(
        query: String,
        preferredDurationSecs: Long? = null
    ): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val cleanQuery = sanitizeSearchQueryKeepVersion(query).trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        val encodedQuery = urlEncode(cleanQuery)
        val results = mutableListOf<LyricsCandidate>()
        val usedIds = HashSet<Long>()
        val dedupeKeys = HashSet<String>()

        fun allocateUniqueId(seed: Long): Long {
            var candidateId = if (seed <= 0L) (results.size + 1L) * 1009L else seed
            while (!usedIds.add(candidateId)) {
                candidateId += 1L
            }
            return candidateId
        }

        fun addCandidateIfUnique(candidate: LyricsCandidate) {
            val key = "${candidate.title.trim().lowercase()}|${candidate.artist.trim().lowercase()}|${candidate.durationSecs}|${candidate.lineCount}|${candidate.isSynced}"
            if (dedupeKeys.add(key)) {
                results.add(candidate)
            }
        }

        suspend fun queryLrcLibIntoResults(searchUrlQuery: String) {
            if (searchUrlQuery.isBlank()) return
            val endpoint = "${AesGcmEndpointVault.unseal(EndpointId.LRCLIB_SEARCH)}${urlEncode(searchUrlQuery)}"
            val request = Request.Builder()
                .url(endpoint)
                .header("User-Agent", AesGcmEndpointVault.unseal(EndpointId.LRCLIB_UA))
                .build()
            try {
                SharedHttpClient.executeCancellable(client, request).use { response ->
                    if (!response.isSuccessful) return
                    val payload = response.body?.string() ?: return
                    val array = JSONArray(payload)
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val rawId = obj.optLong("id", (i + 1).toLong())
                        val trackName = obj.optString("trackName", "")
                        val artistName = obj.optString("artistName", "")
                        val albumName = obj.optString("albumName", "")
                        val duration = obj.optLong("duration", 0L)
                        val synced = obj.optString("syncedLyrics", "").trim()
                        val plain = obj.optString("plainLyrics", "").trim()

                        val (parsedLines, isSynced) = when {
                            synced.isNotEmpty() -> Pair(parseLrcText(synced), true)
                            plain.isNotEmpty() -> Pair(synthesizeProportionalTimestamps(plain, duration), false)
                            else -> Pair(emptyList<TimedLine>(), false)
                        }

                        if (parsedLines.isNotEmpty() && trackName.isNotBlank()) {
                            addCandidateIfUnique(
                                LyricsCandidate(
                                    id = allocateUniqueId(rawId),
                                    title = trackName,
                                    artist = artistName,
                                    album = albumName,
                                    durationSecs = duration,
                                    lineCount = parsedLines.size,
                                    isSynced = isSynced,
                                    lyrics = parsedLines,
                                    source = if (isSynced) "Verified Sync Engine (Synced)" else "Verified Sync Engine (Plain)"
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                Log.w(TAG, "LRCLIB candidate query error for $searchUrlQuery: ${e.message}")
            }
        }

        queryLrcLibIntoResults(cleanQuery)

        // If user searched a specific remix/version tag and exact query returned very few matches,
        // also fetch base title matches so the user can compare mix vs original timing.
        val strippedBaseQuery = sanitizeMetadataToken(cleanQuery)
            .replace(Regex("""(?i)\b(?:remix|slowed|sped\s*up|speed\s*up|nightcore|reverb|acoustic|live|unplugged|cover|instrumental|extended|radio\s*edit|club\s*mix|lofi|lo-fi|clean|explicit)\b"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (results.size < 3 && strippedBaseQuery.isNotBlank() && !strippedBaseQuery.equals(cleanQuery, ignoreCase = true)) {
            queryLrcLibIntoResults(strippedBaseQuery)
        }

        // If Asian/multilingual public endpoints are enabled, also query KuGou candidates for broad coverage
        if (isPublicAsianEndpointsEnabled) {
            try {
                val searchBase = AesGcmEndpointVault.unseal(EndpointId.KUGOU_SEARCH)
                val downloadBase = AesGcmEndpointVault.unseal(EndpointId.KUGOU_DOWNLOAD)
                if (searchBase.isNotBlank() && downloadBase.isNotBlank()) {
                    val kgUrl = "$searchBase?ver=1&man=yes&client=pc&keyword=$encodedQuery"
                    val kgReq = Request.Builder()
                        .url(kgUrl)
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                        .build()
                    SharedHttpClient.executeCancellable(fastFallbackClient, kgReq).use { kgResp ->
                        if (kgResp.isSuccessful) {
                            val kgBody = kgResp.body?.string().orEmpty()
                            val kgCandidates = JSONObject(kgBody).optJSONArray("candidates")
                            if (kgCandidates != null) {
                                val maxCand = kgCandidates.length().coerceAtMost(3)
                                for (k in 0 until maxCand) {
                                    val cand = kgCandidates.getJSONObject(k)
                                    val cId = cand.optString("id", "")
                                    val cKey = cand.optString("accesskey", "")
                                    val song = cand.optString("song", "").ifBlank { cand.optString("songname", "") }
                                    val singer = cand.optString("singer", "")
                                    val dur = cand.optLong("duration", 0L) / 1000L
                                    if (cId.isNotBlank() && cKey.isNotBlank()) {
                                        val dlUrl = "$downloadBase?ver=1&client=pc&id=$cId&accesskey=$cKey&fmt=lrc&charset=utf8"
                                        val dlReq = Request.Builder().url(dlUrl).header("User-Agent", "Mozilla/5.0").build()
                                        SharedHttpClient.executeCancellable(fastFallbackClient, dlReq).use { dlResp ->
                                            if (dlResp.isSuccessful) {
                                                val dlBody = dlResp.body?.string().orEmpty()
                                                val b64 = JSONObject(dlBody).optString("content", "")
                                                if (b64.isNotBlank()) {
                                                    val rawLrc = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                                                    val lines = parseLrcText(rawLrc)
                                                    if (lines.isNotEmpty()) {
                                                        addCandidateIfUnique(
                                                            LyricsCandidate(
                                                                id = allocateUniqueId(cId.hashCode().toLong() and 0x7FFFFFFFL),
                                                                title = song.ifBlank { cleanQuery },
                                                                artist = singer,
                                                                durationSecs = dur,
                                                                lineCount = lines.size,
                                                                isSynced = true,
                                                                lyrics = lines,
                                                                source = "Multilingual Sync Engine"
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                Log.w(TAG, "KuGou candidate search skipped: ${e.message}")
            }
        }

        // Fallback: Resolve via iTunes track search if primary candidate engines returned nothing
        if (results.isEmpty()) {
            val resolvedMeta = queryItunesTrackMeta(cleanQuery)
            if (resolvedMeta != null) {
                val refined = "${resolvedMeta.first} ${resolvedMeta.second}".trim()
                if (!refined.equals(cleanQuery, ignoreCase = true)) {
                    queryLrcLibIntoResults(refined)
                }
            }
        }

        // Rank synced candidates first, then version + duration relevance, then full line count
        results.sortedWith(
            compareByDescending<LyricsCandidate> {
                scoreLyricsCandidateForQuery(
                    candTitle = it.title,
                    candArtist = it.artist,
                    candAlbum = it.album,
                    candDurationSecs = it.durationSecs,
                    lineCount = it.lineCount,
                    isSynced = it.isSynced,
                    query = cleanQuery,
                    preferredDurationSecs = preferredDurationSecs
                )
            }.thenByDescending { it.lineCount }
        )
    }

    private fun decodeLrcLibJsonObject(json: JSONObject, durationSecs: Long?): List<TimedLine> {
        if (json.optBoolean("instrumental", false)) {
            return listOf(
                TimedLine(0L, "♪ Instrumental Arrangement ♪", "♪ Pure Acoustic Melody ♪"),
                TimedLine(4000L, "Enjoy the instrumental passage", "No vocal lyrics for this track")
            )
        }

        val syncedLrc = json.optString("syncedLyrics", "").trim()
        if (syncedLrc.isNotEmpty()) {
            return parseLrcText(syncedLrc)
        }

        val plainLrc = json.optString("plainLyrics", "").trim()
        if (plainLrc.isNotEmpty()) {
            return synthesizeProportionalTimestamps(plainLrc, durationSecs)
        }

        return emptyList()
    }

    /**
     * Queries AMLL TTML DB open community index via raw GitHub mirror for TTML / LRC synced files.
     */
    private suspend fun fetchAmllTtmlCatalog(artist: String, title: String): List<TimedLine> {
        if (title.isBlank()) return emptyList()
        return try {
            val normalizedKey = "${artist.trim()} - ${title.trim()}".replace(Regex("""[\\/:*?"<>|]"""), "_")
            val encodedFile = urlEncode("$normalizedKey.ttml")
            val rawUrl = "${AesGcmEndpointVault.unseal(EndpointId.AMLL_RAW)}$encodedFile"
            val req = Request.Builder()
                .url(rawUrl)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val xmlBody = resp.body?.string().orEmpty()
                if (xmlBody.contains("<tt") || xmlBody.contains("<p ")) {
                    parseTtmlDocument(xmlBody)
                } else {
                    emptyList()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    // =========================================================================
    // TIER 2 IMPLEMENTATIONS: AES-GCM ENCRYPTED COMMUNITY SYNC PROVIDERS
    // =========================================================================

    private suspend fun fetchTier2CommunityProviders(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        // 1. SimpMusic Community API
        val simpResult = querySimpMusicEndpoint(artist, title, durationSecs)
        if (simpResult.isNotEmpty()) return simpResult

        // 2. BetterLyrics / Unison / BiniLyrics TTML & LRC Resolver
        val betterResult = queryBetterOrBiniEndpoint(EndpointId.BETTER_LYRICS_GET, artist, title, durationSecs)
        if (betterResult.isNotEmpty()) return betterResult

        val biniResult = queryBetterOrBiniEndpoint(EndpointId.BINI_LYRICS_GET, artist, title, durationSecs)
        if (biniResult.isNotEmpty()) return biniResult

        // 3. lrc.red / LRCMux community mirrors
        val lrcRedResult = queryLrcRedEndpoint(artist, title, durationSecs)
        if (lrcRedResult.isNotEmpty()) return lrcRedResult

        return emptyList()
    }

    private suspend fun querySimpMusicEndpoint(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        val baseUrl = AesGcmEndpointVault.unseal(EndpointId.SIMPMUSIC_SEARCH)
        if (baseUrl.isBlank() || title.isBlank()) return emptyList()
        return try {
            val url = buildString {
                append(baseUrl).append(urlEncode(title))
                if (artist.isNotBlank()) {
                    append("&artist=").append(urlEncode(artist))
                }
            }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val dataArr = root.optJSONArray("data") ?: return emptyList()
                for (i in 0 until dataArr.length()) {
                    val item = dataArr.getJSONObject(i)
                    val synced = item.optString("syncedLyrics", "").ifBlank { item.optString("lrc", "") }
                    val translated = item.optString("translatedLyrics", "")
                    val romanized = item.optString("romanizedLyrics", "")
                    if (synced.isNotBlank()) {
                        return alignMultiTrackLrc(synced, translated, romanized)
                    }
                    val plain = item.optString("plainLyrics", "")
                    if (plain.isNotBlank()) {
                        return synthesizeProportionalTimestamps(plain, durationSecs)
                    }
                }
                emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    internal fun buildBetterOrBiniQueryUrl(
        baseUrl: String,
        artist: String,
        title: String,
        durationSecs: Long?
    ): String {
        val separator = if (baseUrl.contains('?')) '&' else '?'
        return buildString {
            append(baseUrl)
            append(separator)
            append("s=").append(urlEncode(title))
            if (artist.isNotBlank()) {
                append("&a=").append(urlEncode(artist))
            }
            if (durationSecs != null && durationSecs > 0L) {
                append("&d=").append(durationSecs)
            }
        }
    }

    private suspend fun queryBetterOrBiniEndpoint(
        endpointId: EndpointId,
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        val baseUrl = AesGcmEndpointVault.unseal(endpointId)
        if (baseUrl.isBlank() || title.isBlank()) return emptyList()
        return try {
            val queryUrl = buildBetterOrBiniQueryUrl(baseUrl, artist, title, durationSecs)
            val req = Request.Builder()
                .url(queryUrl)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                if (body.contains("<tt") || body.contains("<p ")) {
                    return parseTtmlDocument(body)
                }
                val json = JSONObject(body)
                val ttml = json.optString("ttml", "")
                if (ttml.isNotBlank()) {
                    return parseTtmlDocument(ttml)
                }
                val lrc = json.optString("lyrics", "").ifBlank { json.optString("syncedLyrics", "") }
                if (lrc.isNotBlank()) {
                    return parseLrcText(lrc)
                }
                emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    private suspend fun queryLrcRedEndpoint(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        val baseUrl = AesGcmEndpointVault.unseal(EndpointId.LRC_RED_SEARCH)
        if (baseUrl.isBlank()) return emptyList()
        return try {
            val q = urlEncode("$artist $title".trim())
            val req = Request.Builder()
                .url("$baseUrl?q=$q")
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                if (body.trimStart().startsWith("[")) {
                    val arr = JSONArray(body)
                    if (arr.length() > 0) {
                        return decodeLrcLibJsonObject(arr.getJSONObject(0), durationSecs)
                    }
                }
                emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    // =========================================================================
    // TIER 3 IMPLEMENTATIONS: ENCRYPTED MULTI-SCRIPT & EDITORIAL RESOLVERS
    // =========================================================================

    private suspend fun queryEncryptedMultiScriptResolver(artist: String, title: String): List<TimedLine> {
        val searchBase = AesGcmEndpointVault.unseal(EndpointId.MULTI_SCRIPT_SEARCH)
        val lyricBase = AesGcmEndpointVault.unseal(EndpointId.MULTI_SCRIPT_LYRIC)
        val originHeader = AesGcmEndpointVault.unseal(EndpointId.MULTI_SCRIPT_ORIGIN)
        if (searchBase.isBlank() || lyricBase.isBlank()) return emptyList()

        return try {
            val query = "$artist $title".trim()
            val encodedQuery = urlEncode(query)
            val searchUrl = "$searchBase?s=$encodedQuery&type=1&limit=3&offset=0"
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64)")
                .header("Referer", originHeader)
                .build()

            var trackId = 0L
            val lowerTitle = title.trim().lowercase()
            SharedHttpClient.executeCancellable(fastFallbackClient, searchReq).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
                for (i in 0 until songs.length()) {
                    val sObj = songs.getJSONObject(i)
                    val sName = sObj.optString("name", "").trim().lowercase()
                    // Strict verification: track name must contain or match the queried title
                    if (sName.contains(lowerTitle) || lowerTitle.contains(sName)) {
                        trackId = sObj.optLong("id", 0L)
                        break
                    }
                }
            }

            if (trackId <= 0L) return emptyList()

            val detailUrl = "$lyricBase?os=pc&id=$trackId&lv=-1&kv=-1&tv=-1&rv=-1"
            val detailReq = Request.Builder()
                .url(detailUrl)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64)")
                .header("Referer", originHeader)
                .build()

            SharedHttpClient.executeCancellable(fastFallbackClient, detailReq).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                val json = JSONObject(body)
                val primaryLrc = json.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
                val translatedLrc = json.optJSONObject("tlyric")?.optString("lyric", "").orEmpty()
                val romanizedLrc = json.optJSONObject("romalrc")?.optString("lyric", "").orEmpty()

                if (primaryLrc.isNotBlank()) {
                    alignMultiTrackLrc(primaryLrc, translatedLrc, romanizedLrc)
                } else {
                    emptyList()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Queries KuGou public lyrics search and base64 LRC download endpoints as failover.
     */
    suspend fun fetchKuGouLyrics(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        val searchBase = AesGcmEndpointVault.unseal(EndpointId.KUGOU_SEARCH)
        val downloadBase = AesGcmEndpointVault.unseal(EndpointId.KUGOU_DOWNLOAD)
        if (searchBase.isBlank() || downloadBase.isBlank() || title.isBlank()) return emptyList()

        return try {
            val query = if (artist.isNotBlank()) "$artist - $title" else title
            val encodedKeyword = urlEncode(query)
            val durationMs = if (durationSecs != null && durationSecs > 0) durationSecs * 1000L else 0L

            val searchUrl = buildString {
                append(searchBase).append("?ver=1&man=yes&client=pc&keyword=").append(encodedKeyword)
                if (durationMs > 0) {
                    append("&duration=").append(durationMs)
                }
            }

            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build()

            var lyricId = ""
            var accessKey = ""

            SharedHttpClient.executeCancellable(fastFallbackClient, searchReq).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val candidates = root.optJSONArray("candidates") ?: return emptyList()
                val lowerTarget = title.trim().lowercase()
                if (candidates.length() > 0) {
                    var bestCandidate: JSONObject? = null
                    var minDiff = Long.MAX_VALUE

                    for (i in 0 until candidates.length()) {
                        val cand = candidates.getJSONObject(i)
                        val songName = cand.optString("songname", "").ifBlank { cand.optString("song", "") }.trim().lowercase()
                        // Ensure the candidate songname contains the requested title keywords
                        if (lowerTarget.isNotBlank() && !songName.contains(lowerTarget) && !lowerTarget.contains(songName)) {
                            continue
                        }

                        val candDur = cand.optLong("duration", 0L)
                        if (durationMs > 0 && candDur > 0) {
                            val diff = abs(candDur - durationMs)
                            if (diff < minDiff) {
                                minDiff = diff
                                bestCandidate = cand
                            }
                        } else if (bestCandidate == null) {
                            bestCandidate = cand
                        }
                    }

                    if (bestCandidate != null) {
                        lyricId = bestCandidate.optString("id", "")
                        accessKey = bestCandidate.optString("accesskey", "")
                    }
                }
            }

            if (lyricId.isBlank() || accessKey.isBlank()) return emptyList()

            val downloadUrl = "$downloadBase?ver=1&client=pc&id=$lyricId&accesskey=$accessKey&fmt=lrc&charset=utf8"
            val downloadReq = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build()

            SharedHttpClient.executeCancellable(fastFallbackClient, downloadReq).use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                val root = JSONObject(body)
                val base64Content = root.optString("content", "").trim()
                if (base64Content.isNotEmpty()) {
                    val decodedBytes = Base64.decode(base64Content, Base64.DEFAULT)
                    val lrcString = String(decodedBytes, Charsets.UTF_8)
                    if (lrcString.isNotBlank()) {
                        parseLrcText(lrcString)
                    } else emptyList()
                } else emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "KuGou lookup skipped for $title: ${e.message}")
            emptyList()
        }
    }

    private suspend fun queryEncryptedEditorialSummary(artist: String, title: String): String {
        val searchBase = AesGcmEndpointVault.unseal(EndpointId.ANNOTATION_SEARCH)
        val detailBase = AesGcmEndpointVault.unseal(EndpointId.ANNOTATION_DETAIL)
        val query = "$title $artist".trim()
        if (searchBase.isBlank() || detailBase.isBlank() || query.isBlank()) return ""

        return try {
            val encoded = urlEncode(query)
            val req = Request.Builder()
                .url("$searchBase?per_page=3&q=$encoded")
                .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile)")
                .build()

            var itemId = 0L
            SharedHttpClient.executeCancellable(fastFallbackClient, req).use { resp ->
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string() ?: return ""
                val sections = JSONObject(body).optJSONObject("response")?.optJSONArray("sections") ?: return ""
                for (i in 0 until sections.length()) {
                    val sec = sections.getJSONObject(i)
                    val secType = sec.optString("type")
                    if (secType == "song" || secType == "top_hit") {
                        val hits = sec.optJSONArray("hits") ?: continue
                        for (j in 0 until hits.length()) {
                            val hit = hits.getJSONObject(j)
                            if (hit.optString("type") == "song") {
                                val candidateId = hit.optJSONObject("result")?.optLong("id", 0L) ?: 0L
                                if (candidateId > 0L) {
                                    itemId = candidateId
                                    break
                                }
                            }
                        }
                    }
                    if (itemId > 0L) break
                }
            }

            if (itemId <= 0L) return ""

            val detailReq = Request.Builder()
                .url("$detailBase$itemId")
                .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile)")
                .build()

            SharedHttpClient.executeCancellable(fastFallbackClient, detailReq).use { resp ->
                if (!resp.isSuccessful) return ""
                val body = resp.body?.string() ?: return ""
                val songNode = JSONObject(body).optJSONObject("response")?.optJSONObject("song") ?: return ""
                val description = songNode.optString("description_preview", "").trim()
                if (description.isNotBlank() && description != "?") {
                    description.lineSequence().firstOrNull { it.isNotBlank() }?.take(280)?.trim().orEmpty()
                } else {
                    ""
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ""
        }
    }

    // =========================================================================
    // TIER 4 IMPLEMENTATION: LYRICS.OVH OPEN ARCHIVE
    // =========================================================================

    private suspend fun fetchLyricsOvhArchive(
        artist: String,
        title: String,
        durationSecs: Long?
    ): List<TimedLine> {
        if (artist.isBlank() || title.isBlank()) return emptyList()
        return try {
            val url = "${AesGcmEndpointVault.unseal(EndpointId.OVH_GET)}${urlEncode(artist)}/${urlEncode(title)}"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "LyricsSyncOpenClient/2.0")
                .build()

            SharedHttpClient.executeCancellable(fastFallbackClient, request).use { response ->
                if (!response.isSuccessful) return emptyList()
                val bodyStr = response.body?.string() ?: return emptyList()
                val plainLyrics = JSONObject(bodyStr).optString("lyrics", "").trim()
                if (plainLyrics.isNotEmpty()) {
                    synthesizeProportionalTimestamps(plainLyrics, durationSecs)
                } else {
                    emptyList()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            emptyList()
        }
    }

    // =========================================================================
    // CLEAN-ROOM SINGLE-PASS LRC & TTML LEXER ENGINE
    // =========================================================================

    /**
     * Single-pass character-stream LRC parser without heavy Regex allocations.
     * Supports `[mm:ss.xx]`, `[mm:ss:xxx]`, multiple timestamps per line, and inline word tags `<mm:ss.xx>`.
     */
    fun parseLrcText(lrcText: String): List<TimedLine> {
        if (lrcText.isBlank()) return emptyList()
        val parsedEntries = ArrayList<TimedLine>(64)

        for (rawLine in lrcText.lineSequence()) {
            val line = rawLine.trim()
            if (line.length < 6 || line[0] != '[') continue

            val timestamps = LongArray(4)
            var tsCount = 0
            var cursor = 0
            val len = line.length

            while (cursor < len && line[cursor] == '[') {
                val closeIdx = line.indexOf(']', cursor + 1)
                if (closeIdx == -1) break
                val timeMs = parseBracketTimecode(line, cursor + 1, closeIdx)
                if (timeMs >= 0L) {
                    if (tsCount < timestamps.size) {
                        timestamps[tsCount++] = timeMs
                    }
                    cursor = closeIdx + 1
                } else {
                    break
                }
            }

            if (tsCount == 0) continue

            val parsedWords = parseInlineTimedWords(line, cursor, len, timestamps[0])
            val cleanedLyric = stripInlineTimingTags(line, cursor, len).trim()
            if (cleanedLyric.isNotEmpty()) {
                for (i in 0 until tsCount) {
                    parsedEntries.add(
                        TimedLine(
                            timeMs = timestamps[i],
                            text = cleanedLyric,
                            words = if (i == 0) parsedWords else emptyList()
                        )
                    )
                }
            }
        }

        if (parsedEntries.isEmpty()) return emptyList()
        parsedEntries.sortBy { it.timeMs }
        return computeLineDurations(parsedEntries)
    }

    /**
     * Clean-room TTML (`<p begin="..." end="...">`) parser for AMLL TTML DB & BetterLyrics.
     */
    fun parseTtmlDocument(ttmlXml: String): List<TimedLine> {
        if (ttmlXml.isBlank()) return emptyList()
        val results = ArrayList<TimedLine>(64)
        var searchPos = 0

        while (true) {
            val pStart = ttmlXml.indexOf("<p", searchPos)
            if (pStart == -1) break
            val tagClose = ttmlXml.indexOf('>', pStart + 2)
            if (tagClose == -1) break
            val pEnd = ttmlXml.indexOf("</p>", tagClose + 1)
            if (pEnd == -1) break

            val headerSlice = ttmlXml.substring(pStart, tagClose)
            val beginStr = extractXmlAttribute(headerSlice, "begin")
            val endStr = extractXmlAttribute(headerSlice, "end")

            val beginMs = parseFlexibleTimecode(beginStr)
            val endMs = parseFlexibleTimecode(endStr)

            val innerContent = ttmlXml.substring(tagClose + 1, pEnd)
            val translationText = extractTtmlSubSpan(innerContent, "x-translation")
            val romanText = extractTtmlSubSpan(innerContent, "x-roman")
            val mainText = stripXmlTags(innerContent).trim()
            val parsedWords = parseTtmlWordSpans(innerContent, beginMs, endMs)

            if (beginMs >= 0L && mainText.isNotEmpty()) {
                val duration = if (endMs > beginMs) (endMs - beginMs).coerceIn(800L, 15000L) else 4000L
                results.add(
                    TimedLine(
                        timeMs = beginMs,
                        text = mainText,
                        translation = translationText,
                        romanization = romanText,
                        durationMs = duration,
                        nativeText = mainText,
                        words = parsedWords
                    )
                )
            }
            searchPos = pEnd + 4
        }

        if (results.isEmpty()) return emptyList()
        results.sortBy { it.timeMs }
        return computeLineDurations(results)
    }

    private fun parseInlineTimedWords(src: String, start: Int, end: Int, lineStartTimeMs: Long): List<com.example.data.TimedWord> {
        val words = ArrayList<com.example.data.TimedWord>()
        var cursor = start
        var currentStartMs = lineStartTimeMs
        val wordBuilder = StringBuilder()

        while (cursor < end) {
            val ch = src[cursor]
            if (ch == '<' || ch == '[') {
                val closeChar = if (ch == '<') '>' else ']'
                val closeIdx = src.indexOf(closeChar, cursor + 1)
                if (closeIdx != -1 && closeIdx - cursor <= 14) {
                    val tagContent = src.substring(cursor + 1, closeIdx)
                    val parsedTime = parseFlexibleTimecode(tagContent)
                    if (parsedTime >= 0L) {
                        val actualTime = if (parsedTime < lineStartTimeMs) {
                            lineStartTimeMs + parsedTime
                        } else {
                            parsedTime
                        }
                        val wordStr = wordBuilder.toString().trim()
                        if (wordStr.isNotEmpty()) {
                            words.add(
                                com.example.data.TimedWord(
                                    word = wordStr,
                                    startMs = currentStartMs,
                                    endMs = actualTime.coerceAtLeast(currentStartMs + 100L)
                                )
                            )
                        }
                        wordBuilder.clear()
                        currentStartMs = actualTime
                        cursor = closeIdx + 1
                        continue
                    }
                }
            }
            wordBuilder.append(ch)
            cursor++
        }
        val remaining = wordBuilder.toString().trim()
        if (remaining.isNotEmpty()) {
            words.add(
                com.example.data.TimedWord(
                    word = remaining,
                    startMs = currentStartMs,
                    endMs = currentStartMs + 1200L
                )
            )
        }
        return words
    }

    private fun parseTtmlWordSpans(innerXml: String, lineBeginMs: Long, lineEndMs: Long): List<com.example.data.TimedWord> {
        val words = ArrayList<com.example.data.TimedWord>()
        var cursor = 0
        while (true) {
            val spanStart = innerXml.indexOf("<span", cursor)
            if (spanStart == -1) break
            val tagClose = innerXml.indexOf('>', spanStart + 5)
            if (tagClose == -1) break
            val spanEnd = innerXml.indexOf("</span>", tagClose + 1)
            if (spanEnd == -1) break

            val header = innerXml.substring(spanStart, tagClose)
            if (!header.contains("x-translation") && !header.contains("x-roman")) {
                val beginStr = extractXmlAttribute(header, "begin")
                val endStr = extractXmlAttribute(header, "end")
                val wordText = stripXmlTags(innerXml.substring(tagClose + 1, spanEnd)).trim()
                    var wBegin = if (beginStr.isNotEmpty()) parseFlexibleTimecode(beginStr) else lineBeginMs
                    var wEnd = if (endStr.isNotEmpty()) parseFlexibleTimecode(endStr) else (if (lineEndMs > wBegin) lineEndMs else wBegin + 400L)
                    if (wBegin >= 0L) {
                        if (wBegin < lineBeginMs) {
                            wBegin += lineBeginMs
                            if (wEnd < lineBeginMs) {
                                wEnd += lineBeginMs
                            }
                        } else if (wEnd < wBegin) {
                            wEnd += wBegin
                        }
                        if (wEnd <= wBegin) {
                            wEnd = wBegin + 300L
                        }
                        words.add(
                            com.example.data.TimedWord(
                                word = wordText,
                                startMs = wBegin,
                                endMs = wEnd
                            )
                        )
                    }
            }
            cursor = spanEnd + 7
        }
        return words
    }

    private fun parseBracketTimecode(src: String, start: Int, end: Int): Long {
        val colonIdx = src.indexOf(':', start)
        if (colonIdx == -1 || colonIdx >= end) return -1L

        val minVal = parsePositiveLong(src, start, colonIdx)
        if (minVal < 0L) return -1L

        var fracSeparator = src.indexOf('.', colonIdx + 1)
        if (fracSeparator == -1 || fracSeparator >= end) {
            fracSeparator = src.indexOf(':', colonIdx + 1)
        }

        return if (fracSeparator != -1 && fracSeparator < end) {
            val secVal = parsePositiveLong(src, colonIdx + 1, fracSeparator)
            val fracVal = parsePositiveLong(src, fracSeparator + 1, end)
            if (secVal < 0L || fracVal < 0L) return -1L
            val digits = end - (fracSeparator + 1)
            val millis = when (digits) {
                1 -> fracVal * 100L
                2 -> fracVal * 10L
                3 -> fracVal
                else -> fracVal.toString().take(3).toLongOrNull() ?: 0L
            }
            (minVal * 60_000L) + (secVal * 1_000L) + millis
        } else {
            val secVal = parsePositiveLong(src, colonIdx + 1, end)
            if (secVal < 0L) return -1L
            (minVal * 60_000L) + (secVal * 1_000L)
        }
    }

    private fun parseFlexibleTimecode(raw: String): Long {
        if (raw.isBlank()) return -1L
        val clean = raw.trim().replace(',', '.')
        if (clean.endsWith("s") && !clean.contains(':')) {
            val secs = clean.removeSuffix("s").toDoubleOrNull() ?: return -1L
            return (secs * 1000.0).toLong()
        }
        val parts = clean.split(':')
        return try {
            when (parts.size) {
                3 -> {
                    val hrs = parts[0].toLong()
                    val mins = parts[1].toLong()
                    val secs = parts[2].toDouble()
                    (hrs * 3_600_000L) + (mins * 60_000L) + (secs * 1000.0).toLong()
                }
                2 -> {
                    val mins = parts[0].toLong()
                    val secs = parts[1].toDouble()
                    (mins * 60_000L) + (secs * 1000.0).toLong()
                }
                1 -> {
                    val valDouble = parts[0].toDouble()
                    if (valDouble > 100.0 && !parts[0].contains('.')) {
                        valDouble.toLong()
                    } else if (valDouble in 0.0..100.0 && !parts[0].contains('.')) {
                        (valDouble * 10.0).toLong()
                    } else {
                        (valDouble * 1000.0).toLong()
                    }
                }
                else -> -1L
            }
        } catch (e: Exception) {
            -1L
        }
    }

    private fun parsePositiveLong(s: String, from: Int, to: Int): Long {
        if (from >= to) return -1L
        var acc = 0L
        for (i in from until to) {
            val ch = s[i]
            if (ch !in '0'..'9') return -1L
            acc = acc * 10L + (ch - '0')
        }
        return acc
    }

    private fun stripInlineTimingTags(src: String, start: Int, end: Int): String {
        val sb = StringBuilder(end - start)
        var i = start
        while (i < end) {
            val ch = src[i]
            if (ch == '<' || ch == '[') {
                val closeChar = if (ch == '<') '>' else ']'
                val closeIdx = src.indexOf(closeChar, i + 1)
                if (closeIdx != -1 && closeIdx - i <= 12 && src.substring(i + 1, closeIdx).any { it.isDigit() }) {
                    i = closeIdx + 1
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun extractXmlAttribute(tagHeader: String, attrName: String): String {
        val token = "$attrName=\""
        val start = tagHeader.indexOf(token)
        if (start == -1) return ""
        val valStart = start + token.length
        val valEnd = tagHeader.indexOf('"', valStart)
        return if (valEnd != -1) tagHeader.substring(valStart, valEnd) else ""
    }

    private fun extractTtmlSubSpan(innerXml: String, roleSubstring: String): String {
        val idx = innerXml.indexOf(roleSubstring)
        if (idx == -1) return ""
        val openEnd = innerXml.indexOf('>', idx)
        if (openEnd == -1) return ""
        val closeStart = innerXml.indexOf("</span>", openEnd)
        if (closeStart == -1) return ""
        return stripXmlTags(innerXml.substring(openEnd + 1, closeStart)).trim()
    }

    private fun stripXmlTags(xml: String): String {
        // First remove translation/romanization spans so they don't duplicate in main text
        val withoutMetaSpans = xml.replace(Regex("""<span[^>]*tm:role=["']x-(?:translation|roman)["'][^>]*>.*?</span>"""), "")
        val sb = StringBuilder(withoutMetaSpans.length)
        var inTag = false
        for (ch in withoutMetaSpans) {
            if (ch == '<') {
                inTag = true
            } else if (ch == '>') {
                inTag = false
            } else if (!inTag) {
                sb.append(ch)
            }
        }
        return sb.toString()
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
    }

    // =========================================================================
    // MULTI-SCRIPT FUSION & TIMESTAMP INTERPOLATION
    // =========================================================================

    private fun alignMultiTrackLrc(
        primaryLrc: String,
        translatedLrc: String,
        romanizedLrc: String = ""
    ): List<TimedLine> {
        val primaryLines = parseLrcText(primaryLrc)
        if (translatedLrc.isBlank() && romanizedLrc.isBlank()) return primaryLines

        val transEntries = buildSortedTimeMap(translatedLrc)
        val romaEntries = buildSortedTimeMap(romanizedLrc)

        return primaryLines.map { line ->
            val matchedTrans = findNearestTimedText(transEntries, line.timeMs, 1200L)
            val matchedRoma = findNearestTimedText(romaEntries, line.timeMs, 1200L)
            line.copy(
                translation = matchedTrans,
                romanization = matchedRoma
            )
        }
    }

    private fun buildSortedTimeMap(rawLrc: String): List<Pair<Long, String>> {
        if (rawLrc.isBlank()) return emptyList()
        return parseLrcText(rawLrc).map { it.timeMs to it.text }
    }

    private fun findNearestTimedText(
        entries: List<Pair<Long, String>>,
        targetMs: Long,
        toleranceMs: Long
    ): String {
        if (entries.isEmpty()) return ""
        var low = 0
        var high = entries.size - 1
        var bestIdx = -1
        var bestDiff = Long.MAX_VALUE

        while (low <= high) {
            val mid = (low + high) ushr 1
            val midTime = entries[mid].first
            val diff = abs(midTime - targetMs)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = mid
            }
            if (midTime < targetMs) {
                low = mid + 1
            } else if (midTime > targetMs) {
                high = mid - 1
            } else {
                return entries[mid].second
            }
        }
        return if (bestIdx != -1 && bestDiff <= toleranceMs) entries[bestIdx].second else ""
    }

    private fun fuseMultiScriptStreams(
        primary: List<TimedLine>,
        supplementary: List<TimedLine>
    ): List<TimedLine> {
        if (supplementary.isEmpty()) return primary
        return primary.map { base ->
            val closest = supplementary.minByOrNull { abs(it.timeMs - base.timeMs) }
                ?.takeIf { abs(it.timeMs - base.timeMs) <= 1500L }
            base.copy(
                translation = base.translation.ifBlank { closest?.translation.orEmpty() },
                romanization = base.romanization.ifBlank { closest?.romanization.orEmpty() },
                meaning = base.meaning.ifBlank { closest?.meaning.orEmpty() }
            )
        }
    }

    private fun finalizeEnrichedLines(
        lines: List<TimedLine>,
        editorialSummary: String
    ): List<TimedLine> {
        return lines.map { rawLine ->
            val enriched = SyncedLyricLine.enrichTimedLine(rawLine, true)
            if (enriched.meaning.isBlank() && editorialSummary.isNotBlank()) {
                enriched.copy(meaning = editorialSummary)
            } else {
                enriched
            }
        }
    }

    private fun computeLineDurations(lines: List<TimedLine>): List<TimedLine> {
        if (lines.isEmpty()) return emptyList()
        return List(lines.size) { idx ->
            val current = lines[idx]
            val computedDuration = if (idx < lines.lastIndex) {
                (lines[idx + 1].timeMs - current.timeMs).coerceIn(1000L, 12000L)
            } else {
                5000L
            }
            val adjustedWords = if (current.words.isNotEmpty()) {
                val lineEnd = current.timeMs + computedDuration
                current.words.mapIndexed { wIdx, tw ->
                    if (wIdx == current.words.lastIndex && tw.endMs > lineEnd) {
                        tw.copy(endMs = lineEnd.coerceAtLeast(tw.startMs + 100L))
                    } else tw
                }
            } else current.words
            current.copy(durationMs = computedDuration, words = adjustedWords)
        }
    }

    private fun synthesizeProportionalTimestamps(
        plainText: String,
        durationSecs: Long?
    ): List<TimedLine> {
        val cleanLines = plainText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
            .toList()

        if (cleanLines.isEmpty()) return emptyList()

        val totalMs = ((durationSecs ?: 180L).coerceAtLeast(30L)) * 1000L
        val stepMs = if (cleanLines.size > 1) {
            (totalMs - 4000L).coerceAtLeast(1000L) / (cleanLines.size - 1)
        } else {
            4000L
        }

        return cleanLines.mapIndexed { index, text ->
            TimedLine(
                timeMs = index * stepMs,
                text = text,
                durationMs = stepMs.coerceAtLeast(2500L)
            )
        }
    }

    private val VERSION_MODIFIER_KEYWORDS = listOf(
        "remix", "slowed", "sped up", "speed up", "nightcore", "reverb",
        "acoustic", "live", "unplugged", "cover", "instrumental",
        "radio edit", "extended", "club mix", "vip", "lofi", "lo-fi", "mashup"
    )

    fun scoreLyricsCandidateForQuery(
        candTitle: String,
        candArtist: String,
        candAlbum: String,
        candDurationSecs: Long,
        lineCount: Int,
        isSynced: Boolean,
        query: String,
        preferredDurationSecs: Long? = null
    ): Int {
        var score = 0
        if (isSynced) score += 200 else score += 20
        score += when {
            lineCount >= 18 -> 45
            lineCount >= 12 -> 30
            lineCount >= 6 -> 12
            else -> -15
        }

        val lowerQuery = query.lowercase()
        val lowerCandMeta = "${candTitle.lowercase()} ${candAlbum.lowercase()} ${candArtist.lowercase()}"
        val requestedModifiers = VERSION_MODIFIER_KEYWORDS.filter { lowerQuery.contains(it) }
        val candidateModifiers = VERSION_MODIFIER_KEYWORDS.filter { lowerCandMeta.contains(it) }

        if (requestedModifiers.isNotEmpty()) {
            val matched = requestedModifiers.count { lowerCandMeta.contains(it) }
            score += matched * 55
            if (matched == 0 && candidateModifiers.isNotEmpty()) {
                score -= 20
            }
        } else if (candidateModifiers.isNotEmpty()) {
            // Avoid accidentally preferring a remix/slowed/live cut when user didn't ask for one
            score -= 35
        }

        if (preferredDurationSecs != null && preferredDurationSecs > 0L && candDurationSecs > 0L) {
            val diff = abs(candDurationSecs - preferredDurationSecs)
            score += when {
                diff <= 5L -> 60
                diff <= 12L -> 35
                diff <= 20L -> 12
                diff > 35L -> -35
                else -> -10
            }
        }

        return score
    }

    fun sanitizeSearchQueryKeepVersion(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)\((?:official\s*(?:music\s*)?(?:video|audio|visualizer|lyric\s*video)|lyrics|hd|4k).*?\)"""), "")
            .replace(Regex("""(?i)\[(?:official\s*(?:music\s*)?(?:video|audio|visualizer|lyric\s*video)|lyrics|hd|4k).*?\]"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        val lower = cleaned.lowercase()
        return if (
            lower == "unknown" ||
            lower == "unknown artist" ||
            lower == "music player" ||
            lower == "external source" ||
            lower == "manual search" ||
            lower == "song identifier" ||
            lower == "various artists"
        ) {
            ""
        } else {
            cleaned
        }
    }

    fun sanitizeMetadataToken(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)\((?:feat|ft|official|lyrics|audio|video|visualizer|remaster).*?\)"""), "")
            .replace(Regex("""(?i)\[(?:feat|ft|official|lyrics|audio|video|visualizer|remaster).*?\]"""), "")
            .replace(Regex("""(?i)-\s*(?:official|remastered|single|version).*?$"""), "")
            .trim()
        val lower = cleaned.lowercase()
        return if (
            lower == "unknown" ||
            lower == "unknown artist" ||
            lower == "music player" ||
            lower == "external source" ||
            lower == "manual search" ||
            lower == "song identifier" ||
            lower == "various artists"
        ) {
            ""
        } else {
            cleaned
        }
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
