package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking

class SyncCoordinatorRetryTest {
    private fun createStore(): Pair<LocalMeetingStore, LocalMeetingRecord> {
        val directory = Files.createTempDirectory("sync-coordinator").toFile()
        val store = LocalMeetingStore(directory)
        val recordingKey = File(directory, "recording.m4a").absolutePath
        store.linkLiveSession(recordingKey, "session-1")
        val record = store.save(
            ownerId = "owner-1",
            title = "Offline meeting",
            transcript = "Final transcript",
            startedAt = "2026-12-02T10:00:00Z",
            endedAt = "2026-12-02T10:10:00Z",
            language = "en",
            recordingKey = recordingKey
        )
        return store to record
    }

    private class FakeBackend : OfflineTranscriptSyncBackend {
        var syncFailure: Exception? = null
        var markerFailure: Exception? = null
        var syncCalls = 0
        var markerCalls = 0

        override suspend fun savedUserId(): String = "owner-1"

        override suspend fun syncOfflineTranscript(
            eventId: String,
            title: String,
            startedAt: String,
            endedAt: String,
            transcript: String,
            language: String?
        ): OfflineTranscriptSyncResult {
            syncCalls++
            syncFailure?.let { throw it }
            return OfflineTranscriptSyncResult("meeting-1", "transcript-1")
        }

        override suspend fun markLiveSessionFinalTranscript(
            meetingId: String,
            sessionId: String,
            transcriptId: String
        ) {
            markerCalls++
            markerFailure?.let { throw it }
        }
    }

    @Test
    fun syncPersistsMeetingAndTranscriptThenMarksLiveSession() = runBlocking {
        val (store, record) = createStore()
        val backend = FakeBackend()

        val result = SyncCoordinator(backend, store).syncPending()

        assertEquals(1, result.synced)
        assertEquals(0, result.retryableFailures)
        assertEquals(1, backend.syncCalls)
        assertEquals(1, backend.markerCalls)
        assertTrue(store.pendingSync("owner-1").isEmpty())
        assertTrue(store.pendingLiveSessionMarkers("owner-1").isEmpty())
        assertEquals("meeting-1", store.find("owner-1", record.eventId)?.meetingId)
        assertEquals("transcript-1", store.find("owner-1", record.eventId)?.transcriptId)
    }

    @Test
    fun sessionStillClosingIsRetryableAndMarkerRemainsPending() = runBlocking {
        val (store, _) = createStore()
        val backend = FakeBackend().apply {
            markerFailure = HttpException(
                code = 409,
                message = "Live session is not closed yet.",
                apiCode = "LIVE_SESSION_NOT_CLOSED"
            )
        }
        val coordinator = SyncCoordinator(backend, store)

        val first = coordinator.syncPending()

        assertEquals(1, first.synced)
        assertEquals(1, first.retryableFailures)
        assertEquals(1, backend.markerCalls)
        assertEquals(1, store.pendingLiveSessionMarkers("owner-1").size)

        backend.markerFailure = null
        val second = coordinator.syncPending()

        assertEquals(0, second.synced)
        assertEquals(0, second.retryableFailures)
        assertEquals(2, backend.markerCalls)
        assertTrue(store.pendingLiveSessionMarkers("owner-1").isEmpty())
    }

    @Test
    fun transientOfflineSyncFailureKeepsTranscriptPendingForRetry() = runBlocking {
        val (store, record) = createStore()
        val backend = FakeBackend().apply {
            syncFailure = HttpException(503, "Temporarily unavailable.")
        }
        val coordinator = SyncCoordinator(backend, store)

        val first = coordinator.syncPending()

        assertEquals(0, first.synced)
        assertEquals(1, first.retryableFailures)
        assertEquals(1, store.pendingSync("owner-1").size)
        assertEquals(0, backend.markerCalls)

        backend.syncFailure = null
        val second = coordinator.syncPending()

        assertEquals(1, second.synced)
        assertEquals(0, second.retryableFailures)
        assertTrue(store.pendingSync("owner-1").isEmpty())
        assertEquals("transcript-1", store.find("owner-1", record.eventId)?.transcriptId)
        assertEquals(1, backend.markerCalls)
    }
}
