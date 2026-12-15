package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.UserSettingsEntity
import com.example.firebase.AccountEntitlementState
import com.example.firebase.AuthProviderType
import com.example.firebase.PremiumCatalog
import com.example.firebase.UserAccount
import com.example.ui.LyricsViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PremiumAndEntitlementTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("lyrics_premium_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        if (FirebaseApp.getApps(app).isEmpty()) {
            FirebaseApp.initializeApp(
                app,
                FirebaseOptions.Builder()
                    .setApplicationId("1:369004933592:android:test")
                    .setApiKey("test-api-key")
                    .setProjectId("gen-lang-client-0728145388")
                    .build()
            )
        }
    }

    @After
    fun tearDown() {
        app.getSharedPreferences("lyrics_premium_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun premiumCatalog_enforcesFreeStartersAndLocksProPresets() {
        assertTrue(PremiumCatalog.isThemeFree("Obsidian Cyber"))
        assertTrue(PremiumCatalog.isThemeFree("Amethyst Waves"))
        assertFalse(PremiumCatalog.isThemeFree("Forest Sage"))
        assertFalse(PremiumCatalog.isThemeFree("Neo-Punk Dark"))
        assertFalse(PremiumCatalog.isThemeFree("Caramel Acoustic"))

        assertTrue(PremiumCatalog.isVisualizerFree("Neon Audio Waveform"))
        assertTrue(PremiumCatalog.isVisualizerFree("Purple Aurora Waves"))
        assertTrue(PremiumCatalog.isVisualizerFree("None"))
        assertFalse(PremiumCatalog.isVisualizerFree("Cosmic Space-Dust Particles"))
        assertFalse(PremiumCatalog.isVisualizerFree("Cyber Warp Grid"))

        assertTrue(PremiumCatalog.isPanelEffectFree("Pulse"))
        assertTrue(PremiumCatalog.isPanelEffectFree("Wave"))
        assertFalse(PremiumCatalog.isPanelEffectFree("Comets"))
        assertFalse(PremiumCatalog.isPanelEffectFree("Embers"))

        assertTrue(PremiumCatalog.isAodClockFree("Pixel Minimal"))
        assertTrue(PremiumCatalog.isAodClockFree("Glowing Ring"))
        assertTrue(PremiumCatalog.isAodClockFree("Typographic Stack"))
        assertFalse(PremiumCatalog.isAodClockFree("Cyber Deck"))
        assertFalse(PremiumCatalog.isAodClockFree("Celestial Orbit"))
        assertFalse(PremiumCatalog.isAodClockFree("Neon Horizon"))
        assertFalse(PremiumCatalog.isAodClockFree("Analog Time"))

        assertTrue(PremiumCatalog.isOverlayPaletteFree("Diamond White"))
        assertTrue(PremiumCatalog.isOverlayPaletteFree("Solar Yellow"))
        assertFalse(PremiumCatalog.isOverlayPaletteFree("Dynamic Neon"))
        assertFalse(PremiumCatalog.isOverlayPaletteFree("Custom Hex"))
    }

    @Test
    fun authProviderType_mapsGoogleMicrosoftFacebookAndFallback() {
        assertEquals(AuthProviderType.GOOGLE, AuthProviderType.fromProviderId("google.com"))
        assertEquals(AuthProviderType.MICROSOFT, AuthProviderType.fromProviderId("microsoft.com"))
        assertEquals(AuthProviderType.FACEBOOK, AuthProviderType.fromProviderId("facebook.com"))
        assertEquals(AuthProviderType.UNKNOWN, AuthProviderType.fromProviderId("other"))
        assertEquals(AuthProviderType.UNKNOWN, AuthProviderType.fromProviderId(null))
    }

    @Test
    fun userSettingsAndAccountDefaults_startNonPremium() {
        val defaults = UserSettingsEntity()
        assertFalse(defaults.isPremium)

        val account = UserAccount()
        assertFalse(account.premiumActive)
        assertEquals("free", account.premiumTier)
        assertEquals("none", account.premiumSource)
    }

    @Test
    fun lyricsViewModel_signedOutStartsLockedAndQaTestModeUnlocksAndPersists() {
        val mainLooper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val vm = LyricsViewModel(app)
        mainLooper.idle()

        assertEquals(AccountEntitlementState.SignedOut, vm.entitlementState.value)
        assertFalse(vm.isCloudPremium.value)
        assertFalse(vm.testPremiumOverride.value)
        assertFalse(vm.isPremiumActive.value)

        vm.setTestPremiumOverride(true)
        mainLooper.idle()
        assertTrue(vm.testPremiumOverride.value)
        assertTrue(vm.isPremiumActive.value)
        assertTrue(com.example.service.MediaStateHolder.isPremiumActive.value)

        val recreated = LyricsViewModel(app)
        mainLooper.idle()
        assertTrue(recreated.testPremiumOverride.value)
        assertTrue(recreated.isPremiumActive.value)

        recreated.setTestPremiumOverride(false)
        mainLooper.idle()
        assertFalse(recreated.testPremiumOverride.value)
        assertFalse(recreated.isPremiumActive.value)
        assertFalse(com.example.service.MediaStateHolder.isPremiumActive.value)
    }
}
