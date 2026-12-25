package com.example.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Core Audio Capture Foreground Service
 *
 * Uses the device microphone via AudioRecord to capture ambient audio,
 * calculate real-time waveform dynamics, normalize gain, and identify songs
 * via free AudD audio fingerprinting + on-device SpeechRecognizer lyric matching
 * + multi-API metadata & timestamp alignment (iTunes, Deezer, MusicBrainz, LRCLIB).
 */
class AudioCaptureService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        android.util.Log.w("AudioCaptureService", "Audio capture coroutine error: ${t.message}")
    }
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    private val recordLock = Any()
    private val readLock = Any()
    @Volatile
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    companion object {
        const val ACTION_START_CAPTURE = "com.example.service.action.START_AUDIO_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.example.service.action.STOP_AUDIO_CAPTURE"

        const val CHANNEL_ID = "audio_capture_channel"
        const val NOTIFICATION_ID = 2049

        private val _isCapturing = MutableStateFlow(false)
        val isCapturing = _isCapturing.asStateFlow()

        private val _liveWaveform = MutableStateFlow<List<Float>>(emptyList())
        val liveWaveform = _liveWaveform.asStateFlow()

        private val _activeMatch = MutableStateFlow<AudioFingerprintModule.MatchResult?>(null)
        val activeMatch = _activeMatch.asStateFlow()

        private val _captureStatusText = MutableStateFlow("Idle")
        val captureStatusText = _captureStatusText.asStateFlow()

        private val _terminalError = MutableStateFlow<String?>(null)
        val terminalError = _terminalError.asStateFlow()

        const val WAV_DOWNSAMPLE_DIVISOR = 3
        const val WAV_SAMPLE_RATE_HZ = AudioFingerprintModule.SAMPLE_RATE / WAV_DOWNSAMPLE_DIVISOR // 14700 Hz
        const val MAX_CAPTURE_DURATION_MS = 5400L

        fun computePcmRms(pcmBuffer: ShortArray, readCount: Int): Float {
            if (readCount <= 0 || pcmBuffer.isEmpty()) return 0f
            val limit = readCount.coerceAtMost(pcmBuffer.size)
            var sum = 0.0
            for (i in 0 until limit) {
                val sample = pcmBuffer[i].toDouble()
                sum += sample * sample
            }
            return (sqrt(sum / limit) / 32768.0).toFloat().coerceIn(0f, 1f)
        }

        internal fun normalizePcmGain(pcm: ShortArray): ShortArray {
            if (pcm.isEmpty()) return pcm
            var maxAbs = 0
            for (sample in pcm) {
                val a = abs(sample.toInt())
                if (a > maxAbs) maxAbs = a
            }
            if (maxAbs == 0) return pcm.copyOf()
            val targetPeak = Short.MAX_VALUE * 0.80f
            val gain = (targetPeak / maxAbs.toFloat()).coerceIn(1.0f, 10.0f)
            if (gain <= 1.05f) return pcm.copyOf()
            return ShortArray(pcm.size) { idx ->
                (pcm[idx] * gain).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }

        fun buildPcmWavBytes(pcmSamples: ShortArray, sampleRateHz: Int = WAV_SAMPLE_RATE_HZ): ByteArray {
            val numChannels = 1
            val bitsPerSample = 16
            val dataByteSize = pcmSamples.size * 2
            val totalChunkSize = 36 + dataByteSize
            val byteRate = sampleRateHz * numChannels * (bitsPerSample / 8)
            val blockAlign = numChannels * (bitsPerSample / 8)

            val out = ByteArray(44 + dataByteSize)
            // RIFF header
            out[0] = 'R'.code.toByte(); out[1] = 'I'.code.toByte(); out[2] = 'F'.code.toByte(); out[3] = 'F'.code.toByte()
            writeIntLE(out, 4, totalChunkSize)
            out[8] = 'W'.code.toByte(); out[9] = 'A'.code.toByte(); out[10] = 'V'.code.toByte(); out[11] = 'E'.code.toByte()
            // fmt subchunk
            out[12] = 'f'.code.toByte(); out[13] = 'm'.code.toByte(); out[14] = 't'.code.toByte(); out[15] = ' '.code.toByte()
            writeIntLE(out, 16, 16) // PCM subchunk size
            writeShortLE(out, 20, 1) // AudioFormat = 1 (PCM)
            writeShortLE(out, 22, numChannels)
            writeIntLE(out, 24, sampleRateHz)
            writeIntLE(out, 28, byteRate)
            writeShortLE(out, 32, blockAlign)
            writeShortLE(out, 34, bitsPerSample)
            // data subchunk
            out[36] = 'd'.code.toByte(); out[37] = 'a'.code.toByte(); out[38] = 't'.code.toByte(); out[39] = 'a'.code.toByte()
            writeIntLE(out, 40, dataByteSize)
            var idx = 44
            for (s in pcmSamples) {
                val v = s.toInt()
                out[idx++] = (v and 0xFF).toByte()
                out[idx++] = ((v ushr 8) and 0xFF).toByte()
            }
            return out
        }

        private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
            buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
            buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
        }

        private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        private val fallbackExceptionHandler = CoroutineExceptionHandler { _, t ->
            android.util.Log.w("AudioCaptureService", "Fallback capture error: ${t.message}")
        }
        private val fallbackScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + fallbackExceptionHandler)
        private var fallbackJob: Job? = null

        fun startCapture(context: Context) {
            val appCtx = context.applicationContext
            _terminalError.value = null
            _activeMatch.value = null
            // First refresh active notification / MediaSession sessions in case same-device music is already playing
            MediaNotificationListener.ensureConnectedAndRefresh(appCtx)

            // Android 14+ throws SecurityException / ForegroundServiceDidNotStartInTimeException
            // if a foregroundServiceType="microphone" service starts without RECORD_AUDIO granted.
            val hasMicPermission = ContextCompat.checkSelfPermission(
                appCtx,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!hasMicPermission) {
                runInProcessCaptureFallback(appCtx)
                return
            }

            val intent = Intent(appCtx, AudioCaptureService::class.java).apply {
                action = ACTION_START_CAPTURE
            }

            var startedService = false
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(appCtx, intent)
                } else {
                    appCtx.startService(intent)
                }
                startedService = true
            } catch (_: Exception) {
                try {
                    appCtx.startService(intent)
                    startedService = true
                } catch (_: Exception) {
                    startedService = false
                }
            }

            if (!startedService) {
                runInProcessCaptureFallback(appCtx)
            }
        }

        private fun runInProcessCaptureFallback(context: Context) {
            if (_isCapturing.value) return
            _isCapturing.value = true
            _terminalError.value = null
            _captureStatusText.value = "Checking active device playback..."
            _activeMatch.value = null

            fallbackJob?.cancel()
            lateinit var currentJob: Job
            currentJob = fallbackScope.launch {
                try {
                    val catalog = AudioRecognitionEngine.DEFAULT_CATALOG
                    val startTime = SystemClock.elapsedRealtime()
                    val initialTitle = MediaStateHolder.currentTitle.value.trim()
                    var matchedAny = false

                    while (isActive && _isCapturing.value && (SystemClock.elapsedRealtime() - startTime) < 2200L) {
                        val elapsed = SystemClock.elapsedRealtime() - startTime
                        val pulse = (0.12f + 0.08f * kotlin.math.sin(elapsed / 180.0).toFloat()).coerceIn(0.06f, 0.25f)
                        _liveWaveform.value = List(16) { idx ->
                            (pulse + if (idx % 3 == 0) 0.04f else 0f).coerceIn(0.05f, 0.35f)
                        }

                        val hasActiveDeviceSession = MediaStateHolder.isListenerConnected.value &&
                            MediaStateHolder.activeSessionCount.value > 0 &&
                            MediaStateHolder.onPlayPauseAction != null &&
                            !MediaStateHolder.isExternalStandaloneMode()

                        if (elapsed > 700L && hasActiveDeviceSession) {
                            val liveTitleNow = MediaStateHolder.currentTitle.value.trim()
                            val livePlayingNow = MediaStateHolder.isPlaying.value
                            val shouldAdoptSession = liveTitleNow.isNotBlank() &&
                                (liveTitleNow != initialTitle || (initialTitle.isBlank() && livePlayingNow))
                            if (shouldAdoptSession) {
                                val matchedCat = catalog.firstOrNull { it.title.equals(liveTitleNow, ignoreCase = true) }
                                if (matchedCat != null) {
                                    val currentOffset = MediaStateHolder.playbackProgress.value.coerceAtLeast(0L)
                                    val match = AudioFingerprintModule.MatchResult(
                                        song = matchedCat,
                                        confidence = 0.96f,
                                        estimatedOffsetMs = currentOffset,
                                        matchedHashCount = 24
                                    )
                                    _activeMatch.value = match
                                    _captureStatusText.value = "Identified: ${matchedCat.title}"
                                    applyMatchedSongStatic(matchedCat, currentOffset, preserveDeviceTransport = true)
                                    matchedAny = true
                                    break
                                } else {
                                    val recognized = resolveRealSameDeviceSong(
                                        title = liveTitleNow,
                                        artist = MediaStateHolder.currentArtist.value,
                                        album = MediaStateHolder.currentAlbum.value,
                                        durationMs = MediaStateHolder.duration.value,
                                        coverUrl = MediaStateHolder.albumArtUrl.value
                                    )
                                    val currentOffset = MediaStateHolder.playbackProgress.value.coerceAtLeast(0L)
                                    _activeMatch.value = AudioFingerprintModule.MatchResult(
                                        song = recognized,
                                        confidence = 0.95f,
                                        estimatedOffsetMs = currentOffset,
                                        matchedHashCount = 20
                                    )
                                    _captureStatusText.value = "Identified: ${recognized.title}"
                                    applyMatchedSongStatic(recognized, currentOffset, preserveDeviceTransport = true)
                                    matchedAny = true
                                    break
                                }
                            }
                        }
                        delay(80)
                    }

                    if (!matchedAny && isActive) {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            android.Manifest.permission.RECORD_AUDIO
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        val errMsg = if (!hasMic) {
                            "Microphone permission required to listen for nearby songs."
                        } else {
                            "Unable to start microphone capture in the background. Try again or use Re-Search Lyrics."
                        }
                        _terminalError.value = errMsg
                        _captureStatusText.value = errMsg
                    }
                } finally {
                    if (fallbackJob === coroutineContext[Job]) {
                        fallbackJob = null
                        _isCapturing.value = false
                    }
                }
            }
            fallbackJob = currentJob
        }

        private suspend fun resolveRealSameDeviceSong(
            title: String,
            artist: String,
            album: String,
            durationMs: Long,
            coverUrl: String
        ): RecognizedSong {
            val cleanArtist = com.example.api.LrcLibClient.sanitizeMetadataToken(artist)
            val existingLines = MediaStateHolder.lyrics.value
            val metaResult = if (existingLines.isEmpty() || cleanArtist.isBlank()) {
                try {
                    com.example.api.LrcLibClient.fetchLyricsWithMetadata(
                        artist = cleanArtist,
                        title = title,
                        durationSecs = (durationMs / 1000L).takeIf { it > 0L }
                    )
                } catch (_: Throwable) {
                    null
                }
            } else null

            val resolvedLines = when {
                existingLines.isNotEmpty() -> existingLines.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
                metaResult != null && metaResult.lyrics.isNotEmpty() -> metaResult.lyrics.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
                else -> emptyList()
            }
            val resolvedDuration = maxOf(
                durationMs,
                (metaResult?.durationSecs ?: 0L) * 1000L,
                resolvedLines.lastOrNull()?.let { it.timeMs + it.durationMs + 8000L } ?: 0L,
                180000L
            )
            return RecognizedSong(
                title = metaResult?.title?.ifBlank { title } ?: title,
                artist = cleanArtist.ifBlank { metaResult?.artist ?: "" },
                album = album.ifBlank { metaResult?.album ?: "" },
                coverUrl = coverUrl.ifBlank { metaResult?.albumArtUrl ?: "" },
                durationMs = resolvedDuration,
                offsetMs = MediaStateHolder.playbackProgress.value.coerceAtLeast(0L),
                bpm = 110,
                genreOrMood = "Active Playback",
                multiScriptLyrics = resolvedLines
            )
        }

        fun applyMatchedSongStatic(
            song: RecognizedSong,
            offsetMs: Long,
            preserveDeviceTransport: Boolean = false
        ) {
            val existingSourceApp = MediaStateHolder.sourceAppName.value
            val existingSourcePkg = MediaStateHolder.sourcePackageName.value
            val keepDeviceSource = preserveDeviceTransport &&
                existingSourceApp.isNotBlank() &&
                !MediaStateHolder.isExternalStandaloneMode()

            MediaStateHolder.updateFromNotification(
                title = song.title,
                artist = song.artist,
                album = song.album,
                position = offsetMs.coerceAtLeast(0L),
                isPlaying = true,
                receivedDuration = song.durationMs,
                artUrl = song.coverUrl,
                sourceApp = if (keepDeviceSource) existingSourceApp else "Song Identifier",
                sourcePackage = if (keepDeviceSource) existingSourcePkg else "com.example.ambient"
            )
            if (song.multiScriptLyrics.isNotEmpty()) {
                MediaStateHolder.setLyricsList(
                    song.multiScriptLyrics.map { it.toTimedLine(MediaStateHolder.useNativeScript.value) }
                )
            }
            if (!preserveDeviceTransport) {
                MediaStateHolder.triggerSeekTo(offsetMs.coerceAtLeast(0L))
            }
            MediaStateHolder.setPlaying(true)
        }

        fun clearActiveMatch() {
            _activeMatch.value = null
        }

        fun stopCapture(context: Context) {
            fallbackJob?.cancel()
            fallbackJob = null
            _terminalError.value = null
            _activeMatch.value = null
            _isCapturing.value = false
            _captureStatusText.value = "Idle"
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_STOP_CAPTURE
            }
            try {
                context.stopService(intent)
            } catch (_: Exception) {}
        }

        internal fun estimateLyricOffsetFromPhrase(
            lines: List<com.example.data.TimedLine>,
            matchedLyric: String,
            fallbackDurationMs: Long
        ): Long {
            if (lines.isEmpty()) return 0L
            val query = matchedLyric.trim().lowercase()
            if (query.isBlank()) return 0L
            val normalizedQueryTokens = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.toSet()

            var bestLine: com.example.data.TimedLine? = null
            var bestScore = 0
            for (line in lines) {
                val cand = line.text.lowercase()
                if (cand.contains(query) || (query.length >= 8 && query.contains(cand) && cand.length >= 6)) {
                    return (line.timeMs + 2500L).coerceIn(0L, fallbackDurationMs.coerceAtLeast(line.timeMs + 5000L))
                }
                if (normalizedQueryTokens.isNotEmpty()) {
                    val candTokens = cand.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.toSet()
                    val overlap = normalizedQueryTokens.intersect(candTokens).size
                    if (overlap > bestScore) {
                        bestScore = overlap
                        bestLine = line
                    }
                }
            }
            return if (bestLine != null && bestScore >= 2) {
                (bestLine.timeMs + 2500L).coerceIn(0L, fallbackDurationMs.coerceAtLeast(bestLine.timeMs + 5000L))
            } else {
                0L
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                _terminalError.value = null
                stopCaptureInternal()
                stopSelf()
            }
            ACTION_START_CAPTURE, null -> {
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasMicPerm) {
                    _terminalError.value = "Microphone permission is required to identify nearby music."
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (startForegroundNotification()) {
                    startCaptureInternal()
                } else {
                    runInProcessCaptureFallback(applicationContext)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification(): Boolean {
        val launchIntent = Intent(this, com.example.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Listening to Music")
            .setContentText("Analyzing device playback & nearby audio...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPerm) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Throwable) {
            android.util.Log.w("AudioCaptureService", "Typed microphone startForeground failed: ${e.message}")
            try {
                startForeground(NOTIFICATION_ID, notification)
                true
            } catch (fallbackErr: Throwable) {
                android.util.Log.e("AudioCaptureService", "Fallback startForeground failed: ${fallbackErr.message}")
                false
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ambient Audio Capture",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Used while analyzing ambient microphone audio for song recognition"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startCaptureInternal() {
        if (_isCapturing.value) return
        _isCapturing.value = true
        _terminalError.value = null
        _captureStatusText.value = "Listening to music around you..."
        _activeMatch.value = null

        captureJob?.cancel()
        captureJob = serviceScope.launch {
            // Refresh NotificationListener / MediaSessionManager so active same-device music is visible
            MediaNotificationListener.ensureConnectedAndRefresh(this@AudioCaptureService)

            val sampleRate = AudioFingerprintModule.SAMPLE_RATE
            val bufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(AudioFingerprintModule.FFT_SIZE * 2)

            val hasMicPermission = ContextCompat.checkSelfPermission(
                this@AudioCaptureService,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

            var record: AudioRecord? = null
            if (hasMicPermission) {
                val sources = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    intArrayOf(
                        MediaRecorder.AudioSource.UNPROCESSED,
                        MediaRecorder.AudioSource.CAMCORDER,
                        MediaRecorder.AudioSource.MIC,
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        MediaRecorder.AudioSource.DEFAULT
                    )
                } else {
                    intArrayOf(
                        MediaRecorder.AudioSource.CAMCORDER,
                        MediaRecorder.AudioSource.MIC,
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        MediaRecorder.AudioSource.DEFAULT
                    )
                }
                for (src in sources) {
                    try {
                        val candidate = AudioRecord(
                            src,
                            sampleRate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufferSize
                        )
                        if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                            candidate.startRecording()
                            if (candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                                record = candidate
                                synchronized(recordLock) {
                                    audioRecord = candidate
                                }
                                break
                            } else {
                                candidate.release()
                            }
                        } else {
                            candidate.release()
                        }
                    } catch (_: Exception) {}
                }
            }

            val pcmBuffer = ShortArray(AudioFingerprintModule.FFT_SIZE)
            val rollingAmplitudes = mutableListOf<Float>()
            val capturedPoints = mutableListOf<AudioFingerprintModule.ConstellationPoint>()
            val maxDownsampledSamples = WAV_SAMPLE_RATE_HZ * 6 // cap ~6s mono 14.7kHz
            val capturedDownsampledPcm = ArrayList<Short>(maxDownsampledSamples)
            val catalog = AudioRecognitionEngine.DEFAULT_CATALOG

            var elapsedMs = 0L
            var peakRawRms = 0f
            val captureStartElapsedMs = SystemClock.elapsedRealtime()
            val initialTitle = MediaStateHolder.currentTitle.value.trim()

            try {
                // Capture up to ~5.4s for reliable multi-phrase audio identification & instant device detection
                while (isActive && _isCapturing.value && elapsedMs < MAX_CAPTURE_DURATION_MS) {
                    val readCount = synchronized(readLock) {
                        val activeRec = synchronized(recordLock) { audioRecord }
                        if (activeRec != null) {
                            try {
                                if (activeRec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                                    activeRec.read(pcmBuffer, 0, pcmBuffer.size)
                                } else {
                                    0
                                }
                            } catch (_: Throwable) {
                                -1
                            }
                        } else {
                            0
                        }
                    }

                    val rawRms = computePcmRms(pcmBuffer, readCount)
                    if (rawRms > peakRawRms) {
                        peakRawRms = rawRms
                    }

                    // Honest amplitude feedback without injecting fake random bars
                    val rmsAmp = if (readCount > 0) {
                        (rawRms * 8.5f).coerceIn(0.04f, 0.98f)
                    } else {
                        0.04f
                    }
                    rollingAmplitudes.add(rmsAmp)
                    if (rollingAmplitudes.size > 18) rollingAmplitudes.removeAt(0)
                    _liveWaveform.value = rollingAmplitudes.toList()

                    elapsedMs = SystemClock.elapsedRealtime() - captureStartElapsedMs

                    // 1. Same-device MediaSession check (only when a real external media session is active & changed or initially empty)
                    val hasActiveDeviceSession = MediaStateHolder.isListenerConnected.value &&
                        MediaStateHolder.activeSessionCount.value > 0 &&
                        MediaStateHolder.onPlayPauseAction != null &&
                        !MediaStateHolder.isExternalStandaloneMode()

                    if (elapsedMs > 700L && hasActiveDeviceSession) {
                        val liveTitleNow = MediaStateHolder.currentTitle.value.trim()
                        val livePlayingNow = MediaStateHolder.isPlaying.value
                        val shouldAdoptSession = liveTitleNow.isNotBlank() &&
                            (liveTitleNow != initialTitle || (initialTitle.isBlank() && livePlayingNow))
                        if (shouldAdoptSession) {
                            val matchedCat = catalog.firstOrNull { it.title.equals(liveTitleNow, ignoreCase = true) }
                            if (matchedCat != null) {
                                val currentOffset = MediaStateHolder.playbackProgress.value.coerceAtLeast(0L)
                                val liveMatch = AudioFingerprintModule.MatchResult(
                                    song = matchedCat,
                                    confidence = 0.96f,
                                    estimatedOffsetMs = currentOffset,
                                    matchedHashCount = 24
                                )
                                _activeMatch.value = liveMatch
                                _captureStatusText.value = "Identified: ${matchedCat.title}"
                                applyMatchedSong(matchedCat, currentOffset, preserveDeviceTransport = true)
                                break
                            } else {
                                _captureStatusText.value = "Syncing active song: $liveTitleNow..."
                                val recognized = resolveRealSameDeviceSong(
                                    title = liveTitleNow,
                                    artist = MediaStateHolder.currentArtist.value,
                                    album = MediaStateHolder.currentAlbum.value,
                                    durationMs = MediaStateHolder.duration.value,
                                    coverUrl = MediaStateHolder.albumArtUrl.value
                                )
                                val currentOffset = MediaStateHolder.playbackProgress.value.coerceAtLeast(0L)
                                _activeMatch.value = AudioFingerprintModule.MatchResult(
                                    song = recognized,
                                    confidence = 0.95f,
                                    estimatedOffsetMs = currentOffset,
                                    matchedHashCount = 20
                                )
                                _captureStatusText.value = "Identified: ${recognized.title}"
                                applyMatchedSong(recognized, currentOffset, preserveDeviceTransport = true)
                                break
                            }
                        }
                    }

                    // Anti-aliased 3-sample boxcar downsampling for clean WAV & FFT landmarks for local fallback
                    if (readCount > 0) {
                        var i = 0
                        while (i + WAV_DOWNSAMPLE_DIVISOR <= readCount && capturedDownsampledPcm.size < maxDownsampledSamples) {
                            var sum = 0
                            for (k in 0 until WAV_DOWNSAMPLE_DIVISOR) {
                                sum += pcmBuffer[i + k].toInt()
                            }
                            capturedDownsampledPcm.add((sum / WAV_DOWNSAMPLE_DIVISOR).toShort())
                            i += WAV_DOWNSAMPLE_DIVISOR
                        }
                        val magnitudes = AudioFingerprintModule.computeMagnitudeSpectrum(pcmBuffer, readCount)
                        val peaks = AudioFingerprintModule.extractPeaks(magnitudes, elapsedMs)
                        capturedPoints.addAll(peaks)
                    }

                    delay(35)
                }

                val captureEndElapsedMs = SystemClock.elapsedRealtime()
                val captureMidpointElapsedMs = captureStartElapsedMs + ((captureEndElapsedMs - captureStartElapsedMs) / 2L)

                // Release AudioRecord immediately after sampling so on-device SpeechRecognizer can access the mic if needed
                val hadValidAudioRecord = record != null
                releaseAudioRecordSafe(record)
                record = null

                // 2. Ambient microphone recognition after capture window (100% token-free)
                if (_activeMatch.value == null && isActive && _isCapturing.value) {
                    if (!hasMicPermission) {
                        _terminalError.value = "Microphone permission is required to identify nearby songs."
                    } else if (!hadValidAudioRecord) {
                        _terminalError.value = "Microphone is unavailable right now. Close other recording apps or search manually."
                    } else if (peakRawRms <= 0.004f || capturedDownsampledPcm.size < 4000) {
                        _terminalError.value = "Could not hear clear music. Hold your phone closer to the speaker or TV and try again."
                    } else {
                        _captureStatusText.value = "Identifying song via free audio fingerprint..."
                        val normalizedPcm = normalizePcmGain(capturedDownsampledPcm.toShortArray())
                        val wavBytes = buildPcmWavBytes(normalizedPcm, WAV_SAMPLE_RATE_HZ)
                        var outcome = com.example.api.GeminiClient.identifySongFromAudioWav(wavBytes)
                        var identified = outcome.track

                        // If fingerprint pass did not match, run free on-device SpeechRecognizer + LRCLIB lyric timestamp matcher
                        if (identified == null && isActive && _isCapturing.value) {
                            _captureStatusText.value = "Listening for sung lyrics (on-device Speech-to-Lyric)..."
                            val heardLyric = com.example.api.GeminiClient.captureLyricPhraseWithSpeechRecognizer(
                                context = this@AudioCaptureService,
                                timeoutMs = 3400L
                            )
                            if (heardLyric.length >= 3) {
                                _captureStatusText.value = "Matching lyric timestamp (\"$heardLyric\")..."
                                val byLyric = com.example.api.GeminiClient.identifySongFromTranscribedLyric(heardLyric)
                                if (byLyric != null) {
                                    identified = byLyric
                                    outcome = com.example.api.GeminiAudioIdOutcome(track = byLyric)
                                }
                            }
                        }

                        if (identified != null && identified.title.isNotBlank()) {
                            _captureStatusText.value = "Aligning metadata & timestamps (${identified.title})..."
                            val versionQueryTitle = if (
                                identified.versionModifier.isNotBlank() &&
                                !identified.versionModifier.equals("Original", ignoreCase = true) &&
                                !identified.title.contains(identified.versionModifier, ignoreCase = true)
                            ) {
                                "${identified.title} ${identified.versionModifier}"
                            } else {
                                identified.title
                            }

                            val (alignedMeta, lrcMeta) = coroutineScope {
                                val alignedAsync = async {
                                    try {
                                        com.example.api.MusicMetadataAligner.resolveAlignedMetadata(
                                            artistHint = identified.artist,
                                            titleHint = versionQueryTitle,
                                            versionHint = identified.versionModifier
                                        )
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                                val lrcAsync = async {
                                    try {
                                        com.example.api.LrcLibClient.fetchLyricsWithMetadata(
                                            artist = identified.artist,
                                            title = versionQueryTitle
                                        )
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                                alignedAsync.await() to lrcAsync.await()
                            }

                            val resolvedTitle = lrcMeta?.title?.ifBlank { alignedMeta?.title }
                                ?.ifBlank { identified.title }
                                ?: alignedMeta?.title?.ifBlank { identified.title }
                                ?: identified.title
                            val resolvedArtist = identified.artist
                                .ifBlank { lrcMeta?.artist.orEmpty() }
                                .ifBlank { alignedMeta?.artist.orEmpty() }
                            val resolvedAlbum = lrcMeta?.album?.ifBlank { alignedMeta?.album }
                                ?.ifBlank { identified.album }
                                ?: alignedMeta?.album?.ifBlank { identified.album }
                                ?: identified.album
                            val resolvedArt = lrcMeta?.albumArtUrl?.ifBlank { alignedMeta?.albumArtUrl }
                                ?: alignedMeta?.albumArtUrl.orEmpty()

                            val fallbackLines = if (lrcMeta != null && lrcMeta.lyrics.isNotEmpty()) {
                                lrcMeta.lyrics
                            } else {
                                _captureStatusText.value = "Searching open lyric archives for $resolvedTitle..."
                                try {
                                    com.example.api.GeminiClient.fetchLyricsFromGemini(
                                        artist = resolvedArtist,
                                        title = resolvedTitle
                                    )
                                } catch (_: Throwable) {
                                    emptyList()
                                }
                            }

                            val resolvedLines = fallbackLines.map { com.example.data.SyncedLyricLine.fromTimedLine(it) }
                            val resolvedDuration = maxOf(
                                (lrcMeta?.durationSecs ?: 0L) * 1000L,
                                (alignedMeta?.durationSecs ?: 0L) * 1000L,
                                resolvedLines.lastOrNull()?.let { it.timeMs + it.durationMs + 8000L } ?: 0L,
                                180000L
                            )

                            val elapsedSinceMidpoint = (SystemClock.elapsedRealtime() - captureMidpointElapsedMs)
                                .coerceAtLeast(0L)
                            val alignment = com.example.api.MusicMetadataAligner.alignPlaybackTimestampMs(
                                lines = fallbackLines,
                                matchedLyric = identified.matchedLyric,
                                secondaryLyric = identified.secondaryLyric,
                                aiEstimatedTimestampMs = identified.estimatedTimestampMs,
                                fallbackDurationMs = resolvedDuration,
                                elapsedSinceClipMidpointMs = elapsedSinceMidpoint
                            )

                            val song = RecognizedSong(
                                title = resolvedTitle,
                                artist = resolvedArtist,
                                album = resolvedAlbum,
                                coverUrl = resolvedArt,
                                durationMs = resolvedDuration,
                                offsetMs = alignment.estimatedOffsetMs,
                                bpm = 110,
                                genreOrMood = identified.versionModifier.ifBlank { "Live Audio Match" },
                                multiScriptLyrics = resolvedLines
                            )
                            val resultMatch = AudioFingerprintModule.MatchResult(
                                song = song,
                                confidence = maxOf(identified.confidence, alignment.matchConfidence).coerceIn(0.6f, 0.99f),
                                estimatedOffsetMs = alignment.estimatedOffsetMs,
                                matchedHashCount = 32
                            )
                            _activeMatch.value = resultMatch
                            _captureStatusText.value = "Identified: ${song.title}"
                            applyMatchedSong(song, alignment.estimatedOffsetMs, preserveDeviceTransport = false)
                        } else {
                            // High-confidence local spectral constellation fallback only
                            val localMatch = if (peakRawRms > 0.008f && capturedPoints.size >= 16) {
                                val hashes = AudioFingerprintModule.generateHashes(capturedPoints)
                                AudioFingerprintModule.matchFingerprints(hashes, catalog)
                            } else null

                            if (localMatch != null && localMatch.matchedHashCount >= 16 && localMatch.confidence >= 0.85f) {
                                _activeMatch.value = localMatch
                                _captureStatusText.value = "Identified: ${localMatch.song.title}"
                                applyMatchedSong(localMatch.song, localMatch.estimatedOffsetMs)
                            } else {
                                _terminalError.value = outcome.errorMessage
                                    ?: "Could not recognize this song. Try holding the mic closer or type a heard lyric in Search."
                            }
                        }
                    }
                }
            } finally {
                if (captureJob === coroutineContext[Job]) {
                    stopCaptureInternal(fromCurrentJob = true)
                    stopSelf()
                }
            }
        }
    }

    private fun releaseAudioRecordSafe(expected: AudioRecord? = null) {
        val toRelease = synchronized(recordLock) {
            val current = audioRecord ?: return@synchronized null
            if (expected != null && current !== expected) return@synchronized null
            audioRecord = null
            current
        }
        if (toRelease != null) {
            synchronized(readLock) {
                try {
                    if (toRelease.state == AudioRecord.STATE_INITIALIZED &&
                        toRelease.recordingState == AudioRecord.RECORDSTATE_RECORDING
                    ) {
                        toRelease.stop()
                    }
                } catch (_: Exception) {}
                try {
                    toRelease.release()
                } catch (_: Exception) {}
            }
        }
    }

    private fun applyMatchedSong(
        song: RecognizedSong,
        offsetMs: Long,
        preserveDeviceTransport: Boolean = false
    ) {
        applyMatchedSongStatic(song, offsetMs, preserveDeviceTransport)
    }

    private fun stopCaptureInternal(fromCurrentJob: Boolean = false) {
        if (!fromCurrentJob) {
            captureJob?.cancel()
        }
        captureJob = null
        releaseAudioRecordSafe()
        _isCapturing.value = false
        _captureStatusText.value = when {
            _activeMatch.value != null -> "Identified: ${_activeMatch.value?.song?.title}"
            _terminalError.value != null -> _terminalError.value ?: "No match found"
            else -> "Idle"
        }
    }

    override fun onDestroy() {
        stopCaptureInternal()
        serviceScope.cancel()
        super.onDestroy()
    }
}
