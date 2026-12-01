package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeakersUnavailableNoticeTest {
    private val turn = TranscriptTurn(speakerId = null, label = null, colorIndex = -1, startSeconds = 0.0, text = "hi")

    @Test
    fun noticeShownWhenLinesHaveNoSpeakers() {
        assertEquals(DisplayTranscript.SPEAKERS_UNAVAILABLE_MESSAGE, DisplayTranscript(listOf(turn), emptyList()).speakersUnavailableNotice)
    }

    @Test
    fun noNoticeForEmptyTranscript() {
        assertNull(DisplayTranscript(emptyList(), emptyList()).speakersUnavailableNotice)
    }
}
