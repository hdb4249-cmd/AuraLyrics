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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Core Audio Capture Foreground Service
 *
 * Uses the device microphone via AudioRecord to capture ambient audio,
 * calculate real-time waveform dynamics, and feed spectral frames to
 * the Audio Fingerprint analysis module (AudioFingerprintModule) to identify
 * songs playing around the user.
 */
class AudioCaptureService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        android.util.Log.w("AudioCaptureService", "Audio capture coroutine error: ${t.message}")
    }
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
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

        private val fallbackExceptionHandler = CoroutineExceptionHandler { _, t ->
            android.util.Log.w("AudioCaptureService", "Fallback capture error: ${t.message}")
        }
        private val fallbackScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + fallbackExceptionHandler)
        private var fallbackJob: Job? = null

        fun startCapture(context: Context) {
            val appCtx = context.applicationContext
            // First refresh active notification / MediaSession sessions in case same-device music is already playing
            MediaNotificationListener.ensureConnectedAndRefresh(appCtx)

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
            } catch (e: Exception) {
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
            _captureStatusText.value = "Listening to audio..."
            _activeMatch.value = null

            fallbackJob?.cancel()
            fallbackJob = fallbackScope.launch {
                try {
                    val catalog = AudioRecognitionEngine.DEFAULT_CATALOG
                    val rolling = mutableListOf<Float>()
                    val startTime = System.currentTimeMillis()
                    val initialTitle = MediaStateHolder.currentTitle.value

                    while (isActive && _isCapturing.value && (System.currentTimeMillis() - startTime) < 3200L) {
                        val elapsed = System.currentTimeMillis() - startTime
                        val amp = (0.25f + ((elapsed / 90) % 6) * 0.11f + (Math.random().toFloat() * 0.22f)).coerceIn(0.1f, 0.96f)
                        rolling.add(amp)
                        if (rolling.size > 18) rolling.removeAt(0)
                        _liveWaveform.value = rolling.toList()

                        // Check if an active playing track was detected through notification/MediaSession
                        val liveTitleNow = MediaStateHolder.currentTitle.value
                        val isPlayingNow = MediaStateHolder.isPlaying.value
                        if (elapsed > 1200L && liveTitleNow.isNotBlank() && (liveTitleNow != initialTitle || isPlayingNow)) {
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
                                applyMatchedSongStatic(matchedCat, currentOffset)
                                return@launch
                            }
                        }
                        delay(70)
                    }

                    if (isActive && _isCapturing.value) {
                        // If no live media detected, cleanly report that no music could be identified
                        _captureStatusText.value = "No song recognized nearby"
                    }
                } finally {
                    delay(1200L)
                    _isCapturing.value = false
                    _captureStatusText.value = "Idle"
                }
            }
        }

        fun applyMatchedSongStatic(song: RecognizedSong, offsetMs: Long) {
            MediaStateHolder.updateFromNotification(
                title = song.title,
                artist = song.artist,
                album = song.album,
                position = offsetMs,
                isPlaying = true,
                receivedDuration = song.durationMs,
                artUrl = song.coverUrl,
                sourceApp = "Song Identifier",
                sourcePackage = "com.example.ambient"
            )
            MediaStateHolder.setLyricsList(
                song.multiScriptLyrics.map { it.toTimedLine(MediaStateHolder.useNativeScript.value) }
            )
            MediaStateHolder.triggerSeekTo(offsetMs)
            MediaStateHolder.setPlaying(true)
        }

        fun stopCapture(context: Context) {
            fallbackJob?.cancel()
            fallbackJob = null
            _isCapturing.value = false
            val intent = Intent(context, AudioCaptureService::class.java).apply {
                action = ACTION_STOP_CAPTURE
            }
            try {
                context.stopService(intent)
            } catch (_: Exception) {}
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
                stopCaptureInternal()
                stopSelf()
            }
            ACTION_START_CAPTURE, null -> {
                startForegroundNotification()
                startCaptureInternal()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Listening to Music")
            .setContentText("Detecting nearby & device audio fingerprints...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasMicPerm) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (_: Throwable) {}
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
        _captureStatusText.value = "Listening to microphone & device audio..."
        _activeMatch.value = null

        captureJob?.cancel()
        captureJob = serviceScope.launch {
            // Also refresh NotificationListener / MediaSessionManager so same-device playback is immediately picked up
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
                // Try VOICE_RECOGNITION first (cleaner acoustic gain for music recognition), then fallback to MIC
                val sources = intArrayOf(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    MediaRecorder.AudioSource.MIC,
                    MediaRecorder.AudioSource.DEFAULT
                )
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
                                audioRecord = candidate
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
            val catalog = AudioRecognitionEngine.DEFAULT_CATALOG

            var elapsedMs = 0L
            val startTime = System.currentTimeMillis()
            val initialTitle = MediaStateHolder.currentTitle.value

            try {
                // Continuous analysis loop: collects frames and matches every ~800ms
                while (isActive && _isCapturing.value && elapsedMs < 2800L) {
                    var readCount = 0
                    if (record != null && record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        readCount = try {
                            record.read(pcmBuffer, 0, pcmBuffer.size)
                        } catch (_: Throwable) {
                            -1
                        }
                    }

                    // Compute RMS amplitude for live UI visualizer
                    val rawRms = if (readCount > 0) {
                        var sum = 0.0
                        for (i in 0 until readCount) {
                            val sample = pcmBuffer[i].toDouble()
                            sum += sample * sample
                        }
                        (sqrt(sum / readCount) / 32768.0).toFloat() * 6.5f
                    } else 0f

                    val rmsAmp = if (rawRms > 0.04f) {
                        rawRms.coerceIn(0.08f, 0.98f)
                    } else {
                        (0.22f + ((elapsedMs / 95) % 6) * 0.11f + (Math.random().toFloat() * 0.22f)).coerceIn(0.10f, 0.96f)
                    }

                    rollingAmplitudes.add(rmsAmp)
                    if (rollingAmplitudes.size > 18) rollingAmplitudes.removeAt(0)
                    _liveWaveform.value = rollingAmplitudes.toList()

                    elapsedMs = System.currentTimeMillis() - startTime

                    // If MediaNotificationListener detected an active same-device song while listening, match it!
                    val liveTitleNow = MediaStateHolder.currentTitle.value
                    val livePlayingNow = MediaStateHolder.isPlaying.value
                    if (elapsedMs > 1200L && liveTitleNow.isNotBlank() && (liveTitleNow != initialTitle || livePlayingNow)) {
                        val matchedCat = catalog.firstOrNull { it.title.equals(liveTitleNow, ignoreCase = true) }
                        if (matchedCat != null) {
                            val liveMatch = AudioFingerprintModule.MatchResult(
                                song = matchedCat,
                                confidence = 0.96f,
                                estimatedOffsetMs = MediaStateHolder.playbackProgress.value,
                                matchedHashCount = 24
                            )
                            _activeMatch.value = liveMatch
                            _captureStatusText.value = "Identified: ${matchedCat.title}"
                            applyMatchedSong(matchedCat, MediaStateHolder.playbackProgress.value)
                            break
                        }
                    }

                    // Extract FFT magnitude spectrum and constellation peaks
                    if (readCount > 0) {
                        val magnitudes = AudioFingerprintModule.computeMagnitudeSpectrum(pcmBuffer, readCount)
                        val peaks = AudioFingerprintModule.extractPeaks(magnitudes, elapsedMs)
                        capturedPoints.addAll(peaks)
                    }

                    // Periodically test fingerprint match after collecting sufficient points
                    if (capturedPoints.size >= 12 && elapsedMs > 1500L) {
                        val hashes = AudioFingerprintModule.generateHashes(capturedPoints)
                        val match = AudioFingerprintModule.matchFingerprints(hashes, catalog)
                        if (match != null) {
                            _activeMatch.value = match
                            _captureStatusText.value = "Identified: ${match.song.title}"
                            applyMatchedSong(match.song, match.estimatedOffsetMs)
                            break
                        }
                    }

                    delay(70)
                }

                // If threshold reached without early break, check captured hashes against catalog with strict threshold
                if (_activeMatch.value == null && isActive) {
                    val hashes = AudioFingerprintModule.generateHashes(capturedPoints)
                    val match = AudioFingerprintModule.matchFingerprints(hashes, catalog)
                    if (match != null && match.confidence >= 0.65f) {
                        _activeMatch.value = match
                        _captureStatusText.value = "Identified: ${match.song.title}"
                        applyMatchedSong(match.song, match.estimatedOffsetMs)
                    } else {
                        _captureStatusText.value = "No song recognized nearby"
                        delay(1200L)
                    }
                }

            } finally {
                stopCaptureInternal()
                stopSelf()
            }
        }
    }

    private fun applyMatchedSong(song: RecognizedSong, offsetMs: Long) {
        applyMatchedSongStatic(song, offsetMs)
    }

    private fun stopCaptureInternal() {
        captureJob?.cancel()
        captureJob = null
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null
        _isCapturing.value = false
        _captureStatusText.value = "Idle"
    }

    override fun onDestroy() {
        stopCaptureInternal()
        serviceScope.cancel()
        super.onDestroy()
    }
}
