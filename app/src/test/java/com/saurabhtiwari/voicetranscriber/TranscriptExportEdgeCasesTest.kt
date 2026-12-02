package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptExportEdgeCasesTest {
    private fun document(title: String = "  Weekly   sync  ", plain: String = " transcript ") =
        ExportDocument(
            title = title,
            createdAt = "invalid-date",
            details = listOf("", "en"),
            transcript = DisplayTranscript(emptyList(), emptyList()),
            plainText = plain,
            notes = null,
            id = null
        )

    @Test
    fun markdownNormalizesTitleAndUsesUntitledFallback() {
        assertTrue(TranscriptExport.markdown(document()).startsWith("# Weekly sync\n"))
        assertTrue(TranscriptExport.markdown(document(title = "  ")).startsWith("# Untitled meeting\n"))
    }

    @Test
    fun plainTextNormalizesTitleAndUsesPlainHeadingStyle() {
        val rendered = TranscriptExport.plainText(document())
        assertTrue(rendered.startsWith("Weekly sync\n===========\n"))
        assertFalse(rendered.contains("## Transcript"))
        assertTrue(rendered.contains("TRANSCRIPT\n----------\n"))
    }

    @Test
    fun missingPlainTranscriptUsesUnavailableFallback() {
        assertTrue(TranscriptExport.markdown(document(plain = "   ")).contains("Transcript unavailable."))
    }

    @Test
    fun jsonExportOmitsMeetingIdWhenNoIdExists() {
        val json = JSONObject(TranscriptExport.json(document()))
        assertFalse(json.has("meeting_id"))
        assertEquals("  Weekly   sync  ", json.getString("title"))
        assertEquals(" transcript ", json.getString("transcript"))
        assertTrue(json.isNull("notes"))
    }

    @Test
    fun jsonExportSanitizesNonFiniteSpeakerMetricsAndTimes() {
        val transcript = DisplayTranscript(
            turns = listOf(TranscriptTurn("speaker_1", "A", 0, Double.NaN, "Hello")),
            speakers = listOf(SpeakerStat("speaker_1", "A", 0, Double.POSITIVE_INFINITY, 0.5))
        )
        val json = JSONObject(TranscriptExport.json(
            ExportDocument("Call", "2026-11-29", emptyList(), transcript, "Hello", JSONObject(), "m1")
        ))
        assertEquals(0.0, json.getJSONArray("speakers").getJSONObject(0).getDouble("speaking_seconds"), 0.0)
        assertEquals(0.0, json.getJSONArray("turns").getJSONObject(0).getDouble("start_seconds"), 0.0)
        assertEquals("speaker_1", json.getJSONArray("turns").getJSONObject(0).getString("speaker_id"))
    }

    @Test
    fun fileNameTrimsUnsafeTrailingPunctuationAndCapsLength() {
        assertEquals("meeting.md", TranscriptExport.fileName("...___   ", "md"))
        assertEquals(83, TranscriptExport.fileName("a".repeat(200), "md").length)
    }

    @Test
    fun noteItemsSupportsLegacyRiskKeyAndIgnoresBlankStrings() {
        val notes = JSONObject().put("risks", JSONArray().put("  ").put("Supplier delay"))
        assertEquals("Supplier delay", NoteItems.text(NoteItems.at(NoteItems.risks(notes)!!, 1)!!))
        assertEquals(2, NoteItems.risks(notes)!!.length())
    }

    @Test
    fun noteStartSecondsRejectsMalformedNumber() {
        val item = JSONObject().put("start_seconds", "not-a-number")
        assertTrue(NoteItems.startSeconds(item) == null)
    }
}