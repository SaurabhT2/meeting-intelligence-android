package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceProgressContractTest {
    @Test
    fun queuedProgressHasZeroPercentAndIsNotTerminal() {
        val progress = progressForStatus("queued", "2026-12-04T10:00:00Z")

        assertEquals("queued", progress.stage)
        assertEquals(0, progress.percent)
        assertEquals("2026-12-04T10:00:00Z", progress.heartbeatAt)
        assertFalse(progress.terminal)
    }

    @Test
    fun processingProgressDoesNotInventPercentage() {
        val progress = progressForStatus("processing", "2026-12-04T10:01:00Z")

        assertEquals("processing", progress.stage)
        assertEquals(null, progress.percent)
        assertFalse(progress.terminal)
    }

    @Test
    fun succeededProgressIsTerminalAndOneHundredPercent() {
        val progress = progressForStatus("succeeded", "2026-12-04T10:02:00Z")

        assertEquals("completed", progress.stage)
        assertEquals(100, progress.percent)
        assertTrue(progress.terminal)
    }
}
