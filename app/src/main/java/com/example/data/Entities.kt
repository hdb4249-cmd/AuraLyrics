package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey val id: Int = 0,
    val selectedTheme: String = "Obsidian Cyber",
    val selectedFont: String = "Outfit Geometric",
    val isDynamicTheme: Boolean = true,
    val screenSaver: String = "Neon Audio Waveform",
    val lyricsLayout: String = "Vertical Scroll", // "Vertical Scroll", "Horizontal Single", "Vertical Traditional"
    val overlayOpacity: Float = 0.75f,
    val isPremium: Boolean = false, // Unlockable via viewing video ads or purchased lifetime premium
    val aodStyle: String = "Pixel Minimal",
    val isTouchLocked: Boolean = false,
    val lyricsFontSize: Float = 22f,
    val lyricsFontWeight: String = "Bold", // "Normal", "Medium", "SemiBold", "Bold", "ExtraBold", "Black"
    val showTranslation: Boolean = false,
    val showMeaning: Boolean = false,
    val showTranslationInAod: Boolean = false,
    val showMeaningInAod: Boolean = false,
    val isHapticEngineEnabled: Boolean = false,
    val displayStyle: String = "Simple",
    val overlayFontSize: Float = 22f,
    val overlayFontWeight: String = "Bold", // "Normal", "Medium", "SemiBold", "Bold", "ExtraBold", "Black"
    val overlayColorPalette: String = "Dynamic Neon", // "Dynamic Neon", "Solar Yellow", "Diamond White", "Cyber Cyan", "Electric Emerald", "Sunset Amber", "Hot Pink", "Monochrome Contrast"
    val overlayBackgroundStyle: String = "Frosted Glass", // "Frosted Glass", "Deep Obsidian", "High Contrast Outline", "Minimal Edge"
    val overlayShowShadow: Boolean = true,
    val keepScreenAwakeOnLyrics: Boolean = false,
    val isWordByWordSyncEnabled: Boolean = true,
    val lyricsDisplayStyle: String = "Spotlight",
    val floatingAlignment: String = "Center",
    val floatingLineMode: String = "MultiLine",
    val aodLyricsAlignment: String = "Center",
    val aodLyricsLineMode: String = "MonoLine",
    val aodBackgroundEffect: String = "Pulse",
    val panelBackgroundEffect: String = "Pulse",
    val isGhostLockEnabled: Boolean = true,
    val overlayHexColor: String = "#00E5FF",
    val aodBrightnessMode: String = "System Sync", // "System Sync", "Manual", "Auto Ambient"
    val aodManualBrightness: Float = 0.15f, // 0.01f to 1.0f
    val aodRespectBatterySaver: Boolean = false, // Disable AOD when battery saver is on (defaults to false so AOD is active)
    val aodRespectSystemAod: Boolean = true, // In sync with device AOD enable/disable config
    val aodForceWhenNoSystemAod: Boolean = true, // If device has no hardware/system AOD, allow in-app configuration
    val isAllCapsLyrics: Boolean = false // Render lyrics in ALL CAPS
)

@Entity(tableName = "cached_lyrics")
data class CachedLyricEntity(
    @PrimaryKey val songKey: String, // "artist - title" formatted
    val artist: String,
    val title: String,
    val timedLyricsRaw: String, // "timeMs|text" lines separated by newlines
    val cachedTime: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorite_songs")
data class FavoriteSongEntity(
    @PrimaryKey val songId: String, // "artist - title" lowercase
    val artist: String,
    val title: String,
    val timedLyricsRaw: String, // Full synced lyrics list serialzed offline
    val addedTime: Long = System.currentTimeMillis()
)
