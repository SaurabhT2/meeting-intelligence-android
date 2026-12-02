package com.saurabhtiwari.voicetranscriber

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecordingImportValidationTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun zeroByteImportIsRejectedAndDeleted() {
        val file = temporaryFolder.newFile("empty.m4a")

        val error = assertThrows(java.io.IOException::class.java) {
            requireNonEmptyImportedAudio(file)
        }

        assertEquals("The selected audio file is empty or unavailable.", error.message)
        assertFalse(file.exists())
    }

    @Test
    fun missingStagedImportIsRejected() {
        val file = File(temporaryFolder.root, "missing.m4a")

        assertThrows(java.io.IOException::class.java) {
            requireNonEmptyImportedAudio(file)
        }
        assertFalse(file.exists())
    }

    @Test
    fun nonEmptyStagedImportIsReturnedUnchanged() {
        val file = temporaryFolder.newFile("valid.m4a")
        file.writeBytes(byteArrayOf(0x01, 0x02, 0x03))

        assertSame(file, requireNonEmptyImportedAudio(file))
        assertEquals(3L, file.length())
    }
}