package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AuthProviderType(
    val providerId: String,
    val displayLabel: String
) {
    GOOGLE("google.com", "Google"),
    MICROSOFT("microsoft.com", "Microsoft"),
    FACEBOOK("facebook.com", "Facebook"),
    UNKNOWN("firebase", "Cloud Account");

    companion object {
        fun fromProviderId(id: String?): AuthProviderType {
            return entries.firstOrNull { it.providerId.equals(id, ignoreCase = true) } ?: UNKNOWN
        }
    }
}

data class AuthUserInfo(
    val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val providerType: AuthProviderType
)

@Keep
@IgnoreExtraProperties
data class UserAccount(
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val providerId: String = "google.com",
    val premiumActive: Boolean = false,
    val premiumTier: String = "free",
    val premiumSource: String = "none",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface AccountEntitlementState {
    data object SignedOut : AccountEntitlementState
    data object Loading : AccountEntitlementState
    data class Loaded(
        val account: UserAccount,
        val fromCache: Boolean = false
    ) : AccountEntitlementState
    data class Error(val message: String) : AccountEntitlementState
}

/**
 * Defines free vs Premium-locked features across AuraLyrics.
 */
object PremiumCatalog {
    const val FEATURE_DYNAMIC_THEME = "Dynamic Playlist Aesthetics"
    const val FEATURE_PREMIUM_THEMES = "Studio Color Presets"
    const val FEATURE_HAPTIC_ENGINE = "Haptic Line Transition Engine"
    const val FEATURE_LUXURY_VISUALIZERS = "Luxury Canvas & Stage Visualizers"
    const val FEATURE_OVERLAY_PRO = "Floating Overlay Pro & Ghost-Lock"
    const val FEATURE_WORD_BY_WORD = "Word-by-Word Karaoke Tracking"
    const val FEATURE_AOD_PRO_CLOCKS = "Premium AOD Clock Faces"

    private val FREE_THEMES = setOf("Obsidian Cyber", "Amethyst Waves")
    private val FREE_SAVERS = setOf("Neon Audio Waveform", "Purple Aurora Waves", "None")
    private val FREE_PANEL_EFFECTS = setOf("Pulse", "Wave", "None", "Sync with In-App", "OLED Black")
    private val FREE_AOD_CLOCKS = setOf("Pixel Minimal", "Glowing Ring", "Typographic Stack", "Disabled")
    private val FREE_OVERLAY_PALETTES = setOf("Diamond White", "Solar Yellow")

    fun isThemeFree(themeName: String): Boolean = themeName in FREE_THEMES

    fun isVisualizerFree(saverName: String): Boolean =
        FREE_SAVERS.any { it.equals(saverName, ignoreCase = true) }

    fun isPanelEffectFree(effectName: String): Boolean =
        FREE_PANEL_EFFECTS.any { it.equals(effectName, ignoreCase = true) }

    fun isAodEffectFree(effectName: String): Boolean =
        FREE_SAVERS.any { it.equals(effectName, ignoreCase = true) } ||
            FREE_PANEL_EFFECTS.any { it.equals(effectName, ignoreCase = true) }

    fun isAodClockFree(clockName: String): Boolean = clockName in FREE_AOD_CLOCKS

    fun isOverlayPaletteFree(paletteId: String): Boolean = paletteId in FREE_OVERLAY_PALETTES
}
