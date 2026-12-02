package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceModelsTest {
    @Test
    fun unknownFutureJobStatusesNeverAppearAsSuccess() {
        assertEquals("unknown", normalizeTranscriptionJobStatus("future_backend_state"))
        assertEquals("unknown", normalizeTranscriptionJobStatus(null))
        assertEquals("unknown", normalizeTranscriptionJobStatus("  "))
    }

    @Test
    fun knownTranscriptionJobStatusesArePreserved() {
        assertEquals("queued", normalizeTranscriptionJobStatus("queued"))
        assertEquals("processing", normalizeTranscriptionJobStatus("processing"))
        assertEquals("succeeded", normalizeTranscriptionJobStatus("succeeded"))
        assertEquals("failed", normalizeTranscriptionJobStatus("failed"))
        assertEquals("cancelled", normalizeTranscriptionJobStatus("cancelled"))
    }
}