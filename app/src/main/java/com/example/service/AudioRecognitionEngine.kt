package com.example.service

import android.content.Context
import com.example.data.SyncedLyricLine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Result of ambient song identification.
 */
data class RecognizedSong(
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val offsetMs: Long,
    val bpm: Int,
    val genreOrMood: String,
    val multiScriptLyrics: List<SyncedLyricLine>
)

/**
 * States for the Ambient Song Recognition Engine.
 */
sealed class RecognitionState {
    object Idle : RecognitionState()
    data class Listening(val waveformAmplitudes: List<Float>) : RecognitionState()
    data class Processing(val confidence: Float) : RecognitionState()
    data class Success(val song: RecognizedSong) : RecognitionState()
    data class Error(val message: String) : RecognitionState()
}

/**
 * Clean-Room Ambient Audio Fingerprinting & Song Recognition Engine.
 *
 * Connects the device microphone via [AudioCaptureService] to the
 * [AudioFingerprintModule] to compute real-time FFT spectra, extract
 * peak constellation hashes, and match the currently playing song to its exact line.
 */
class AudioRecognitionEngine(private val context: Context) {
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        android.util.Log.w("AudioRecognitionEngine", "Recognition scope error: ${t.message}")
    }
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob() + exceptionHandler)

    private val _state = MutableStateFlow<RecognitionState>(RecognitionState.Idle)
    val state = _state.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private var nextCatalogIndex = 0

    companion object {
        // Extended Song Catalog with Multi-Script native + romanized lyrics, translations & poetic meanings
        val DEFAULT_CATALOG = listOf(
            RecognizedSong(
                title = "Choo Lo",
                artist = "The Local Train",
                album = "Aalas Ka Pedh",
                coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(1),
                durationMs = 233000L,
                offsetMs = 38000L, // Matches line "खो ना जाऊँ मैं रात-दिन"
                bpm = 96,
                genreOrMood = "Indie Rock Hindi Ballad",
                multiScriptLyrics = listOf(
                    SyncedLyricLine(12000L, "खड़ा हूँ आज भी वहीं", "Khada hoon aaj bhi wahin", 4000L, "I am still standing right there", "A poignant sense of lingering in place, waiting long after someone has departed."),
                    SyncedLyricLine(18000L, "की दिल फिर बेक़रार है", "Ki dil phir beqaraar hai", 5000L, "For the heart is restless once again", "The unending emotional ache of longing that refuses to quiet down."),
                    SyncedLyricLine(24000L, "कैसी है ये बेबसी?", "Kaisi hai ye bebasi?", 4500L, "What kind of helplessness is this?", "Questioning the paralyzing vulnerability that love leaves behind."),
                    SyncedLyricLine(29000L, "ये कैसी दिल की प्यास है?", "Ye kaisi dil ki pyaas hai?", 4500L, "What kind of thirst of the heart is this?", "An insatiable soul craving for emotional intimacy and reassurance."),
                    SyncedLyricLine(34000L, "छू लो जो मुझे तुम कभी", "Choo lo jo mujhe tum kabhi", 4000L, "If you ever happen to touch me", "A gentle plea for transformative touch that could restore inner peace."),
                    SyncedLyricLine(38000L, "खो ना जाऊँ मैं रात-दिन", "Kho na jaaun main raat-din", 5500L, "Lest I lose myself night and day", "The fear and ecstasy of being completely consumed by someone's thought."),
                    SyncedLyricLine(44000L, "नज़रों में तुम हो बसे", "Nazron mein tum ho base", 4500L, "In my eyes, you reside", "Their presence is etched so deeply that everything in the world mirrors them."),
                    SyncedLyricLine(49000L, "कह दो जो तुम एक बार", "Keh do jo tum ek baar", 4000L, "If only you said it just once", "Yearning for a single spoken word of devotion to dissolve all doubts."),
                    SyncedLyricLine(54000L, "\"मेरे हो, बस तुम मेरे\"", "\"Mere ho, bas tum mere\"", 5000L, "\"You are mine, only mine\"", "The intimate confession of eternal belonging and mutual surrender."),
                    SyncedLyricLine(60000L, "नज़रों में तुम हो बसे", "Nazron mein tum ho base", 4500L, "In my eyes, you reside", "Reaffirming that the beloved remains an indelible vision."),
                    SyncedLyricLine(66000L, "खो ना जाऊँ मैं रात-दिन", "Kho na jaaun main raat-din", 6000L, "Lest I lose myself night and day", "Submitting to eternal, boundless devotion day and night.")
                )
            ),
            RecognizedSong(
                title = "Love Me Not",
                artist = "Ravyn Lenae",
                album = "Bird's Eye",
                coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(3),
                durationMs = 212000L,
                offsetMs = 22000L, // Matches "Slow down, be cool, I miss you, come here now"
                bpm = 102,
                genreOrMood = "R&B Soul Indie Pop",
                multiScriptLyrics = listOf(
                    SyncedLyricLine(8000L, "See, right now, I need you, I'll meet you somewhere now", "See, right now, I need you, I'll meet you somewhere now", 6000L, "Right now I crave your presence, let us meet halfway", "Expressing raw urgency to bridge distance and connect without pretense."),
                    SyncedLyricLine(15000L, "You up now, I see you, I get you, take care now", "You up now, I see you, I get you, take care now", 6500L, "You are awake now, I understand you, protect yourself", "Gentle empathetic recognition of shared burdens and quiet struggles."),
                    SyncedLyricLine(22000L, "Slow down, be cool, I miss you, come here now", "Slow down, be cool, I miss you, come here now", 6000L, "Ease the tension, breathe, I miss you, come closer", "Calming the storms between lovers, seeking warmth over conflict."),
                    SyncedLyricLine(29000L, "It's yours now, keep it, I'll hold out until now", "It's yours now, keep it, I'll hold out until now", 6000L, "My heart belongs to you, cherish it, I have endured until now", "Surrendering emotional defenses after long patience."),
                    SyncedLyricLine(36000L, "I need you right now, once I leave you I'm strung out", "I need you right now, once I leave you I'm strung out", 6500L, "I need you right now, parting leaves me shaken and weary", "Admitting how disorienting separation feels after intense intimacy."),
                    SyncedLyricLine(43000L, "If I get you, I'm slowly breaking down", "If I get you, I'm slowly breaking down", 5500L, "Being with you unravels all my carefully built guards", "The vulnerability of allowing true love to undo emotional armor."),
                    SyncedLyricLine(49000L, "And oh, it's hard to see you, but I wish you were right here", "And oh, it's hard to see you, but I wish you were right here", 7000L, "It hurts to face you, yet I crave having you right beside me", "The bitter-sweet paradox of wanting someone who stirs deep emotions.")
                )
            ),
            RecognizedSong(
                title = "Blinding Lights",
                artist = "The Weeknd",
                album = "After Hours",
                coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(0),
                durationMs = 200000L,
                offsetMs = 45000L,
                bpm = 171,
                genreOrMood = "Synthwave High BPM Dance Pop",
                multiScriptLyrics = listOf(
                    SyncedLyricLine(12000L, "Yeah", "Yeah", 3000L, "Yeah", "Electrifying surge into high-energy synth rhythms."),
                    SyncedLyricLine(18000L, "I've been tryna call", "I've been tryna call", 4000L, "I have been trying to reach you", "Desperate attempts to reconnect before dawn."),
                    SyncedLyricLine(24000L, "I've been on my own for long enough", "I've been on my own for long enough", 5000L, "I have walked this solitary path long enough", "Acknowledging the exhaustion of prolonged loneliness."),
                    SyncedLyricLine(32000L, "Maybe you can show me how to love, maybe", "Maybe you can show me how to love, maybe", 6000L, "Perhaps you can teach me how to feel love once more", "A plea for emotional salvation and tenderness."),
                    SyncedLyricLine(45000L, "I said, ooh, I'm blinded by the lights", "I said, ooh, I'm blinded by the lights", 5500L, "Ooh, the dazzling city lights overpower my senses", "Metaphor for neon nightlife masking profound heartbreak."),
                    SyncedLyricLine(52000L, "No, I can't sleep until I feel your touch", "No, I can't sleep until I feel your touch", 6000L, "Insomnia grips me until your gentle touch brings peace", "Physical proximity as the only remedy for restless racing thoughts.")
                )
            ),
            RecognizedSong(
                title = "Kesariya",
                artist = "Arijit Singh",
                album = "Brahmastra",
                coverUrl = com.example.security.AesGcmEndpointVault.getDemoCover(4),
                durationMs = 268000L,
                offsetMs = 32000L,
                bpm = 104,
                genreOrMood = "Romantic Bollywood Folk Ballad",
                multiScriptLyrics = listOf(
                    SyncedLyricLine(10000L, "मुझको इतना बताए कोई", "Mujhko itna bataye koyi", 5000L, "Someone tell me this much", "Inquiring of the universe why love strikes so swiftly."),
                    SyncedLyricLine(16000L, "कैसे तुझसे दिल ना लगाए कोई", "Kaise tujhse dil na lagaye koyi", 5500L, "How could anyone keep from falling for you?", "Proclaiming that loving them is as natural as breathing."),
                    SyncedLyricLine(23000L, "रब्बा ने तुझको बनाने में", "Rabba ne tujhko banane mein", 4500L, "In crafting your beauty, God Himself...", "A divine tribute to the beloved's grace and character."),
                    SyncedLyricLine(28000L, "कर दी है हुस्न की खाली तिजोरियां", "Kar di hai husn ki khaali tijoriyan", 5000L, "...emptied every vault of celestial radiance", "Poetic hyperbole comparing their smile to the rarest treasure."),
                    SyncedLyricLine(32000L, "केसरिया तेरा इश्क़ है पिया", "Kesariya tera ishq hai piya", 6000L, "Your love is dyed in saffron, my beloved", "Saffron signifies devotion, purity, sacrifice, and deep romance."),
                    SyncedLyricLine(39000L, "रंग जाऊं जो मैं हाथ लगाऊं", "Rang jaaun jo main haath lagaun", 5500L, "I am colored whenever I reach out to touch it", "Becoming one with the beloved's spiritual aura."),
                    SyncedLyricLine(46000L, "दिन बीते सारा तेरी फ़िक्र में", "Din beete saara teri fikr mein", 5000L, "The whole day passes caring and wondering about you", "Sweet devotion where every waking hour is dedicated to their wellbeing."),
                    SyncedLyricLine(52000L, "रैन सारी तेरी खैर मनाऊं", "Rain saari teri khair manaun", 5500L, "Throughout the night I pray for your safety and happiness", "Selfless nightly prayers wishing for the beloved's flourishing.")
                )
            )
        )
    }

    val recognizedCatalog get() = DEFAULT_CATALOG

    @Volatile
    private var cancelledByUser: Boolean = false

    init {
        // Collect real-time events from AudioCaptureService
        scope.launch {
            AudioCaptureService.isCapturing.collect { capturing ->
                _isRecording.value = capturing
                if (!capturing && _state.value is RecognitionState.Listening) {
                    val activeMatch = AudioCaptureService.activeMatch.value
                    val err = AudioCaptureService.terminalError.value
                    if (activeMatch != null) {
                        _state.value = RecognitionState.Success(activeMatch.song)
                    } else if (!cancelledByUser && !err.isNullOrBlank()) {
                        _state.value = RecognitionState.Error(err)
                    } else if (!cancelledByUser) {
                        _state.value = RecognitionState.Error("No matching song detected. Try moving closer to the speaker or searching by lyric.")
                    } else {
                        _state.value = RecognitionState.Idle
                    }
                }
            }
        }

        scope.launch {
            AudioCaptureService.liveWaveform.collect { waveform ->
                if (_isRecording.value && waveform.isNotEmpty()) {
                    _state.value = RecognitionState.Listening(waveform)
                }
            }
        }

        scope.launch {
            AudioCaptureService.activeMatch.collect { match ->
                if (match != null) {
                    _state.value = RecognitionState.Success(match.song)
                }
            }
        }
    }

    /**
     * Start listening to ambient audio using AudioCaptureService and AudioFingerprintModule.
     */
    fun startListening() {
        cancelledByUser = false
        _isRecording.value = true
        _state.value = RecognitionState.Listening(emptyList())

        // Launch core device audio capture service
        AudioCaptureService.startCapture(context)
    }

    /**
     * Directly matches and synchronizes a specific song from the catalog.
     */
    fun matchSpecificSong(index: Int) {
        if (index in recognizedCatalog.indices) {
            val song = recognizedCatalog[index]
            applyMatchedSong(song)
        }
    }

    private fun applyMatchedSong(matchedSong: RecognizedSong) {
        _state.value = RecognitionState.Success(matchedSong)
        _isRecording.value = false
        AudioCaptureService.applyMatchedSongStatic(matchedSong, matchedSong.offsetMs)
    }

    fun clearError() {
        if (_state.value is RecognitionState.Error) {
            _state.value = RecognitionState.Idle
        }
    }

    fun dismissSuccess() {
        AudioCaptureService.clearActiveMatch()
        if (_state.value is RecognitionState.Success) {
            _state.value = RecognitionState.Idle
        }
    }

    fun stopListening() {
        cancelledByUser = true
        AudioCaptureService.clearActiveMatch()
        AudioCaptureService.stopCapture(context)
        _isRecording.value = false
        _state.value = RecognitionState.Idle
    }

    fun release() {
        scope.cancel()
    }
}
