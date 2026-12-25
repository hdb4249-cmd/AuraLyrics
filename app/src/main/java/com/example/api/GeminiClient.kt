package com.example.api

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.data.TimedLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

data class IdentifiedTrackResult(
    val title: String,
    val artist: String,
    val album: String = "",
    val matchedLyric: String = "",
    val secondaryLyric: String = "",
    val versionModifier: String = "",
    val estimatedTimestampMs: Long = -1L,
    val confidence: Float = 0f
)

data class GeminiAudioIdOutcome(
    val track: IdentifiedTrackResult? = null,
    val errorMessage: String? = null
)

/**
 * Token-Free Song Recognition & Synced Lyrics Client.
 *
 * Uses 100% free public endpoints and on-device speech recognition without consuming
 * any Gemini / Firebase AI Logic tokens:
 * 1. Free AudD Audio Fingerprinting API (`https://api.audd.io/`) returning exact track metadata
 *    and `timecode` playback timestamp (`MM:SS`).
 * 2. On-Device Android `SpeechRecognizer` + Free Multi-Provider Lyric-to-Timestamp Matcher
 *    (LRCLIB `/api/search`, AudD `findLyrics`, iTunes, and Deezer) to match heard vocal phrases
 *    directly to `[mm:ss.xx]` synced lyric timestamps.
 */
object GeminiClient {

    private const val TAG = "FreeAudioRecognition"
    private const val AUDD_API_URL = "https://api.audd.io/"
    private const val AUDD_FIND_LYRICS_URL = "https://api.audd.io/findLyrics/?q="
    private const val LRCLIB_SEARCH_URL = "https://lrclib.net/api/search?q="
    private const val DEFAULT_FREE_AUDD_TOKEN = "test"
    private const val MAX_INLINE_AUDIO_BYTES = 19 * 1024 * 1024

    private val httpClient: OkHttpClient get() = SharedHttpClient.uploadClient

    /**
     * Identifies a song from captured microphone WAV audio using the free AudD audio
     * fingerprinting endpoint and/or on-device SpeechRecognizer lyric phrase matching.
     * Consumes zero AI tokens.
     */
    suspend fun identifySongFromAudioWav(
        wavBytes: ByteArray,
        transcribedLyricHint: String = ""
    ): GeminiAudioIdOutcome = withContext(Dispatchers.IO) {
        if (wavBytes.size <= 44 && transcribedLyricHint.isBlank()) {
            return@withContext GeminiAudioIdOutcome(errorMessage = "Audio clip was too short to analyze.")
        }
        if (wavBytes.size > MAX_INLINE_AUDIO_BYTES) {
            return@withContext GeminiAudioIdOutcome(errorMessage = "Audio clip exceeded maximum size limit.")
        }

        var auddError: String? = null

        // 1. Primary: Free AudD Audio Fingerprinting API with exact timecode timestamp
        if (wavBytes.size > 44) {
            try {
                val mediaType = "audio/wav".toMediaType()
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("api_token", DEFAULT_FREE_AUDD_TOKEN)
                    .addFormDataPart("return", "timecode,apple_music,deezer")
                    .addFormDataPart(
                        "file",
                        "ambient_sample.wav",
                        wavBytes.toRequestBody(mediaType)
                    )
                    .build()

                val request = Request.Builder()
                    .url(AUDD_API_URL)
                    .header("User-Agent", "AuraLyrics/1.0 (Android; Free Recognition Engine)")
                    .post(body)
                    .build()

                SharedHttpClient.executeCancellable(httpClient, request).use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (response.isSuccessful && rawBody.isNotBlank()) {
                        val parsed = parseAudDResponseJson(rawBody)
                        if (parsed != null) {
                            return@withContext GeminiAudioIdOutcome(track = parsed)
                        }
                        auddError = extractAudDErrorMessage(rawBody)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AudD free audio fingerprint request failed: ${e.message}")
            }
        }

        // 2. Secondary: Zero-Key On-Device Speech-to-Lyric Timestamp Alignment via LRCLIB & AudD findLyrics
        val cleanHint = transcribedLyricHint.trim()
        if (cleanHint.length >= 3) {
            val matchedByLyric = identifySongFromTranscribedLyric(cleanHint)
            if (matchedByLyric != null) {
                return@withContext GeminiAudioIdOutcome(track = matchedByLyric)
            }
        }

        GeminiAudioIdOutcome(
            track = null,
            errorMessage = auddError
                ?: "Could not recognize this song from the clip. Hold the phone closer to the speaker or sing/play a clear lyric line."
        )
    }

    /**
     * Captures audible sung words using Android's free built-in on-device [SpeechRecognizer]
     * without consuming any cloud AI tokens.
     */
    suspend fun captureLyricPhraseWithSpeechRecognizer(
        context: Context,
        timeoutMs: Long = 3600L
    ): String = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return@withContext ""
        }
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val mainHandler = Handler(Looper.getMainLooper())
                var recognizer: SpeechRecognizer? = null
                var bestPartial = ""
                var finished = false
                var timeoutRunnable: Runnable? = null

