package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaUtilsTest {
    @Test
    fun providerAudioMimeTypeTakesPrecedenceOverMisleadingExtension() {
        assertEquals("audio/ogg; codecs=opus", resolveAudioContentType("Audio/OGG; codecs=opus", "recording.txt"))
        assertEquals("audio/mpeg", resolveAudioContentType("audio/mpeg", "meeting.wav"))
    }

    @Test
    fun supportedAudioExtensionsResolveCaseInsensitively() {
        val expected = mapOf(
            "meeting.MP3" to "audio/mpeg",
            "meeting.mp4" to "audio/mp4",
            "meeting.M4A" to "audio/mp4",
            "meeting.wav" to "audio/wav",
            "meeting.webm" to "audio/webm",
            "meeting.ogg" to "audio/ogg",
            "meeting.flac" to "audio/flac",
            "meeting.aac" to "audio/aac",
            "meeting.3GP" to "audio/3gpp"
        )
        expected.forEach { (name, mime) ->
            assertEquals(name, mime, resolveAudioContentType(null, name))
        }
    }

    @Test
    fun nonAudioProviderTypeFallsBackToKnownAudioExtension() {
        assertEquals("audio/mpeg", resolveAudioContentType("application/octet-stream", "voice.mp3"))
        assertEquals("audio/wav", resolveAudioContentType("image/jpeg", "voice.wav"))
    }

    @Test
    fun unknownOrMissingExtensionRemainsGenericBinary() {
        assertEquals("application/octet-stream", resolveAudioContentType(null, "recording.bin"))
        assertEquals("application/octet-stream", resolveAudioContentType("application/pdf", "recording"))
    }
}