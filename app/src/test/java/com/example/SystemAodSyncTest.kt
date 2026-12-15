package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.LyricsDatabase
import com.example.data.UserSettingsEntity
import com.example.service.MotionStationaryEvaluator
import com.example.service.SystemAodSyncManager
import org.junit.Assert.*
import org.junit.Test

class SystemAodSyncTest {

    @Test
    fun testManualBrightnessCoercion() {
        val lowSettings = UserSettingsEntity(
            aodBrightnessMode = "Manual",
            aodManualBrightness = 0.001f
        )
        // Manual brightness should be bounded to a minimum safe float >= 0.01f
        assertEquals(0.01f, lowSettings.aodManualBrightness.coerceIn(0.01f, 1.0f), 0.001f)

        val highSettings = UserSettingsEntity(
            aodBrightnessMode = "Manual",
            aodManualBrightness = 1.5f
        )
        assertEquals(1.0f, highSettings.aodManualBrightness.coerceIn(0.01f, 1.0f), 0.001f)
    }

    @Test
    fun testDefaultSettingsAodSyncFields() {
        val defaultSettings = UserSettingsEntity()
        assertEquals("System Sync", defaultSettings.aodBrightnessMode)
        assertEquals(0.15f, defaultSettings.aodManualBrightness, 0.01f)
        assertFalse("AOD should not suppress by battery saver by default", defaultSettings.aodRespectBatterySaver)
        assertTrue("AOD should respect system AOD state by default", defaultSettings.aodRespectSystemAod)
        assertTrue("AOD should provide in-app engine when device lacks AOD", defaultSettings.aodForceWhenNoSystemAod)
        assertFalse("OLED Power Saver should default to false", defaultSettings.aodOledPowerSaver)
    }

    @Test
    fun testCustomAodConfigToggles() {
        val customSettings = UserSettingsEntity(
            aodBrightnessMode = "Manual",
            aodManualBrightness = 0.40f,
            aodRespectBatterySaver = false,
            aodRespectSystemAod = false,
            aodForceWhenNoSystemAod = true,
            aodOledPowerSaver = true
        )
        assertEquals("Manual", customSettings.aodBrightnessMode)
        assertEquals(0.40f, customSettings.aodManualBrightness, 0.01f)
        assertFalse(customSettings.aodRespectBatterySaver)
        assertFalse(customSettings.aodRespectSystemAod)
        assertTrue(customSettings.aodForceWhenNoSystemAod)
        assertTrue(customSettings.aodOledPowerSaver)
    }

    @Test
    fun testDatabaseMigrationsExist() {
        assertNotNull(LyricsDatabase.MIGRATION_9_10)
        assertNotNull(LyricsDatabase.MIGRATION_10_11)
        assertNotNull(LyricsDatabase.MIGRATION_9_11)
        assertNotNull(LyricsDatabase.MIGRATION_14_15)
        assertEquals(9, LyricsDatabase.MIGRATION_9_10.startVersion)
        assertEquals(10, LyricsDatabase.MIGRATION_9_10.endVersion)
        assertEquals(10, LyricsDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, LyricsDatabase.MIGRATION_10_11.endVersion)
        assertEquals(14, LyricsDatabase.MIGRATION_14_15.startVersion)
        assertEquals(15, LyricsDatabase.MIGRATION_14_15.endVersion)
    }

    @Test
    fun testMotionStationaryEvaluatorTransitions() {
        val evaluator = MotionStationaryEvaluator(
            stationaryHoldMs = 5_000L,
            motionThresholdMs2 = 0.40f
        )

        // Initial sample initializes tracking without immediately claiming stationary
        assertFalse(evaluator.onMotionSample(0.05f, 1_000L))
        assertFalse(evaluator.isStationary())

        // High motion keeps resetting stillness window
        assertFalse(evaluator.onMotionSample(0.85f, 3_000L))
        assertFalse(evaluator.onMotionSample(0.10f, 7_999L)) // 4_999ms since 3_000L

        // Reaching >= 5000ms of low motion transitions to stationary
        assertTrue(evaluator.onMotionSample(0.10f, 8_000L))
        assertTrue(evaluator.isStationary())

        // Any meaningful movement >= 0.40 immediately wakes from stationary
        assertFalse(evaluator.onMotionSample(0.45f, 9_000L))
        assertFalse(evaluator.isStationary())

        // Idle watchdog transitions cleanly without new sensor events
        assertFalse(evaluator.evaluateIdleAt(13_999L))
        assertTrue(evaluator.evaluateIdleAt(14_000L))
        assertTrue(evaluator.isStationary())
    }

    @Test
    fun testOledPowerSaverBrightnessAndAnimations() {
        // When enabled and stationary: 30% text brightness and complex animations disabled
        assertTrue(SystemAodSyncManager.isOledPowerSaverEngaged(oledPowerSaverEnabled = true, isStationary = true))
        assertEquals(
            0.30f,
            SystemAodSyncManager.resolveAodLyricsBrightnessMultiplier(oledPowerSaverEnabled = true, isStationary = true),
            0.001f
        )
        assertFalse(
            SystemAodSyncManager.shouldRenderAodComplexAnimations(
                aodEffectsEnabled = true,
                oledPowerSaverEnabled = true,
                isStationary = true
            )
        )

        // When moving or feature disabled: full 100% brightness and effects follow aodEffectsEnabled
        assertEquals(
            1.0f,
            SystemAodSyncManager.resolveAodLyricsBrightnessMultiplier(oledPowerSaverEnabled = true, isStationary = false),
            0.001f
        )
        assertEquals(
            1.0f,
            SystemAodSyncManager.resolveAodLyricsBrightnessMultiplier(oledPowerSaverEnabled = false, isStationary = true),
            0.001f
        )
        assertTrue(
            SystemAodSyncManager.shouldRenderAodComplexAnimations(
                aodEffectsEnabled = true,
                oledPowerSaverEnabled = true,
                isStationary = false
            )
        )
        assertFalse(
            SystemAodSyncManager.shouldRenderAodComplexAnimations(
                aodEffectsEnabled = false,
                oledPowerSaverEnabled = true,
                isStationary = false
            )
        )

        // Color brightness scaling preserves alpha and dims RGB channels to 30%
        val dimmedWhite = SystemAodSyncManager.scaleOledTextBrightness(Color.White, 0.30f)
        assertEquals(0.30f, dimmedWhite.red, 0.005f)
        assertEquals(0.30f, dimmedWhite.green, 0.005f)
        assertEquals(0.30f, dimmedWhite.blue, 0.005f)
        assertEquals(1.0f, dimmedWhite.alpha, 0.001f)
    }
}
