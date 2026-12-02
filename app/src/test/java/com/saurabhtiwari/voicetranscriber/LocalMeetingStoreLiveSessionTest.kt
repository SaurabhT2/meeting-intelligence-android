package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalMeetingStoreLiveSessionTest {
    private val directory: File = Files.createTempDirectory("live-session-links").toFile()

    @Test
    fun sessionCreatedBeforeTranscriptIsPersistedAndRetriedUntilMarked() {
        val store = LocalMeetingStore(directory)
        val recordingKey = File(directory, "recording-1.m4a").absolutePath
        store.linkLiveSession(recordingKey, "session-1")

        val record = store.save(
            ownerId = "owner-1",
            title = "Meeting",
            transcript = "Final transcript",
            startedAt = "2026-12-02T10:00:00Z",
            endedAt = "2026-12-02T10:10:00Z",
            language = "en",
            recordingKey = recordingKey
        )

        assertEquals("session-1", record.liveSessionId)
        store.markSynced("owner-1", record.eventId, "meeting-1", "transcript-1")

        val restored = LocalMeetingStore(directory)
        val pending = restored.pendingLiveSessionMarkers("owner-1").single()
        assertEquals("meeting-1", pending.meetingId)
        assertEquals("transcript-1", pending.transcriptId)
        assertEquals("session-1", pending.liveSessionId)

        restored.markLiveSessionMarkerComplete("owner-1", record.eventId)
        assertTrue(LocalMeetingStore(directory).pendingLiveSessionMarkers("owner-1").isEmpty())
    }

    @Test
    fun sessionCreatedAfterTranscriptUpdatesPersistedRecord() {
        val store = LocalMeetingStore(directory)
        val recordingKey = File(directory, "recording-2.m4a").absolutePath
        val record = store.save(
            ownerId = "owner-1",
            title = "Offline meeting",
            transcript = "Transcript",
            startedAt = "2026-12-02T10:00:00Z",
            endedAt = "2026-12-02T10:10:00Z",
            language = null,
            recordingKey = recordingKey
        )
        store.markSynced("owner-1", record.eventId, "meeting-2", "transcript-2")

        store.linkLiveSession(recordingKey, "session-2")

        val pending = LocalMeetingStore(directory).pendingLiveSessionMarkers("owner-1").single()
        assertEquals("session-2", pending.liveSessionId)
        assertEquals("transcript-2", pending.transcriptId)
    }

    @Test
    fun pendingMarkersAreOwnerScopedAndRequireTranscriptSync() {
        val store = LocalMeetingStore(directory)
        val recordingKey = File(directory, "recording-3.m4a").absolutePath
        store.linkLiveSession(recordingKey, "session-3")
        val record = store.save(
            ownerId = "owner-1",
            title = "Meeting",
            transcript = "Transcript",
            startedAt = "2026-12-02T10:00:00Z",
            endedAt = "2026-12-02T10:10:00Z",
            language = null,
            recordingKey = recordingKey
        )

        assertTrue(store.pendingLiveSessionMarkers("owner-2").isEmpty())
        assertTrue(store.pendingLiveSessionMarkers("owner-1").isEmpty())
        store.markSynced("owner-1", record.eventId, "meeting-3", "transcript-3")
        assertEquals(1, store.pendingLiveSessionMarkers("owner-1").size)
        assertFalse(store.pendingLiveSessionMarkers("owner-2").any())
    }
}
