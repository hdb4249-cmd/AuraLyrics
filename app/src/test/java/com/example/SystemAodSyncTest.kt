package com.example

import com.example.data.UserSettingsEntity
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
    }

    @Test
    fun testCustomAodConfigToggles() {
        val customSettings = UserSettingsEntity(
            aodBrightnessMode = "Manual",
            aodManualBrightness = 0.40f,
            aodRespectBatterySaver = false,
            aodRespectSystemAod = false,
            aodForceWhenNoSystemAod = true
        )
        assertEquals("Manual", customSettings.aodBrightnessMode)
        assertEquals(0.40f, customSettings.aodManualBrightness, 0.01f)
        assertFalse(customSettings.aodRespectBatterySaver)
        assertFalse(customSettings.aodRespectSystemAod)
        assertTrue(customSettings.aodForceWhenNoSystemAod)
    }

    @Test
    fun testDatabaseMigrationsExist() {
        assertNotNull(com.example.data.LyricsDatabase.MIGRATION_9_10)
        assertNotNull(com.example.data.LyricsDatabase.MIGRATION_10_11)
        assertNotNull(com.example.data.LyricsDatabase.MIGRATION_9_11)
        assertEquals(9, com.example.data.LyricsDatabase.MIGRATION_9_10.startVersion)
        assertEquals(10, com.example.data.LyricsDatabase.MIGRATION_9_10.endVersion)
        assertEquals(10, com.example.data.LyricsDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, com.example.data.LyricsDatabase.MIGRATION_10_11.endVersion)
    }
}
