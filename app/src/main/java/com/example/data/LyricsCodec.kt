package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Corruption-resistant, backward-compatible serializer/deserializer for [TimedLine] lists
 * stored in Room (`cached_lyrics`, `favorite_songs`).
 *
 * Uses structured JSON (`{"v":1,"lines":[...]}`) so literal `|` pipes, newlines, quotes,
 * Unicode scripts, and word-level timing (`words`) round-trip losslessly without delimiter
 * corruption, while remaining 100% readable for legacy pipe-delimited rows already on disk.
 */
object LyricsCodec {
    private const val CURRENT_VERSION = 1
    private const val MAX_LINES = 2000
    private const val MAX_WORDS_PER_LINE = 128

    fun serialize(lines: List<TimedLine>): String {
        if (lines.isEmpty()) return ""
        val sanitized = sanitizeLines(lines)
        if (sanitized.isEmpty()) return ""
        val root = JSONObject().apply {
            put("v", CURRENT_VERSION)
            val arr = JSONArray()
            val limit = sanitized.size.coerceAtMost(MAX_LINES)
            for (i in 0 until limit) {
                val line = sanitized[i]
                val obj = JSONObject().apply {
                    put("t", line.timeMs)
                    put("x", line.text)
                    if (line.translation.isNotEmpty()) put("tr", line.translation)
                    if (line.romanization.isNotEmpty()) put("ro", line.romanization)
                    if (line.durationMs > 0L) put("d", line.durationMs)
                    if (line.meaning.isNotEmpty()) put("m", line.meaning)
                    if (line.nativeText.isNotEmpty() && line.nativeText != line.text) {
                        put("nt", line.nativeText)
                    }
                    if (line.words.isNotEmpty()) {
                        val wordsArr = JSONArray()
                        val wordLimit = line.words.size.coerceAtMost(MAX_WORDS_PER_LINE)
                        for (wIdx in 0 until wordLimit) {
                            val w = line.words[wIdx]
                            if (w.word.isNotEmpty()) {
                                wordsArr.put(
                                    JSONObject().apply {
                                        put("w", w.word)
                                        put("s", w.startMs.coerceAtLeast(0L))
                                        put("e", w.endMs.coerceAtLeast(w.startMs.coerceAtLeast(0L)))
                                    }
                                )
                            }
                        }
                        if (wordsArr.length() > 0) {
                            put("w", wordsArr)
                        }
                    }
                }
                arr.put(obj)
            }
            put("lines", arr)
        }
        return root.toString()
    }

    /**
     * Decodes a persisted lyrics payload (JSON v1 or legacy pipe-delimited text).
     * Returns an empty list if the payload is corrupted or contains no valid lines,
     * allowing callers to self-heal by evicting the corrupted cache entry.
     */
    fun deserialize(raw: String?): List<TimedLine> {
        if (raw.isNullOrBlank()) return emptyList()
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{")) {
            decodeJsonPayload(trimmed)
        } else {
            decodeLegacyPipePayload(trimmed)
        }
    }

    private fun decodeJsonPayload(jsonText: String): List<TimedLine> {
        return try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("lines") ?: return emptyList()
            val out = ArrayList<TimedLine>(arr.length().coerceAtMost(MAX_LINES))
            val limit = arr.length().coerceAtMost(MAX_LINES)
            for (i in 0 until limit) {
                val obj = arr.optJSONObject(i) ?: continue
                val timeMs = obj.optLong("t", -1L)
                val text = obj.optString("x", "").trim()
                if (timeMs < 0L || text.isEmpty()) continue
                val translation = obj.optString("tr", "")
                val romanization = obj.optString("ro", "")
                val durationMs = obj.optLong("d", 0L).coerceIn(0L, 600_000L)
                val meaning = obj.optString("m", "")
                val nativeText = obj.optString("nt", "").ifBlank { text }

                val wordsArr = obj.optJSONArray("w")
                val words = if (wordsArr != null && wordsArr.length() > 0) {
                    val wordLimit = wordsArr.length().coerceAtMost(MAX_WORDS_PER_LINE)
                    val wList = ArrayList<TimedWord>(wordLimit)
                    for (j in 0 until wordLimit) {
                        val wObj = wordsArr.optJSONObject(j) ?: continue
                        val wordText = wObj.optString("w", "")
                        if (wordText.isEmpty()) continue
                        val startMs = wObj.optLong("s", timeMs).coerceAtLeast(0L)
                        val endMs = wObj.optLong("e", startMs).coerceAtLeast(startMs)
                        wList.add(TimedWord(word = wordText, startMs = startMs, endMs = endMs))
                    }
                    wList
                } else {
                    emptyList()
                }

                out.add(
                    TimedLine(
                        timeMs = timeMs,
                        text = text,
                        translation = translation,
                        romanization = romanization,
                        durationMs = durationMs,
                        meaning = meaning,
                        nativeText = nativeText,
                        words = words
                    )
                )
            }
            sanitizeLines(out)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun decodeLegacyPipePayload(raw: String): List<TimedLine> {
        return try {
            val list = ArrayList<TimedLine>()
            for (line in raw.lineSequence()) {
                if (line.isBlank()) continue
                val parts = line.split("|")
                if (parts.size < 2) continue
                val timeMs = parts[0].trim().toLongOrNull() ?: continue
                if (timeMs < 0L) continue
                val text = parts[1].trim()
                if (text.isEmpty()) continue
                val translation = parts.getOrNull(2).orEmpty()
                val romanization = parts.getOrNull(3).orEmpty()
                val durationMs = parts.getOrNull(4)?.trim()?.toLongOrNull()?.coerceIn(0L, 600_000L) ?: 0L
                val meaning = parts.getOrNull(5).orEmpty()
                val nativeText = parts.getOrNull(6)?.ifBlank { text } ?: text
                list.add(
                    TimedLine(
                        timeMs = timeMs,
                        text = text,
                        translation = translation,
                        romanization = romanization,
                        durationMs = durationMs,
                        meaning = meaning,
                        nativeText = nativeText
                    )
                )
            }
            sanitizeLines(list)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun sanitizeLines(lines: List<TimedLine>): List<TimedLine> {
        if (lines.isEmpty()) return emptyList()
        return lines
            .asSequence()
            .filter { it.text.isNotBlank() && it.timeMs >= 0L }
            .map { line ->
                val safeTime = line.timeMs.coerceAtLeast(0L)
                val safeDuration = line.durationMs.coerceIn(0L, 600_000L)
                val safeNative = line.nativeText.ifBlank { line.text }
                val safeWords = if (line.words.isEmpty()) {
                    emptyList()
                } else {
                    line.words
                        .filter { it.word.isNotEmpty() }
                        .map { w ->
                            val s = w.startMs.coerceAtLeast(0L)
                            val e = w.endMs.coerceAtLeast(s)
                            if (s == w.startMs && e == w.endMs) w else w.copy(startMs = s, endMs = e)
                        }
                        .sortedBy { it.startMs }
                }
                line.copy(
                    timeMs = safeTime,
                    durationMs = safeDuration,
                    nativeText = safeNative,
                    words = safeWords
                )
            }
            .sortedBy { it.timeMs }
            .take(MAX_LINES)
            .toList()
    }
}
