package com.example.api

import android.util.Log
import com.example.BuildConfig
import com.example.data.TimedLine
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val MODEL_NAME = "gemini-2.5-flash"

    suspend fun fetchLyricsFromGemini(artist: String, title: String, apiKey: String): List<TimedLine> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (apiKey.trim().isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e("GeminiClient", "API Key is empty or placeholder!")
            return@withContext emptyList<TimedLine>()
        }

        val base = com.example.security.AesGcmEndpointVault.unseal(com.example.security.AesGcmEndpointVault.EndpointId.GEMINI_BASE)
        val requestUrl = "$base$MODEL_NAME:generateContent?key=$apiKey"
        val prompt = """
            You are an expert music lyrics coordinator. Find the lyrics for the song "$title" by artist "$artist".
            Generate synchronized timed lyrics. Output in the precise format:
            "timeMs|text"
            Where 'timeMs' is the millisecond timestamp from the start of the audio file.
            Include one lyric phrase per line. For example:
            0|In the quiet of the night
            4000|I can hear you call my name
            8500|Sparks are flying in the dark
            
            Do NOT write any introduction, blockquotes, markdown blocks (like ```), or conclusion text. Generate directly the lines. Include lyrics for the entire song (first verse, chorus, second verse, outro). Ensure timesteps flow logically up to the end of the song.
        """.trimIndent()

        val jsonRequest = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", prompt)
                        })
                    })
                })
            })
        }

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonRequest.toString().toRequestBody(mediaType)
        val request = Request.Builder()
            .url(requestUrl)
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e("GeminiClient", "Unsuccessful request: ${response.code} - ${response.message}")
                    return@withContext emptyList()
                }
                val bodyString = response.body?.string() ?: return@withContext emptyList()
                val jsonResponse = JSONObject(bodyString)
                val candidates = jsonResponse.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val candidate = candidates.getJSONObject(0)
                    val contentObj = candidate.optJSONObject("content")
                    if (contentObj != null) {
                        val parts = contentObj.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            val text = parts.getJSONObject(0).optString("text")
                            return@withContext parseTimedLyrics(text)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error fetching lyrics", e)
        }
        emptyList()
    }

    private fun parseTimedLyrics(rawText: String): List<TimedLine> {
        val lines = mutableListOf<TimedLine>()
        val rawLines = rawText.lines()
        for (rawLine in rawLines) {
            val line = rawLine.trim().removeSurrounding("`").trim()
            if (line.isEmpty()) continue
            val parts = line.split("|", limit = 2)
            if (parts.size == 2) {
                val timeMs = parts[0].trim().toLongOrNull()
                val text = parts[1].trim()
                if (timeMs != null && text.isNotEmpty()) {
                    lines.add(TimedLine(timeMs, text))
                }
            }
        }
        if (lines.isEmpty()) {
            return emptyList()
        }
        if (lines.none { it.timeMs == 0L }) {
            lines.add(0, TimedLine(0L, "[Music Playing]"))
        }
        return lines.sortedBy { it.timeMs }
    }
}