                fun finishWith(text: String) {
                    if (finished) return
                    finished = true
                    timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    timeoutRunnable = null
                    try {
                        recognizer?.stopListening()
                        recognizer?.cancel()
                        recognizer?.destroy()
                    } catch (_: Throwable) {}
                    if (cont.isActive) {
                        cont.resume(text.trim())
                    }
                }

                try {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                    recognizer.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}

                        override fun onError(error: Int) {
                            finishWith(bestPartial)
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val top = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                            finishWith(top.ifBlank { bestPartial })
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partials = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val candidate = partials?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                            if (candidate.length > bestPartial.length) {
                                bestPartial = candidate
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    }
                    recognizer.startListening(intent)

                    val runnable = Runnable { finishWith(bestPartial) }
                    timeoutRunnable = runnable
                    mainHandler.postDelayed(runnable, (timeoutMs - 250L).coerceAtLeast(1200L))

                    cont.invokeOnCancellation {
                        mainHandler.post {
                            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                            timeoutRunnable = null
                            try {
                                recognizer?.cancel()
                                recognizer?.destroy()
                            } catch (_: Throwable) {}
                        }
                    }
                } catch (_: Throwable) {
                    finishWith(bestPartial)
                }
            }
        } ?: ""
    }

    /**
     * Resolves a song and its exact [mm:ss.xx] playback timestamp from a transcribed lyric phrase
     * by querying free public APIs (LRCLIB `/api/search` and AudD `findLyrics`) and aligning
     * the heard words against synchronized LRC lines.
     */
    suspend fun identifySongFromTranscribedLyric(
        heardPhrase: String,
        secondaryPhrase: String = ""
    ): IdentifiedTrackResult? = withContext(Dispatchers.IO) {
        val cleanPhrase = heardPhrase.trim()
        if (cleanPhrase.length < 3) return@withContext null

        try {
            val encoded = URLEncoder.encode(cleanPhrase, "UTF-8")

            // 1. Query LRCLIB free search endpoint directly with the heard lyric phrase
            val lrcRequest = Request.Builder()
                .url("$LRCLIB_SEARCH_URL$encoded")
                .header("User-Agent", "AuraLyrics/1.0 (Android; Free Lyric Matcher)")
                .get()
                .build()

            val lrcCandidates = mutableListOf<Triple<String, String, List<TimedLine>>>()
            try {
                SharedHttpClient.executeCancellable(httpClient, lrcRequest).use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.trim().startsWith("[")) {
                        val arr = JSONArray(body)
                        val limit = arr.length().coerceAtMost(6)
                        for (i in 0 until limit) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val trackName = obj.optString("trackName", obj.optString("name", "")).trim()
                            val artistName = obj.optString("artistName", "").trim()
                            val syncedLrc = obj.optString("syncedLyrics", "").trim()
                            if (trackName.isNotBlank() && syncedLrc.isNotBlank()) {
                                val parsedLines = LrcLibClient.parseLrcText(syncedLrc)
                                if (parsedLines.isNotEmpty()) {
                                    lrcCandidates.add(Triple(trackName, artistName, parsedLines))
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {}

            // 2. If LRCLIB direct search didn't return synced lines, query AudD free findLyrics endpoint
            if (lrcCandidates.isEmpty()) {
                val findReq = Request.Builder()
                    .url("$AUDD_FIND_LYRICS_URL$encoded&api_token=$DEFAULT_FREE_AUDD_TOKEN")
                    .header("User-Agent", "AuraLyrics/1.0 (Android; Free Lyric Matcher)")
                    .get()
                    .build()
                try {
                    SharedHttpClient.executeCancellable(httpClient, findReq).use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.isNotBlank()) {
                            val root = JSONObject(body)
                            val resultArr = root.optJSONArray("result")
                            if (resultArr != null && resultArr.length() > 0) {
                                val first = resultArr.optJSONObject(0)
                                val title = first?.optString("title", "")?.trim().orEmpty()
                                val artist = first?.optString("artist", "")?.trim().orEmpty()
                                if (title.isNotBlank()) {
                                    val fetched = LrcLibClient.fetchLyrics(artist, title)
                                    if (fetched.isNotEmpty()) {
                                        lrcCandidates.add(Triple(title, artist, fetched))
                                    } else {
                                        return@withContext IdentifiedTrackResult(
                                            title = title,
                                            artist = artist,
                                            matchedLyric = cleanPhrase,
                                            secondaryLyric = secondaryPhrase,
                                            estimatedTimestampMs = 0L,
                                            confidence = 0.72f
                                        )
                                    }
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {}
            }

            // 3. Score each candidate's synced LRC lines against the heard phrase to find the exact timestamp
            var bestCandidate: IdentifiedTrackResult? = null
            var bestConfidence = 0f

            for ((title, artist, lines) in lrcCandidates) {
                val alignment = MusicMetadataAligner.alignPlaybackTimestampMs(
                    lines = lines,
                    matchedLyric = cleanPhrase,
                    secondaryLyric = secondaryPhrase,
                    aiEstimatedTimestampMs = -1L,
                    fallbackDurationMs = (lines.lastOrNull()?.timeMs ?: 180_000L) + 10_000L,
                    elapsedSinceClipMidpointMs = 0L
                )
                val matchedLineText = if (alignment.matchedLineIndex in lines.indices) {
                    lines[alignment.matchedLineIndex].text
                } else {
                    cleanPhrase
                }
                val candidateScore = if (alignment.matchedLineIndex >= 0) {
                    alignment.matchConfidence
                } else {
                    0.55f
                }
                if (candidateScore > bestConfidence) {
                    bestConfidence = candidateScore
                    bestCandidate = IdentifiedTrackResult(
                        title = title,
                        artist = artist,
                        matchedLyric = matchedLineText,
                        secondaryLyric = secondaryPhrase,
                        estimatedTimestampMs = alignment.estimatedOffsetMs,
                        confidence = candidateScore.coerceIn(0.60f, 0.96f)
                    )
                }
            }

            bestCandidate
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Parses AudD audio recognition JSON (`{"status":"success","result":{...}}`),
     * including `timecode` (`"MM:SS"` or `"HH:MM:SS"`) into `estimatedTimestampMs`.
     */
    internal fun parseAudDResponseJson(rawJson: String): IdentifiedTrackResult? {
        if (rawJson.isBlank()) return null
        return try {
            val root = JSONObject(rawJson.trim())
            val status = root.optString("status", "")
            if (!status.equals("success", ignoreCase = true)) return null
            val resultObj = root.optJSONObject("result") ?: return null

            val rawTitle = resultObj.optString("title", "").trim()
            val artist = resultObj.optString("artist", "").trim()
            if (rawTitle.isBlank()) return null

            val album = resultObj.optString("album", "").trim()
                .ifBlank {
                    resultObj.optJSONObject("apple_music")?.optString("albumName", "")?.trim().orEmpty()
                }
                .ifBlank {
                    resultObj.optJSONObject("deezer")?.optJSONObject("album")?.optString("title", "")?.trim().orEmpty()
                }

            val timecodeStr = resultObj.optString("timecode", "").trim()
            val parsedTimecodeMs = parseTimecodeToMs(timecodeStr)
            val versionTag = extractVersionTag(rawTitle)

            IdentifiedTrackResult(
                title = rawTitle,
                artist = artist,
                album = album,
                matchedLyric = "",
                secondaryLyric = "",
                versionModifier = versionTag,
                estimatedTimestampMs = parsedTimecodeMs,
                confidence = 0.92f
            )
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseTimecodeToMs(timecode: String): Long {
        val clean = timecode.trim()
        if (clean.isBlank()) return -1L
        val parts = clean.split(":").mapNotNull { it.trim().toDoubleOrNull() }
        return when (parts.size) {
            2 -> ((parts[0] * 60.0 + parts[1]) * 1000.0).toLong().coerceAtLeast(0L)
            3 -> ((parts[0] * 3600.0 + parts[1] * 60.0 + parts[2]) * 1000.0).toLong().coerceAtLeast(0L)
            else -> -1L
        }
    }

    private fun extractVersionTag(title: String): String {
        val lower = title.lowercase()
        val tags = listOf(
            "slowed", "sped up", "remix", "acoustic", "live",
            "unplugged", "radio edit", "extended", "nightcore", "lofi"
        )
        return tags.firstOrNull { lower.contains(it) }?.replaceFirstChar { it.uppercase() } ?: ""
    }

    private fun extractAudDErrorMessage(rawJson: String): String? {
        return try {
            val root = JSONObject(rawJson.trim())
            val err = root.optJSONObject("error") ?: return null
            val code = err.optInt("error_code", 0)
            val msg = err.optString("error_message", "").trim()
            if (code == 900 || code == 901 || msg.contains("limit", ignoreCase = true)) {
                "Free audio fingerprint quota reached; try singing or playing a clear vocal phrase near the mic."
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseIdentifiedTrackJson(rawText: String): IdentifiedTrackResult? {
        if (rawText.isBlank()) return null
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonStart = cleaned.indexOf('{')
        val jsonEnd = cleaned.lastIndexOf('}')
        if (jsonStart == -1 || jsonEnd <= jsonStart) return null
        val sub = cleaned.substring(jsonStart, jsonEnd + 1)

        // Support both AudD response payloads and structured track JSON payloads
        parseAudDResponseJson(sub)?.let { return it }

        return try {
            val obj = JSONObject(sub)
            val recognized = obj.optBoolean("recognized", true)
            val title = obj.optString("title", "").trim()
            val artist = obj.optString("artist", "").trim()
            val album = obj.optString("album", "").trim()
            val matchedLyric = obj.optString("matchedLyric", "").trim()
            val secondaryLyric = obj.optString("secondaryLyric", "").trim()
            val versionModifier = obj.optString("versionModifier", "").trim()
            val estimatedTimestampMs = obj.optLong("estimatedTimestampMs", -1L)
            val confidence = obj.optDouble("confidence", 0.8).toFloat().coerceIn(0f, 1f)
            if (recognized && title.isNotBlank() && confidence >= 0.35f) {
                IdentifiedTrackResult(
                    title = title,
                    artist = artist,
                    album = album,
                    matchedLyric = matchedLyric,
                    secondaryLyric = secondaryLyric,
                    versionModifier = versionModifier,
                    estimatedTimestampMs = estimatedTimestampMs,
                    confidence = confidence
                )
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Token-free relaxed public lyrics search fallback when an exact artist/title query
     * misses on the primary pass. Queries free LRCLIB candidate search without using AI tokens.
     */
    suspend fun fetchLyricsFromGemini(artist: String, title: String): List<TimedLine> = withContext(Dispatchers.IO) {
        val cleanTitle = LrcLibClient.sanitizeMetadataToken(title)
        val cleanArtist = LrcLibClient.sanitizeMetadataToken(artist)
        if (cleanTitle.isBlank() && cleanArtist.isBlank()) return@withContext emptyList()

        try {
            val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            val candidates = LrcLibClient.searchLyricsCandidates(query)
            val bestSynced = candidates.firstOrNull { it.isSynced && it.lyrics.isNotEmpty() }
                ?: candidates.firstOrNull { it.lyrics.isNotEmpty() }
            bestSynced?.lyrics ?: emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseStructuredTimedLyrics(rawJson: String): List<TimedLine> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val obj = JSONObject(rawJson.trim())
            val linesArray = obj.optJSONArray("lines") ?: return emptyList()
            val lines = ArrayList<TimedLine>(linesArray.length() + 1)
            for (i in 0 until linesArray.length()) {
                val item = linesArray.optJSONObject(i) ?: continue
                val timeMs = item.optLong("timeMs", -1L)
                val text = item.optString("text", "").trim()
                if (timeMs >= 0L && text.isNotEmpty()) {
                    lines.add(TimedLine(timeMs = timeMs, text = text))
                }
            }
            if (lines.isEmpty()) return emptyList()
            val sorted = lines.sortedBy { it.timeMs }.toMutableList()
            if (sorted.none { it.timeMs == 0L }) {
                sorted.add(0, TimedLine(0L, "[Music Playing]"))
            }
            List(sorted.size) { idx ->
                val curr = sorted[idx]
                val dur = if (idx < sorted.lastIndex) {
                    (sorted[idx + 1].timeMs - curr.timeMs).coerceIn(1000L, 12000L)
                } else {
                    4500L
                }
                curr.copy(durationMs = dur)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to parse structured timed lyrics JSON: ${e.message}")
            emptyList()
        }
    }
}
