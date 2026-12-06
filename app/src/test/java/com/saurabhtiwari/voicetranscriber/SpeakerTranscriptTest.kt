package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTranscriptTest {
    @Test
    fun wordTimingAndConfidenceSurviveAdjacentSpeakerTurnMerging() {
        val segments = JSONArray(
            """[
                {
                    "start": 0.0, "end": 0.8, "text": "hello",
                    "speaker_id": "speaker_1",
                    "words": [{"word": "hello", "start": 0.1, "end": 0.4, "probability": 0.97}]
                },
                {
                    "start": 0.8, "end": 1.4, "text": "world",
                    "speaker_id": "speaker_1",
                    "words": [{"word": "world", "start": 0.9, "end": 1.2}]
                }
            ]"""
        )
        val speakers = JSONArray(
            """[{"speaker_id":"speaker_1","label":"Speaker 1","speaking_seconds":1.4}]"""
        )

        val transcript = SpeakerTranscripts.build(segments, speakers)

        assertTrue(transcript.hasSpeakers)
        assertEquals(1, transcript.turns.size)
        assertEquals("hello world", transcript.turns[0].text)
        assertEquals(
            listOf(
                TranscriptWord("hello", 0.1, 0.4, 0.97),
                TranscriptWord("world", 0.9, 1.2, null)
            ),
            transcript.turns[0].words
        )
    }

    @Test
    fun wordDetailsAreAvailableForPlainTranscriptsWithoutSpeakerLabels() {
        val segments = JSONArray(
            """[{
                "start": 2.0, "end": 3.0, "text": "next step",
                "words": [
                    {"word": "next", "start": 2.1, "end": 2.4, "probability": 1.2},
                    {"word": "step", "start": 2.5, "end": 2.9, "probability": -0.2}
                ]
            }]"""
        )

        val lines = SpeakerTranscripts.segmentLines(segments)

        assertEquals(1, lines.size)
        assertTrue(lines[0].speakerId == null)
        assertEquals(1.0, lines[0].words[0].probability!!, 0.0)
        assertEquals(0.0, lines[0].words[1].probability!!, 0.0)
        assertEquals("00:02.100", SpeakerTranscripts.formatWordTimestamp(lines[0].words[0].startSeconds))
    }

    @Test
    fun missingWordConfidenceRemainsUnknownRatherThanInvented() {
        val segments = JSONArray(
            """[{
                "start": 0.0, "end": 1.0, "text": "unknown",
                "words": [{"word": "unknown", "start": 0.2, "end": 0.7}]
            }]"""
        )

        val word = SpeakerTranscripts.segmentLines(segments).single().words.single()

        assertEquals(null, word.probability)
    }
}
