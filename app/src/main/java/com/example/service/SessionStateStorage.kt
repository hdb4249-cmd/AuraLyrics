package com.example.service

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.data.TimedLine
import com.example.data.TimedWord
import com.example.data.UserSettingsEntity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class PersistedSessionSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtUrl: String,
    val durationMs: Long,
    val progressMs: Long,
    val lyricsOffsetMs: Long,
    val sourceAppName: String,
    val sourcePackageName: String,
    val useNativeScript: Boolean,
    val showMeaning: Boolean,
    val showTranslation: Boolean,
    val isWordByWordSync: Boolean,
    val demoIndex: Int,
    val lyrics: List<TimedLine>
)

/**
 * Lightweight, crash-proof SharedPreferences-backed persistence for:
 * 1. Active playback session & synchronized lyrics snapshot (survives OS background kills & recreation).
 * 2. Fast AOD settings cache so BroadcastReceivers and DreamService never call runBlocking on Main Thread.
 */
object SessionStateStorage {
    private const val TAG = "SessionStateStorage"
    private const val PREFS_SESSION = "aura_session_state"
    private const val KEY_SESSION_JSON = "session_snapshot_v1"
    private const val PREFS_AOD = "aura_aod_quick_prefs"
    const val MAX_OFFSET_MS = 15_000L

    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        Log.w(TAG, "Storage coroutine error: ${t.message}")
    }
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)

    private val storageLock = Any()

    @Volatile
    private var appContext: Context? = null

    private var activeSaveJob: Job? = null

    private var lastPeriodicSaveElapsedMs: Long = 0L

    private var latestGeneration: Long = 0L

    @Volatile
    private var restoreCompleted: Boolean = false

    fun initAndRestore(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        try {
            val snapshot = readSnapshot(ctx)
            if (snapshot != null && MediaStateHolder.currentTitle.value.isBlank() && snapshot.title.isNotBlank()) {
                MediaStateHolder.restorePersistedSession(snapshot)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to restore session snapshot: ${t.message}")
        } finally {
            synchronized(storageLock) {
                restoreCompleted = true
            }
        }
    }

    fun initAndRestoreAsync(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        ioScope.launch {
            initAndRestore(ctx)
        }
    }

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    internal fun resetRestoreGateForTest(completed: Boolean) {
        synchronized(storageLock) {
            restoreCompleted = completed
        }
    }

    /**
     * Schedules an asynchronous disk write of the current playback & lyrics state.
     * Throttles rapid progress updates unless [immediate] is true (track change, lyrics loaded, pause, trim).
     * Ignored until initial cold-start restore finishes so empty initial emissions never wipe a saved session.
     */
    fun scheduleSave(immediate: Boolean = false) {
        val ctx = appContext ?: return
        val now = SystemClock.elapsedRealtime()
        val gen: Long
        synchronized(storageLock) {
            if (!restoreCompleted) return
            if (!immediate && now - lastPeriodicSaveElapsedMs < 2500L) {
                return
            }
            lastPeriodicSaveElapsedMs = now
            latestGeneration++
            gen = latestGeneration
            activeSaveJob?.cancel()
            val snapshot = MediaStateHolder.captureSessionSnapshot()
            activeSaveJob = if (immediate) {
                ioScope.launch {
                    writeSnapshotIfLatest(ctx, snapshot, gen)
                }
            } else {
                ioScope.launch {
                    delay(350L)
                    val freshSnapshot = MediaStateHolder.captureSessionSnapshot()
                    writeSnapshotIfLatest(ctx, freshSnapshot, gen)
                }
            }
        }
    }

    /**
     * Non-blocking flush safe to call from Main Thread lifecycle hooks (`onStop`, `onTrimMemory`).
     */
    fun flushSnapshotAsync() {
        val ctx = appContext ?: return
        try {
            synchronized(storageLock) {
                if (!restoreCompleted) return
                activeSaveJob?.cancel()
                latestGeneration++
                val gen = latestGeneration
                val snapshot = MediaStateHolder.captureSessionSnapshot()
                activeSaveJob = ioScope.launch {
                    writeSnapshotIfLatest(ctx, snapshot, gen, synchronous = false)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "flushSnapshotAsync error: ${t.message}")
        }
    }

    /**
     * Synchronous flush reserved for fatal crash hooks where the process is about to terminate.
     */
    fun flushSnapshot() {
        val ctx = appContext ?: return
        try {
            val gen: Long
            val snapshot: PersistedSessionSnapshot
            synchronized(storageLock) {
                if (!restoreCompleted) return
                activeSaveJob?.cancel()
                activeSaveJob = null
                latestGeneration++
                gen = latestGeneration
                snapshot = MediaStateHolder.captureSessionSnapshot()
            }
            writeSnapshotIfLatest(ctx, snapshot, gen, synchronous = true)
        } catch (t: Throwable) {
            Log.w(TAG, "flushSnapshot error: ${t.message}")
        }
    }

    fun flushSnapshotForTest(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val gen: Long
        synchronized(storageLock) {
            restoreCompleted = true
            activeSaveJob?.cancel()
            activeSaveJob = null
            latestGeneration++
            gen = latestGeneration
        }
        writeSnapshotIfLatest(ctx, MediaStateHolder.captureSessionSnapshot(), gen, synchronous = true)
    }

    private fun purgeCorruptSnapshotKey(prefs: android.content.SharedPreferences) {
        try {
            prefs.edit().remove(KEY_SESSION_JSON).apply()
        } catch (_: Throwable) {}
    }

    private fun sanitizeHttpArtUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            ""
        }
    }

    fun readSnapshot(context: Context): PersistedSessionSnapshot? {
        return synchronized(storageLock) {
            val prefs = try {
                context.applicationContext.getSharedPreferences(PREFS_SESSION, Context.MODE_PRIVATE)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to open session prefs: ${t.message}")
                return@synchronized null
            }
            try {
                val raw = try {
                    prefs.getString(KEY_SESSION_JSON, null)
                } catch (_: ClassCastException) {
                    purgeCorruptSnapshotKey(prefs)
                    return@synchronized null
                } ?: return@synchronized null

                if (raw.isBlank()) {
                    purgeCorruptSnapshotKey(prefs)
                    return@synchronized null
                }
                val root = JSONObject(raw)
                val title = root.optString("title", "").trim()
                val artist = root.optString("artist", "").trim()
                if (title.isBlank() && !root.has("useNativeScript")) {
                    purgeCorruptSnapshotKey(prefs)
                    return@synchronized null
                }

                val lyricsArr = root.optJSONArray("lyrics") ?: JSONArray()
                val parsedLyrics = ArrayList<TimedLine>(lyricsArr.length().coerceAtMost(500))
                val lineLimit = lyricsArr.length().coerceAtMost(500)
                for (i in 0 until lineLimit) {
                    val obj = lyricsArr.optJSONObject(i) ?: continue
                    val timeMs = obj.optLong("timeMs", -1L)
                    val text = obj.optString("text", "")
                    if (timeMs < 0L || text.isBlank()) continue
                    val wordsArr = obj.optJSONArray("words")
                    val parsedWords = if (wordsArr != null && wordsArr.length() > 0) {
                        val wLimit = wordsArr.length().coerceAtMost(128)
                        val list = ArrayList<TimedWord>(wLimit)
                        for (j in 0 until wLimit) {
                            val wObj = wordsArr.optJSONObject(j) ?: continue
                            val wordText = wObj.optString("w", "")
                            if (wordText.isEmpty()) continue
                            val startMs = wObj.optLong("s", timeMs).coerceAtLeast(0L)
                            val endMs = wObj.optLong("e", startMs).coerceAtLeast(startMs)
                            list.add(TimedWord(word = wordText, startMs = startMs, endMs = endMs))
                        }
                        list
                    } else {
                        emptyList()
                    }
                    parsedLyrics.add(
                        TimedLine(
                            timeMs = timeMs,
                            text = text,
                            translation = obj.optString("translation", ""),
                            romanization = obj.optString("romanization", ""),
                            durationMs = obj.optLong("durationMs", 0L).coerceIn(0L, 600_000L),
                            meaning = obj.optString("meaning", ""),
                            nativeText = obj.optString("nativeText", text).ifBlank { text },
                            words = parsedWords
                        )
                    )
                }

                val safeDuration = root.optLong("durationMs", 0L).coerceIn(0L, 86_400_000L)
                val rawProgress = root.optLong("progressMs", 0L).coerceAtLeast(0L)
                val safeProgress = if (safeDuration > 0L) rawProgress.coerceAtMost(safeDuration) else rawProgress

                PersistedSessionSnapshot(
                    title = title,
                    artist = artist,
                    album = root.optString("album", "").trim(),
                    albumArtUrl = sanitizeHttpArtUrl(root.optString("albumArtUrl", "")),
                    durationMs = safeDuration,
                    progressMs = safeProgress,
                    lyricsOffsetMs = root.optLong("lyricsOffsetMs", 0L).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS),
                    sourceAppName = root.optString("sourceAppName", ""),
                    sourcePackageName = root.optString("sourcePackageName", ""),
                    useNativeScript = root.optBoolean("useNativeScript", true),
                    showMeaning = root.optBoolean("showMeaning", false),
                    showTranslation = root.optBoolean("showTranslation", false),
                    isWordByWordSync = root.optBoolean("isWordByWordSync", true),
                    demoIndex = root.optInt("demoIndex", 0).coerceAtLeast(0),
                    lyrics = com.example.data.LyricsCodec.sanitizeLines(parsedLyrics)
                )
            } catch (t: Throwable) {
                Log.w(TAG, "readSnapshot decode error; purging corrupted snapshot: ${t.message}")
                purgeCorruptSnapshotKey(prefs)
                null
            }
        }
    }

    private fun writeSnapshotIfLatest(
        context: Context,
        snapshot: PersistedSessionSnapshot,
        generation: Long,
        synchronous: Boolean = false
    ) {
        synchronized(storageLock) {
            if (generation < latestGeneration) return
            writeSnapshot(context, snapshot, synchronous)
        }
    }

    private fun writeSnapshot(
        context: Context,
        snapshot: PersistedSessionSnapshot,
        synchronous: Boolean = false
    ) {
        try {
            val safeLines = com.example.data.LyricsCodec.sanitizeLines(snapshot.lyrics)
            val root = JSONObject().apply {
                put("title", snapshot.title)
                put("artist", snapshot.artist)
                put("album", snapshot.album)
                put("albumArtUrl", sanitizeHttpArtUrl(snapshot.albumArtUrl))
                put("durationMs", snapshot.durationMs.coerceIn(0L, 86_400_000L))
                put("progressMs", snapshot.progressMs.coerceAtLeast(0L))
                put("lyricsOffsetMs", snapshot.lyricsOffsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS))
                put("sourceAppName", snapshot.sourceAppName)
                put("sourcePackageName", snapshot.sourcePackageName)
                put("useNativeScript", snapshot.useNativeScript)
                put("showMeaning", snapshot.showMeaning)
                put("showTranslation", snapshot.showTranslation)
                put("isWordByWordSync", snapshot.isWordByWordSync)
                put("demoIndex", snapshot.demoIndex.coerceAtLeast(0))
                put("savedAtMs", System.currentTimeMillis())

                val lyricsArr = JSONArray()
                // Cap serialized lines defensively to avoid SharedPreferences bloat
                val maxLines = safeLines.size.coerceAtMost(500)
                for (i in 0 until maxLines) {
                    val line = safeLines[i]
                    val lineObj = JSONObject().apply {
                        put("timeMs", line.timeMs)
                        put("text", line.text)
                        if (line.translation.isNotEmpty()) put("translation", line.translation)
                        if (line.romanization.isNotEmpty()) put("romanization", line.romanization)
                        if (line.durationMs > 0L) put("durationMs", line.durationMs)
                        if (line.meaning.isNotEmpty()) put("meaning", line.meaning)
                        if (line.nativeText != line.text) put("nativeText", line.nativeText)
                        if (line.words.isNotEmpty()) {
                            val wordsArr = JSONArray()
                            for (w in line.words) {
                                wordsArr.put(
                                    JSONObject().apply {
                                        put("w", w.word)
                                        put("s", w.startMs)
                                        put("e", w.endMs)
                                    }
                                )
                            }
                            put("words", wordsArr)
                        }
                    }
                    lyricsArr.put(lineObj)
                }
                put("lyrics", lyricsArr)
            }
            val editor = context.applicationContext
                .getSharedPreferences(PREFS_SESSION, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SESSION_JSON, root.toString())
            if (synchronous) {
                editor.commit()
            } else {
                editor.apply()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "writeSnapshot error: ${t.message}")
        }
    }

    fun clearSession(context: Context) {
        synchronized(storageLock) {
            activeSaveJob?.cancel()
            activeSaveJob = null
            latestGeneration++
            try {
                context.applicationContext.getSharedPreferences(PREFS_SESSION, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_SESSION_JSON)
                    .commit()
            } catch (_: Throwable) {}
        }
    }

    /**
     * Caches AOD & display policy flags so BroadcastReceivers / DreamService can read them
     * without calling Room runBlocking on Main Thread.
     */
    fun saveAodQuickSettings(context: Context, settings: UserSettingsEntity) {
        try {
            val clean = settings.sanitized()
            context.applicationContext.getSharedPreferences(PREFS_AOD, Context.MODE_PRIVATE)
                .edit()
                .putString("selectedTheme", clean.selectedTheme)
                .putBoolean("isDynamicTheme", clean.isDynamicTheme)
                .putString("selectedFont", clean.selectedFont)
                .putString("aodStyle", clean.aodStyle)
                .putFloat("lyricsFontSize", clean.lyricsFontSize)
                .putString("lyricsFontWeight", clean.lyricsFontWeight)
                .putString("lyricsDisplayStyle", clean.lyricsDisplayStyle)
                .putString("displayStyle", clean.displayStyle)
                .putString("aodLyricsAlignment", clean.aodLyricsAlignment)
                .putString("aodLyricsLineMode", clean.aodLyricsLineMode)
                .putString("aodBackgroundEffect", clean.aodBackgroundEffect)
                .putBoolean("aodEffectsEnabled", clean.aodEffectsEnabled)
                .putBoolean("aodOledPowerSaver", clean.aodOledPowerSaver)
                .putString("screenSaver", clean.screenSaver)
                .putString("aodBrightnessMode", clean.aodBrightnessMode)
                .putFloat("aodManualBrightness", clean.aodManualBrightness)
                .putBoolean("aodRespectBatterySaver", clean.aodRespectBatterySaver)
                .putBoolean("aodRespectSystemAod", clean.aodRespectSystemAod)
                .putBoolean("aodForceWhenNoSystemAod", clean.aodForceWhenNoSystemAod)
                .putBoolean("isAllCapsLyrics", clean.isAllCapsLyrics)
                .putBoolean("showTranslationInAod", clean.showTranslationInAod)
                .putBoolean("showMeaningInAod", clean.showMeaningInAod)
                .apply()
        } catch (_: Throwable) {}
    }

    fun loadAodQuickSettings(context: Context): UserSettingsEntity {
        val defaults = UserSettingsEntity()
        val prefs = try {
            context.applicationContext.getSharedPreferences(PREFS_AOD, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            return defaults
        }

        val corruptKeys = ArrayList<String>()

        fun safeString(key: String, fallback: String): String {
            return try {
                prefs.getString(key, fallback)?.ifBlank { fallback } ?: fallback
            } catch (_: ClassCastException) {
                corruptKeys.add(key)
                fallback
            }
        }

        fun safeBoolean(key: String, fallback: Boolean): Boolean {
            return try {
                prefs.getBoolean(key, fallback)
            } catch (_: ClassCastException) {
                corruptKeys.add(key)
                fallback
            }
        }

        fun safeFloat(key: String, fallback: Float): Float {
            return try {
                val v = prefs.getFloat(key, fallback)
                if (v.isFinite()) v else {
                    corruptKeys.add(key)
                    fallback
                }
            } catch (_: ClassCastException) {
                corruptKeys.add(key)
                fallback
            }
        }

        val loaded = try {
            defaults.copy(
                selectedTheme = safeString("selectedTheme", defaults.selectedTheme),
                isDynamicTheme = safeBoolean("isDynamicTheme", defaults.isDynamicTheme),
                selectedFont = safeString("selectedFont", defaults.selectedFont),
                aodStyle = safeString("aodStyle", defaults.aodStyle),
                lyricsFontSize = safeFloat("lyricsFontSize", defaults.lyricsFontSize),
                lyricsFontWeight = safeString("lyricsFontWeight", defaults.lyricsFontWeight),
                lyricsDisplayStyle = safeString("lyricsDisplayStyle", defaults.lyricsDisplayStyle),
                displayStyle = safeString("displayStyle", defaults.displayStyle),
                aodLyricsAlignment = safeString("aodLyricsAlignment", defaults.aodLyricsAlignment),
                aodLyricsLineMode = safeString("aodLyricsLineMode", defaults.aodLyricsLineMode),
                aodBackgroundEffect = safeString("aodBackgroundEffect", defaults.aodBackgroundEffect),
                aodEffectsEnabled = safeBoolean("aodEffectsEnabled", defaults.aodEffectsEnabled),
                aodOledPowerSaver = safeBoolean("aodOledPowerSaver", defaults.aodOledPowerSaver),
                screenSaver = safeString("screenSaver", defaults.screenSaver),
                aodBrightnessMode = safeString("aodBrightnessMode", defaults.aodBrightnessMode),
                aodManualBrightness = safeFloat("aodManualBrightness", defaults.aodManualBrightness),
                aodRespectBatterySaver = safeBoolean("aodRespectBatterySaver", defaults.aodRespectBatterySaver),
                aodRespectSystemAod = safeBoolean("aodRespectSystemAod", defaults.aodRespectSystemAod),
                aodForceWhenNoSystemAod = safeBoolean("aodForceWhenNoSystemAod", defaults.aodForceWhenNoSystemAod),
                isAllCapsLyrics = safeBoolean("isAllCapsLyrics", defaults.isAllCapsLyrics),
                showTranslationInAod = safeBoolean("showTranslationInAod", defaults.showTranslationInAod),
                showMeaningInAod = safeBoolean("showMeaningInAod", defaults.showMeaningInAod)
            ).sanitized()
        } catch (_: Throwable) {
            try {
                prefs.edit().clear().apply()
            } catch (_: Throwable) {}
            return defaults
        }

        if (corruptKeys.isNotEmpty()) {
            try {
                val editor = prefs.edit()
                corruptKeys.forEach { editor.remove(it) }
                editor.apply()
            } catch (_: Throwable) {}
        }

        return loaded
    }
}
