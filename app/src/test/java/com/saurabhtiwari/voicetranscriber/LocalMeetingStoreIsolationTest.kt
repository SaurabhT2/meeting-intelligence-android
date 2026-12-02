package com.saurabhtiwari.voicetranscriber

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class LocalMeetingStoreIsolationTest {
    @Test
    fun cachedLocalMeetingsRemainPartitionedWhenTheSignedInOwnerChanges() {
        val directory = Files.createTempDirectory("meeting-owner-isolation").toFile()
        try {
            val store = LocalMeetingStore(directory)
            val ownerA = store.save(
                ownerId = "user-a",
                title = "Owner A private meeting",
                transcript = "private transcript A",
                startedAt = "2026-11-30T10:00:00Z",
                endedAt = "2026-11-30T10:05:00Z",
                language = "en"
            )
            val ownerB = store.save(
                ownerId = "user-b",
                title = "Owner B private meeting",
                transcript = "private transcript B",
                startedAt = "2026-11-30T11:00:00Z",
                endedAt = "2026-11-30T11:05:00Z",
                language = "en"
            )

            // Load the shared in-memory cache as A before switching the caller to B.
            assertEquals("Owner A private meeting", store.list("user-a").single().title)
            assertEquals("Owner B private meeting", store.list("user-b").single().title)
            assertTrue(store.list("user-c").isEmpty())
            assertFalse(store.delete("user-b", ownerA.eventId))
            assertEquals(ownerA.eventId, store.find("user-a", ownerA.eventId)?.eventId)
            assertEquals(ownerB.eventId, store.find("user-b", ownerB.eventId)?.eventId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun pendingOfflineMeetingsAreReturnedInStableOldestFirstOrder() {
        val directory = Files.createTempDirectory("meeting-sync-order").toFile()
        try {
            val store = LocalMeetingStore(directory)
            val first = store.save("user-a", "First", "first transcript", "s1", "e1", "en")
            val second = store.save("user-a", "Second", "second transcript", "s2", "e2", "en")

            fun setCreatedAt(record: LocalMeetingRecord, createdAt: String) {
                val file = File(directory, record.eventId + ".json")
                file.writeText(JSONObject(file.readText()).put("created_at", createdAt).toString())
            }
            setCreatedAt(first, "2026-11-30T10:00:00Z")
            setCreatedAt(second, "2026-11-30T11:00:00Z")

            val reloaded = LocalMeetingStore(directory)
            assertEquals(
                listOf(first.eventId, second.eventId),
                reloaded.pendingSync("user-a").map { it.eventId }
            )
            assertTrue(reloaded.pendingSync("user-b").isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }
}
