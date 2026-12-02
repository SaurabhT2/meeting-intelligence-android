package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTranscriptEdgeCasesTest {
    private fun segment(start: Any?, end: Any?, text: String, speaker: String? = null) =
        JSONObject().put("start", start ?: JSONObject.NULL)
            .put("end", end ?: JSONObject.NULL)
            .put("text", text)
            .put("speaker_id", speaker ?: JSONObject.NULL)

    @Test
    fun consecutiveSegmentsFromSameSpeakerMergeWithoutLosingFirstTimestamp() {
        val segments = JSONArray()
            .put(segment(0.0, 1.0, "Good morning", "speaker_1"))
            .put(segment(1.0, 2.5, "everyone", "speaker_1"))
        val result = SpeakerTranscripts.build(segments, JSONArray())
        assertEquals(1, result.turns.size)
        assertEquals("Good morning everyone", result.turns.single().text)
        assertEquals(0.0, result.turns.single().startSeconds, 0.0)
    }

    @Test
    fun speakerChangeCreatesNewTurnEvenWhenTimestampsTouch() {
        val segments = JSONArray()
            .put(segment(0.0, 1.0, "Question", "speaker_1"))
            .put(segment(1.0, 2.0, "Answer", "speaker_2"))
        val result = SpeakerTranscripts.build(segments, JSONArray())
        assertEquals(listOf("Question", "Answer"), result.turns.map { it.text })
        assertEquals(listOf(0, 1), result.turns.map { it.colorIndex })
    }

    @Test
    fun colorOrderFollowsFirstAppearanceRatherThanSpeakerArrayOrder() {
        val speakers = JSONArray()
            .put(JSONObject().put("speaker_id", "speaker_2").put("label", "Second"))
            .put(JSONObject().put("speaker_id", "speaker_1").put("label", "First"))
        val segments = JSONArray()
            .put(segment(0.0, 1.0, "A", "speaker_1"))
            .put(segment(1.0, 2.0, "B", "speaker_2"))
        val result = SpeakerTranscripts.build(segments, speakers)
        assertEquals(listOf("speaker_1", "speaker_2"), result.speakers.map { it.speakerId })
        assertEquals(listOf(0, 1), result.speakers.map { it.colorIndex })
    }

    @Test
    fun unknownSpeakerReceivesStableFallbackLabel() {
        val segments = JSONArray().put(segment(0.0, 1.0, "Hello", "speaker_7"))
        val result = SpeakerTranscripts.build(segments, JSONArray())
        assertEquals("Speaker 7", result.turns.single().label)
        assertEquals("Speaker 7", result.speakers.single().label)
    }

    @Test
    fun customSpeakerIdIsPreservedAsFallbackLabel() {
        val segments = JSONArray().put(segment(0.0, 1.0, "Hello", "host"))
        assertEquals("host", SpeakerTranscripts.build(segments, JSONArray()).speakers.single().label)
    }

    @Test
    fun negativeAndReversedTimesAreClamped() {
        val segments = JSONArray()
            .put(segment(-5.0, -2.0, "Before zero", "speaker_1"))
            .put(segment(4.0, 2.0, "Reversed", "speaker_2"))
        val result = SpeakerTranscripts.build(segments, JSONArray())
        assertEquals(0.0, result.turns[0].startSeconds, 0.0)
        assertEquals(4.0, result.turns[1].startSeconds, 0.0)
        assertEquals(0.0, result.speakers[1].seconds, 0.0)
        assertEquals(0.0, result.speakers[0].seconds, 0.0)
    }

    @Test
    fun blankAndMalformedSegmentsAreSkipped() {
        val segments = JSONArray()
            .put(JSONObject.NULL)
            .put(segment(0.0, 1.0, "   ", "speaker_1"))
            .put(segment(2.0, 3.0, "Valid", "speaker_2"))
        val result = SpeakerTranscripts.build(segments, JSONArray())
        assertEquals(1, result.turns.size)
        assertEquals("Valid", result.turns.single().text)
    }

    @Test
    fun speakerReportedDurationsTakePrecedenceOverComputedDurations() {
        val speakers = JSONArray().put(
            JSONObject().put("speaker_id", "speaker_1").put("label", "A").put("speaking_seconds", 12.5)
        )
        val segments = JSONArray().put(segment(0.0, 1.0, "One", "speaker_1"))
        assertEquals(12.5, SpeakerTranscripts.build(segments, speakers).speakers.single().seconds, 0.0)
    }

    @Test
    fun nonPositiveReportedDurationFallsBackToSegmentDuration() {
        val speakers = JSONArray().put(
            JSONObject().put("speaker_id", "speaker_1").put("speaking_seconds", 0.0)
        )
        val segments = JSONArray().put(segment(2.0, 5.5, "One", "speaker_1"))
        assertEquals(3.5, SpeakerTranscripts.build(segments, speakers).speakers.single().seconds, 0.0)
    }

    @Test
    fun speakerSharesSumToOneWhenThereIsAttributedSpeech() {
        val speakers = JSONArray()
            .put(JSONObject().put("speaker_id", "speaker_1").put("speaking_seconds", 2.0))
            .put(JSONObject().put("speaker_id", "speaker_2").put("speaking_seconds", 3.0))
        val result = SpeakerTranscripts.build(JSONArray(), speakers)
        assertEquals(1.0, result.speakers.sumOf { it.share }, 1e-9)
        assertEquals(0.4, result.speakers[0].share, 1e-9)
        assertEquals(0.6, result.speakers[1].share, 1e-9)
    }

    @Test
    fun zeroDurationSpeakersHaveZeroShareInsteadOfNan() {
        val speakers = JSONArray().put(JSONObject().put("speaker_id", "speaker_1").put("speaking_seconds", 0.0))
        val result = SpeakerTranscripts.build(JSONArray(), speakers)
        assertEquals(0.0, result.speakers.single().share, 0.0)
        assertFalse(result.speakers.single().share.isNaN())
    }

    @Test
    fun timestampFormattingHandlesNegativeAndHourBoundaries() {
        assertEquals("0:00", SpeakerTranscripts.formatTimestamp(-1.0))
        assertEquals("59:59", SpeakerTranscripts.formatTimestamp(3_599.9))
        assertEquals("1:00:00", SpeakerTranscripts.formatTimestamp(3_600.0))
        assertEquals("1:02:05", SpeakerTranscripts.formatTimestamp(3_725.0))
    }

    @Test
    fun segmentLinesKeepEachSegmentSeparateWithoutSpeakerAttribution() {
        val segments = JSONArray()
            .put(segment(1.5, 2.5, "First", "speaker_1"))
            .put(segment(2.5, 3.5, "Second", "speaker_1"))
        val lines = SpeakerTranscripts.segmentLines(segments)
        assertEquals(listOf("First", "Second"), lines.map { it.text })
        assertTrue(lines.all { it.speakerId == null && it.label == null && it.colorIndex == -1 })
    }
}