package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AudioImportContractTest {
    @Test
    fun resolvesProviderAudioMimeType() {
        assertEquals("audio/x-custom", resolveAudioContentType("Audio/X-Custom", "recording.bin"))
    }

    @Test
    fun fallsBackToSupportedAudioExtensionsWhenProviderMimeIsMissingOrGeneric() {
        assertEquals("audio/mpeg", resolveAudioContentType(null, "voice.MP3"))
        assertEquals("audio/mp4", resolveAudioContentType("application/octet-stream", "meeting.m4a"))
        assertEquals("audio/wav", resolveAudioContentType("application/octet-stream", "meeting.wav"))
        assertEquals("audio/webm", resolveAudioContentType(null, "meeting.webm"))
        assertEquals("audio/flac", resolveAudioContentType(null, "meeting.flac"))
    }

    @Test
    fun unsupportedExtensionRemainsGeneric() {
        assertEquals("application/octet-stream", resolveAudioContentType(null, "document.pdf"))
    }

    @Test
    fun acceptsExactlyFiftyMebibytes() {
        validateAudioUploadSize(50L * 1024L * 1024L)
    }

    @Test
    fun rejectsFilesLargerThanFiftyMebibytes() {
        assertThrows(IllegalArgumentException::class.java) {
            validateAudioUploadSize(50L * 1024L * 1024L + 1L)
        }
    }

    @Test
    fun rejectsNegativeFileSizes() {
        assertThrows(IllegalArgumentException::class.java) {
            validateAudioUploadSize(-1L)
        }
    }
}
