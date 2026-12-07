package com.saurabhtiwari.voicetranscriber

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingRecoveryStoreTest {
    @Test
    fun interruptedRecordingSurvivesStoreRecreationAndIsConsumedOnce() {
        val directory = Files.createTempDirectory("recording-recovery").toFile()
        try {
            val audio = File(directory, "recording.m4a").apply { writeBytes(ByteArray(2048)) }
            val marker = File(directory, "active.marker")
            RecordingRecoveryStore(marker).markStarted(audio, 123456L)

            val recovered = RecordingRecoveryStore(marker).takeInterrupted()
            assertEquals(audio.absolutePath, recovered?.audioFile?.absolutePath)
            assertEquals(123456L, recovered?.startedAtEpochMs)
            assertNull(RecordingRecoveryStore(marker).takeInterrupted())
            assertFalse(marker.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun missingOrEmptyAudioIsNotOfferedForRecovery() {
        val directory = Files.createTempDirectory("recording-recovery-missing").toFile()
        try {
            val marker = File(directory, "active.marker")
            val audio = File(directory, "missing.m4a")
            RecordingRecoveryStore(marker).markStarted(audio, 123L)
            assertNull(RecordingRecoveryStore(marker).takeInterrupted())
            assertFalse(marker.exists())

            audio.writeBytes(byteArrayOf())
            RecordingRecoveryStore(marker).markStarted(audio, 456L)
            assertNull(RecordingRecoveryStore(marker).takeInterrupted())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun normalStopCanClearMarkerWithoutDeletingAudio() {
        val directory = Files.createTempDirectory("recording-recovery-clear").toFile()
        try {
            val audio = File(directory, "recording.m4a").apply { writeBytes(ByteArray(2048)) }
            val marker = File(directory, "active.marker")
            val store = RecordingRecoveryStore(marker)
            store.markStarted(audio, 123L)
            store.clear()
            assertFalse(marker.exists())
            assertTrue(audio.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun malformedMarkerIsDiscardedSafely() {
        val directory = Files.createTempDirectory("recording-recovery-corrupt").toFile()
        try {
            val marker = File(directory, "active.marker").apply { writeText("not a marker") }
            assertNull(RecordingRecoveryStore(marker).takeInterrupted())
            assertFalse(marker.exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
