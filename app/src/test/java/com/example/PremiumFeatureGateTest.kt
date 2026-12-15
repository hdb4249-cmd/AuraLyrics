package com.example

import android.app.Application
import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.LyricsViewModel
import com.example.ui.components.PremiumFeatureGate
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PremiumFeatureGateTest {

    @get:Rule
    val composeTestRule = createComposeRule()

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
    fun premiumFeatureGate_whenUnlocked_rendersContentWithoutOverlay() {
        var clicked = false

        composeTestRule.setContent {
            PremiumFeatureGate(
                isAuthenticated = true,
                isSubscribed = true,
                onSubscribeClick = { clicked = true }
            ) {
                Text("Secret Pro Waveform Configurator")
            }
        }

        // Inner content should be visible
        composeTestRule.onNodeWithText("Secret Pro Waveform Configurator").assertIsDisplayed()

        // Overlay and Subscribe button must NOT exist
        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("subscribe_now_button").assertDoesNotExist()
        composeTestRule.onNodeWithText("Unlock Premium").assertDoesNotExist()
    }

    @Test
    fun premiumFeatureGate_whenNotAuthenticated_displaysUnlockOverlayAndSubscribeButton() {
        var clicked = false

        composeTestRule.setContent {
            PremiumFeatureGate(
                isAuthenticated = false,
                isSubscribed = false,
                onSubscribeClick = { clicked = true },
                title = "Unlock Premium",
                featureBadge = "STUDIO PRO"
            ) {
                Text("Gated Pro Feature Body")
            }
        }

        // 'Unlock Premium' heading and 'Subscribe Now' button must be present and displayed
        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("unlock_premium_title").assertIsDisplayed()
        composeTestRule.onNodeWithText("Unlock Premium").assertIsDisplayed()
        composeTestRule.onNodeWithText("STUDIO PRO").assertIsDisplayed()

        val subscribeButton = composeTestRule.onNodeWithTag("subscribe_now_button")
        subscribeButton.assertIsDisplayed()
        subscribeButton.assertHasClickAction()

        // Clicking 'Subscribe Now' triggers the callback
        subscribeButton.performClick()
        assertTrue("onSubscribeClick should have been invoked", clicked)
    }

    @Test
    fun premiumFeatureGate_whenAuthenticatedButLacksSubscription_displaysUnlockOverlay() {
        var clicked = false

        composeTestRule.setContent {
            PremiumFeatureGate(
                isAuthenticated = true,
                isSubscribed = false,
                onSubscribeClick = { clicked = true }
            ) {
                Text("Exclusive Karaoke Word Sync")
            }
        }

        // Must display overlay and Subscribe Now button
        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("subscribe_now_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("subscribe_now_button").performClick()
        assertTrue(clicked)
    }

    @Test
    fun premiumFeatureGate_convenienceOverload_withIsUnlockedBoolean() {
        composeTestRule.setContent {
            PremiumFeatureGate(
                isUnlocked = false,
                onSubscribeClick = {}
            ) {
                Text("Blocked Feature Content")
            }
        }

        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithText("Subscribe Now").assertIsDisplayed()
    }

    @Test
    fun premiumFeatureGate_withViewModel_unlocksWhenQaTestModeEnabled() {
        val vm = LyricsViewModel(app)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        var subscribeClickedCount = 0

        composeTestRule.setContent {
            PremiumFeatureGate(
                viewModel = vm,
                onSubscribeClick = { subscribeClickedCount++ }
            ) {
                Text("ViewModel Protected Canvas")
            }
        }

        // Initially signed out and not subscribed -> overlay displayed
        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("subscribe_now_button").assertIsDisplayed()

        // Tap Subscribe Now
        composeTestRule.onNodeWithTag("subscribe_now_button").performClick()
        assertEquals(1, subscribeClickedCount)

        // Enable QA Test mode in ViewModel
        vm.setTestPremiumOverride(true)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // Wait for composition to update
        composeTestRule.waitForIdle()

        // Now that ViewModel is in test/pro mode, overlay disappears and content is accessible
        composeTestRule.onNodeWithText("ViewModel Protected Canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("premium_feature_gate_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithTag("subscribe_now_button").assertDoesNotExist()
    }
}
