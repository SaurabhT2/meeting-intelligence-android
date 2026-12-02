package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AudioLinkStoreSecurityTest {
    private val root = Files.createTempDirectory("audio-links").toFile()
    private val index = File(root, "links.json")
    private val recordings = File(root, "recordings").apply { mkdirs() }

    @Test
    fun validLinkPersistsAcrossStoreInstances() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("event-1"), "meeting_1.m4a")

        assertEquals("meeting_1.m4a", AudioLinkStore(index).find(AudioKeys.event("event-1")))
    }

    @Test
    fun pathTraversalAndAbsoluteNamesAreRejected() {
        val store = AudioLinkStore(index)
        store.link("event:traversal", "../private.m4a")
        store.link("event:absolute", File(root, "outside.m4a").absolutePath)
        store.link("event:blank", "   ")

        assertNull(store.find("event:traversal"))
        assertNull(store.find("event:absolute"))
        assertNull(store.find("event:blank"))
    }

    @Test
    fun unlinkingOneKeyDoesNotDeleteSharedAudioReference() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("event-1"), "shared.m4a")
        store.link(AudioKeys.meeting("meeting-1"), "shared.m4a")

        assertTrue(store.unlinkAndCollectOrphans(listOf(AudioKeys.event("event-1"))).isEmpty())
        assertEquals("shared.m4a", store.find(AudioKeys.meeting("meeting-1")))
    }

    @Test
    fun unlinkingLastReferenceReturnsOneOrphan() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("event-1"), "orphan.m4a")

        assertEquals(
            listOf("orphan.m4a"),
            store.unlinkAndCollectOrphans(listOf(AudioKeys.event("event-1"), AudioKeys.meeting("missing")))
        )
        assertNull(store.find(AudioKeys.event("event-1")))
    }

    @Test
    fun resolveReturnsOnlyExistingNonEmptyFilesInsideRecordingsDirectory() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("good"), "good.m4a")
        store.link(AudioKeys.event("empty"), "empty.m4a")
        File(recordings, "good.m4a").writeBytes(byteArrayOf(1, 2, 3))
        File(recordings, "empty.m4a").createNewFile()

        assertEquals(File(recordings, "good.m4a"), store.resolve(recordings, listOf(AudioKeys.event("good"))))
        assertNull(store.resolve(recordings, listOf(AudioKeys.event("empty"))))
        assertNull(store.resolve(recordings, emptyList(), "../outside.m4a"))
    }

    @Test
    fun unlinkFileRemovesEveryReferenceToDeletedAudio() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("one"), "gone.m4a")
        store.link(AudioKeys.meeting("two"), "gone.m4a")

        store.unlinkFile("gone.m4a")

        assertNull(store.find(AudioKeys.event("one")))
        assertNull(store.find(AudioKeys.meeting("two")))
    }

    @Test
    fun corruptIndexIsQuarantinedAndDoesNotCrashLookup() {
        index.writeText("{not-json")
        assertNull(AudioLinkStore(index).find("event:any"))
        assertTrue(File(root, "links.json.corrupt").exists())
    }

    @Test
    fun persistedTraversalValuesAreIgnoredDuringLoad() {
        index.writeText("""{"event:bad":"../outside.m4a","event:good":"good.m4a"}""")
        val store = AudioLinkStore(index)

        assertNull(store.find("event:bad"))
        assertEquals("good.m4a", store.find("event:good"))
    }

    @Test
    fun resolveTriesKeysInOrderAndSkipsMissingFiles() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("first"), "missing.m4a")
        store.link(AudioKeys.meeting("second"), "second.m4a")
        File(recordings, "second.m4a").writeBytes(byteArrayOf(4, 5, 6))

        assertEquals(
            File(recordings, "second.m4a"),
            store.resolve(recordings, listOf(AudioKeys.event("first"), AudioKeys.meeting("second")))
        )
    }

    @Test
    fun resolveFallsBackToLegacyTitleHint() {
        val store = AudioLinkStore(index)
        File(recordings, "legacy.m4a").writeBytes(byteArrayOf(1))

        assertEquals(File(recordings, "legacy.m4a"), store.resolve(recordings, emptyList(), "legacy.m4a"))
    }

    @Test
    fun linkingSameKeyReplacesPreviousAudioName() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("event-1"), "old.m4a")
        store.link(AudioKeys.event("event-1"), "new.m4a")

        assertEquals("new.m4a", store.find(AudioKeys.event("event-1")))
    }

    @Test
    fun orphanCollectionDeduplicatesSameFileReferencedByMultipleRemovedKeys() {
        val store = AudioLinkStore(index)
        store.link(AudioKeys.event("one"), "shared.m4a")
        store.link(AudioKeys.meeting("two"), "shared.m4a")

        assertEquals(
            listOf("shared.m4a"),
            store.unlinkAndCollectOrphans(listOf(AudioKeys.event("one"), AudioKeys.meeting("two")))
        )
    }

}