package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2To6SearchAndEvidenceTest {
    private fun item(id: String, title: String, meetingId: String? = null) =
        RecordingItem(id, title, "completed", "local", "2026-11-01T10:00:00Z", meetingId, null)

    @Test
    fun historySearchTrimsQueryAndMatchesCaseInsensitively() {
        val rows = listOf(item("1", "Weekly Review"), item("2", "Sales Call"))
        assertEquals(listOf("1"), HistorySearch.filter(rows, "  weekly ", emptyMap(), emptySet()).map { it.id })
    }

    @Test
    fun historySearchCanMatchLocalTranscriptByMeetingId() {
        val row = item("local-1", "Imported audio", meetingId = "meeting-9")
        assertTrue(HistorySearch.matches(row, "renewal", mapOf("meeting-9" to "Renewal discussed"), emptySet()))
    }

    @Test
    fun historySearchRemoteMatchDoesNotRequireTranscriptOnDevice() {
        val row = item("local-1", "Imported audio", meetingId = "meeting-9")
        assertTrue(HistorySearch.matches(row, "customer phrase", emptyMap(), setOf("meeting-9")))
    }

    @Test
    fun historySearchDoesNotMatchAnotherMeetingTranscript() {
        val row = item("local-1", "Imported audio", meetingId = "meeting-9")
        assertFalse(HistorySearch.matches(row, "secret", mapOf("meeting-10" to "secret phrase"), emptySet()))
    }

    @Test
    fun ilikeEscapingNeutralizesWildcardsAndBackslashes() {
        assertEquals("a\\%b\\_c\\\\d", HistorySearch.escapeForIlike(" a%b_c\\d "))
    }

    @Test
    fun playbackSeekClampsBeforeStartAndAfterDuration() {
        assertEquals(0, Playback.seekTargetMs(0.2, 10_000))
        assertEquals(10_000, Playback.seekTargetMs(30.0, 10_000))
    }

    @Test
    fun playbackSeekHandlesNanAndUnknownDuration() {
        assertEquals(0, Playback.seekTargetMs(Double.NaN, 10_000))
        assertEquals(8_500, Playback.seekTargetMs(10.0, 0))
    }

    @Test
    fun activePlaybackIndexHandlesEmptyAndBoundaryPositions() {
        assertEquals(-1, Playback.activeIndex(emptyList(), 0))
        assertEquals(-1, Playback.activeIndex(listOf(1.0, 2.0), 999))
        assertEquals(0, Playback.activeIndex(listOf(1.0, 2.0), 1_000))
        assertEquals(1, Playback.activeIndex(listOf(1.0, 2.0), 2_000))
    }

    @Test
    fun transcriptFindIsCaseInsensitiveAndNonOverlapping() {
        assertEquals(listOf(0..2, 3..5), TranscriptFind.ranges("aaaAAA", "aaa"))
        assertTrue(TranscriptFind.ranges("hello", "  ").isEmpty())
    }

    @Test
    fun transcriptFindPreservesUnicodeSearch() {
        assertTrue(TranscriptFind.contains("आज की बैठक का सारांश", "बैठक"))
        assertEquals(listOf("आज की बैठक शुरू हुई।"), TranscriptFind.matchingSentences("आज की बैठक शुरू हुई। कल मिलेंगे।", "बैठक"))
    }

    @Test
    fun historySearchBlankQueryReturnsAllRows() {
        val rows = listOf(item("1", "Weekly Review"), item("2", "Sales Call"))
        assertEquals(rows, HistorySearch.filter(rows, "   ", emptyMap(), emptySet()))
        assertTrue(HistorySearch.matches(rows.first(), "", emptyMap(), emptySet()))
    }

    @Test
    fun historySearchSnippetAddsEllipsesAndNormalizesWhitespace() {
        val row = item("local-1", "Imported audio", meetingId = "meeting-9")
        val snippet = HistorySearch.snippet(
            row,
            "renewal",
            mapOf("meeting-9" to "Opening\n\nThe renewal is due next week. Closing."),
            radius = 8
        )
        assertEquals("…ng The renewal is due…", snippet)
    }

    @Test
    fun historySearchSnippetIsNullForTitleOnlyMatch() {
        val row = item("local-1", "Renewal review")
        assertEquals(null, HistorySearch.snippet(row, "renewal", emptyMap()))
    }

    @Test
    fun playbackSeekUsesCustomLeadInAndClampsNegativePositions() {
        assertEquals(7_000, Playback.seekTargetMs(10.0, 20_000, leadInMs = 3_000))
        assertEquals(0, Playback.seekTargetMs(0.5, 20_000, leadInMs = 3_000))
    }

    @Test
    fun activePlaybackIndexChoosesLastLineForDuplicateStartTimes() {
        assertEquals(2, Playback.activeIndex(listOf(1.0, 2.0, 2.0, 4.0), 2_000))
    }

    @Test
    fun transcriptFindSplitsOnNewlinesAndMultipleSentencePunctuation() {
        val text = "First line with renewal.\nSecond line! Third line? Renewal is here."
        assertEquals(
            listOf("First line with renewal.", "Renewal is here."),
            TranscriptFind.matchingSentences(text, "renewal")
        )
    }

}