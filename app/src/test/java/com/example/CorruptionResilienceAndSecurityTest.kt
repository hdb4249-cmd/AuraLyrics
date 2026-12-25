package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CachedLyricEntity
import com.example.data.FavoriteSongEntity
import com.example.data.LyricsCodec
import com.example.data.LyricsDao
import com.example.data.LyricsSyncRepository
import com.example.data.TimedLine
import com.example.data.TimedWord
import com.example.data.UserSettingsEntity
import com.example.security.AesGcmEndpointVault
import com.example.service.SessionStateStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CorruptionResilienceAndSecurityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SessionStateStorage.clearSession(context)
        context.getSharedPreferences("aura_aod_quick_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        SessionStateStorage.clearSession(context)
        context.getSharedPreferences("aura_aod_quick_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun lyricsCodec_preservesPipesNewlinesUnicodeAndWordTimingWithoutCorruption() {
        val original = listOf(
            TimedLine(
                timeMs = 15_000L,
                text = "Line B | with pipe\nand newline",
                translation = "Translation | part 2",
                romanization = "Romanized | text",
                durationMs = 4500L,
                meaning = "Poetic | note\nsecond line",
                nativeText = "नज़रों में | तुम हो बसे",
                words = listOf(
                    TimedWord("Line", 15_000L, 15_400L),
                    TimedWord("B", 15_400L, 15_800L)
                )
            ),
            TimedLine(
                timeMs = 5_000L,
                text = "Line A (sorted first)",
                durationMs = 3000L
            )
        )

        val serialized = LyricsCodec.serialize(original)
        assertTrue(serialized.startsWith("{"))

        val decoded = LyricsCodec.deserialize(serialized)
        assertEquals(2, decoded.size)
        // Sorted chronologically
        assertEquals(5_000L, decoded[0].timeMs)
        assertEquals("Line A (sorted first)", decoded[0].text)

        val second = decoded[1]
        assertEquals(15_000L, second.timeMs)
        assertEquals("Line B | with pipe\nand newline", second.text)
        assertEquals("Translation | part 2", second.translation)
        assertEquals("Romanized | text", second.romanization)
        assertEquals(4500L, second.durationMs)
        assertEquals("Poetic | note\nsecond line", second.meaning)
        assertEquals("नज़रों में | तुम हो बसे", second.nativeText)
        assertEquals(2, second.words.size)
        assertEquals("Line", second.words[0].word)
        assertEquals(15_000L, second.words[0].startMs)
        assertEquals(15_400L, second.words[0].endMs)
    }

    @Test
    fun lyricsCodec_decodesLegacyPipeRowsAndRejectsCorruptPayloads() {
        val legacyRaw = """
            12000|Hello world|Hola mundo||4000|Greeting|Hello world
            bad_timestamp|Ignored line
            -500|Negative time ignored
            20000|Second line
        """.trimIndent()

        val decoded = LyricsCodec.deserialize(legacyRaw)
        assertEquals(2, decoded.size)
        assertEquals(12_000L, decoded[0].timeMs)
        assertEquals("Hello world", decoded[0].text)
        assertEquals("Hola mundo", decoded[0].translation)
        assertEquals(4000L, decoded[0].durationMs)
        assertEquals("Greeting", decoded[0].meaning)
        assertEquals(20_000L, decoded[1].timeMs)
        assertEquals("Second line", decoded[1].text)

        assertTrue(LyricsCodec.deserialize("{not valid json").isEmpty())
        assertTrue(LyricsCodec.deserialize("{\"v\":1,\"lines\":\"corrupt\"}").isEmpty())
        assertTrue(LyricsCodec.deserialize("").isEmpty())
    }

    @Test
    fun sessionStateStorage_purgesCorruptJsonAndWrongTypeSoCorruptionDoesNotPersist() {
        val prefs = context.getSharedPreferences("aura_session_state", Context.MODE_PRIVATE)

        // 1. Corrupt JSON string must return null AND delete the poisoned key
        prefs.edit().putString("session_snapshot_v1", "{truncated_corrupt_json").commit()
        assertNull(SessionStateStorage.readSnapshot(context))
        assertFalse(
            "Corrupt session_snapshot_v1 key must be purged after decode failure",
            prefs.contains("session_snapshot_v1")
        )

        // 2. Wrong primitive type (Int instead of String) must also self-heal
        prefs.edit().putInt("session_snapshot_v1", 9999).commit()
        assertNull(SessionStateStorage.readSnapshot(context))
        assertFalse(
            "Type-mismatched session_snapshot_v1 key must be purged",
            prefs.contains("session_snapshot_v1")
        )

        // 3. Invalid non-http albumArtUrl & out-of-range offsets are sanitized
        val badUrlJson = """
            {
              "title": "Test Song",
              "artist": "Test Artist",
              "albumArtUrl": "content://malicious/or/stale/uri",
              "durationMs": 200000,
              "progressMs": 999999,
              "lyricsOffsetMs": 999999,
              "demoIndex": -5,
              "lyrics": []
            }
        """.trimIndent()
        prefs.edit().putString("session_snapshot_v1", badUrlJson).commit()
        val sanitized = SessionStateStorage.readSnapshot(context)
        assertNotNull(sanitized)
        assertEquals("", sanitized!!.albumArtUrl)
        assertEquals(200_000L, sanitized.progressMs)
        assertEquals(15_000L, sanitized.lyricsOffsetMs)
        assertEquals(0, sanitized.demoIndex)
    }

    @Test
    fun aodQuickSettings_selfHealsCorruptedKeysAndNonFiniteFloats() {
        val prefs = context.getSharedPreferences("aura_aod_quick_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("selectedTheme", "Cyber Noir")
            .putInt("lyricsFontSize", 42) // Wrong type -> ClassCastException on getFloat
            .putFloat("aodManualBrightness", Float.NaN) // Non-finite float
            .putString("isDynamicTheme", "corrupt_bool") // Wrong type -> ClassCastException on getBoolean
            .commit()

        val recovered = SessionStateStorage.loadAodQuickSettings(context)
        assertEquals("Cyber Noir", recovered.selectedTheme)
        assertEquals(22f, recovered.lyricsFontSize, 0.01f)
        assertEquals(0.15f, recovered.aodManualBrightness, 0.01f)
        assertTrue(recovered.isDynamicTheme)

        // Verify poisoned keys were deleted so corruption does not persist
        assertFalse(prefs.contains("lyricsFontSize"))
        assertFalse(prefs.contains("aodManualBrightness"))
        assertFalse(prefs.contains("isDynamicTheme"))
        assertTrue(prefs.contains("selectedTheme"))
    }

    @Test
    fun userSettingsEntity_sanitizedClampsNanInfinityOutOfBoundsAndBadHex() {
        val corrupted = UserSettingsEntity(
            id = 99,
            selectedTheme = "   ",
            selectedFont = "",
            overlayOpacity = Float.NaN,
            lyricsFontSize = Float.POSITIVE_INFINITY,
            overlayFontSize = -100f,
            aodManualBrightness = 50f,
            overlayHexColor = "not-a-hex"
        ).sanitized()

        assertEquals(0, corrupted.id)
        assertEquals("Obsidian Cyber", corrupted.selectedTheme)
        assertEquals("Outfit Geometric", corrupted.selectedFont)
        assertEquals(0.75f, corrupted.overlayOpacity, 0.001f)
        assertEquals(22f, corrupted.lyricsFontSize, 0.001f)
        assertEquals(12f, corrupted.overlayFontSize, 0.001f)
        assertEquals(1.0f, corrupted.aodManualBrightness, 0.001f)
        assertEquals("#00E5FF", corrupted.overlayHexColor)
    }

    @Test
    fun aesGcmEndpointVault_roundTripsWithoutJavaUtilBase64AndUnsealsEndpoints() {
        val secret = "https://lrclib.net/api/get?artist_name=Test&track_name=Song"
        val encrypted = AesGcmEndpointVault.encrypt(secret)
        assertTrue(encrypted.isNotBlank())
        assertEquals(secret, AesGcmEndpointVault.decrypt(encrypted))

        // Corrupt payload safely returns empty string without throwing
        assertEquals("", AesGcmEndpointVault.decrypt("!!!not-base64!!!"))
        assertEquals("", AesGcmEndpointVault.decrypt(""))

        // Verify sealed endpoints unseal properly on API 24+ pure-Kotlin Base64 path
        assertTrue(AesGcmEndpointVault.unseal(AesGcmEndpointVault.EndpointId.LRCLIB_GET).startsWith("https://"))
        assertTrue(AesGcmEndpointVault.unseal(AesGcmEndpointVault.EndpointId.ITUNES_SEARCH).startsWith("https://"))
    }

    @Test
    fun lyricsSyncRepository_autoEvictsCorruptedCachedRowOnRead() = runBlocking {
        val deletedKeys = mutableListOf<String>()
        val fakeDao = object : LyricsDao {
            private var cached: CachedLyricEntity? = CachedLyricEntity(
                songKey = "the local train - choo lo",
                artist = "The Local Train",
                title = "Choo Lo",
                timedLyricsRaw = "{corrupted_json_cache_row"
            )
            override fun getUserSettings(): Flow<UserSettingsEntity?> = flowOf(null)
            override suspend fun saveUserSettings(settings: UserSettingsEntity) {}
            override suspend fun getCachedLyrics(songKey: String): CachedLyricEntity? =
                cached?.takeIf { it.songKey == songKey }
            override suspend fun insertCachedLyrics(lyrics: CachedLyricEntity) {
                cached = lyrics
            }
            override suspend fun deleteCachedLyrics(songKey: String) {
                deletedKeys.add(songKey)
                if (cached?.songKey == songKey) cached = null
            }
            override suspend fun pruneOldCachedLyrics(thresholdMs: Long): Int = 0
            override suspend fun clearCachedLyrics() { cached = null }
            override fun getAllFavorites(): Flow<List<FavoriteSongEntity>> = flowOf(emptyList())
            override suspend fun getFavoriteSong(songId: String): FavoriteSongEntity? = null
            override fun isSongFavorite(songId: String): Flow<Boolean> = flowOf(false)
            override suspend fun insertFavorite(song: FavoriteSongEntity) {}
            override suspend fun deleteFavorite(songId: String) {}
        }

        val repo = LyricsSyncRepository(fakeDao)
        // Should detect corrupt cached row, delete it, and fall back to built-in catalog cleanly
        val lines = repo.getLyrics("The Local Train", "Choo Lo")
        assertTrue("Corrupt cache key must be evicted automatically", deletedKeys.contains("the local train - choo lo"))
        assertTrue("Repository must recover with valid lyrics after evicting corrupt cache", lines.isNotEmpty())
    }
}
