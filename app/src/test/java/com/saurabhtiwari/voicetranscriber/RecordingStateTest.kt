package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingStateTest {
    @Test
    fun idleStateHasZeroElapsedTime() {
        assertEquals(0L, RecordingState().elapsedAt(50_000L))
    }

    @Test
    fun activeStateUsesMonotonicElapsedTime() {
        val state = RecordingState(active = true, accumulatedMs = 1_250L, resumedAtMs = 10_000L)
        assertEquals(3_750L, state.elapsedAt(12_500L))
    }

    @Test
    fun pausedStateDoesNotAccumulateWallTime() {
        val state = RecordingState(active = true, paused = true, accumulatedMs = 8_000L, resumedAtMs = 10_000L)
        assertEquals(8_000L, state.elapsedAt(90_000L))
    }

    @Test
    fun clockMovingBackwardsCannotProduceNegativeElapsedTime() {
        val state = RecordingState(active = true, accumulatedMs = 500L, resumedAtMs = 10_000L)
        assertEquals(500L, state.elapsedAt(9_000L))
    }

    @Test
    fun inactiveStateReturnsAccumulatedTimeEvenWhenResumeTimestampExists() {
        val state = RecordingState(active = false, paused = false, accumulatedMs = 4_200L, resumedAtMs = 1_000L)
        assertEquals(4_200L, state.elapsedAt(50_000L))
    }
}