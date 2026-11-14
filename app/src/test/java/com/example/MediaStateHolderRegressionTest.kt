package com.example

import com.example.service.MediaStateHolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaStateHolderRegressionTest {

    @After
    fun tearDown() {
        MediaStateHolder.onRefreshSessionsAction = null
        MediaStateHolder.onSeekToAction = null
        MediaStateHolder.setPlaying(false)
    }

    @Test
    fun updateFromNotification_nearEnd_doesNotRecurseSynchronously() {
        var refreshCallCount = 0
        MediaStateHolder.onRefreshSessionsAction = {
            refreshCallCount++
            // Simulate re-entrant notification callback that previously triggered StackOverflowError
            if (refreshCallCount < 5) {
                MediaStateHolder.updateFromNotification(
                    title = "End Track",
                    artist = "Test Artist",
                    position = 179900L,
                    isPlaying = true,
                    receivedDuration = 180000L,
                    sourceApp = "TestPlayer"
                )
            }
        }

        MediaStateHolder.updateFromNotification(
            title = "End Track",
            artist = "Test Artist",
            position = 179900L,
            isPlaying = true,
            receivedDuration = 180000L,
            sourceApp = "TestPlayer"
        )

        // Synchronous updateFromNotification must NOT invoke onRefreshSessionsAction synchronously
        assertEquals(0, refreshCallCount)
        assertEquals("End Track", MediaStateHolder.currentTitle.value)
        assertFalse(MediaStateHolder.currentTitle.value.isBlank())
    }

    @Test
    fun triggerSeekTo_shieldsThrowingSessionCallbackAndClampsPosition() {
        MediaStateHolder.updateFromNotification(
            title = "Seek Track",
            artist = "Seek Artist",
            position = 10000L,
            isPlaying = true,
            receivedDuration = 120000L
        )
        MediaStateHolder.onSeekToAction = {
            throw IllegalStateException("MediaSession service disconnected")
        }

        // Must swallow session disconnect exception and clamp progress cleanly
        MediaStateHolder.triggerSeekTo(500000L)
        assertEquals(120000L, MediaStateHolder.playbackProgress.value)

        MediaStateHolder.triggerSeekTo(-1500L)
        assertEquals(0L, MediaStateHolder.playbackProgress.value)
    }
}
