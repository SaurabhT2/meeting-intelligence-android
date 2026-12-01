package com.saurabhtiwari.voicetranscriber

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantReportsTest {
    private fun item(
        id: String,
        meetingId: String?,
        status: String = "succeeded",
        title: String = "Meeting $id",
        localOnly: Boolean = false
    ) = RecordingItem(
        id = id,
        title = title,
        status = status,
        source = "android_upload",
        createdAt = "2026-11-30T10:00:00Z",
        meetingId = meetingId,
        transcriptId = null,
        isLocalOnly = localOnly
    )

    @Test
    fun eligibleMeetingsKeepsOnlySyncedTranscribedMeetingsOncePerMeeting() {
        val history = listOf(
            item("a", "m1"),
            item("b", "m1"), // job and meeting row for the same meeting
            item("c", "m2", status = "processing"),
            item("d", "m3", status = "failed"),
            item("e", null, status = "local_saved", localOnly = true),
            item("f", "  "),
            item("g", "m4")
        )
        assertEquals(listOf("m1", "m4"), AssistantReports.eligibleMeetings(history).map { it.meetingId })
    }

    @Test
    fun localOnlyItemsAreNeverEligibleEvenWithAMeetingId() {
        assertTrue(AssistantReports.eligibleMeetings(listOf(item("a", "m1", localOnly = true))).isEmpty())
    }

    @Test
    fun filterByTitleIsCaseInsensitiveAndBlankKeepsEverything() {
        val meetings = listOf(item("a", "m1", title = "Q4 Planning"), item("b", "m2", title = "Customer call"))
        assertEquals(listOf("m1"), AssistantReports.filterByTitle(meetings, " planning ").map { it.meetingId })
        assertEquals(2, AssistantReports.filterByTitle(meetings, "  ").size)
        assertTrue(AssistantReports.filterByTitle(meetings, "zzz").isEmpty())
    }

    @Test
    fun toggleAddsAndRemovesAMeeting() {
        val added = AssistantReports.toggle(emptyList(), "m1")
        assertEquals(listOf("m1"), added)
        assertEquals(listOf("m1", "m2"), AssistantReports.toggle(added, "m2"))
        assertEquals(listOf("m2"), AssistantReports.toggle(listOf("m1", "m2"), "m1"))
    }

    @Test
    fun toggleRefusesToSelectMoreThanTheApiAllows() {
        val full = (1..AssistantReports.MAX_MEETINGS).map { "m$it" }
        assertEquals(full, AssistantReports.toggle(full, "extra"))
        // Deselecting still works at the limit.
        assertEquals(AssistantReports.MAX_MEETINGS - 1, AssistantReports.toggle(full, "m1").size)
    }

    @Test
    fun reportQuestionAppendsTheOptionalFocus() {
        assertEquals(ReportKind.OVERVIEW.instruction, AssistantReports.reportQuestion(ReportKind.OVERVIEW, "  "))
        assertEquals(
            ReportKind.RISKS.instruction + " Focus on: pricing",
            AssistantReports.reportQuestion(ReportKind.RISKS, " pricing ")
        )
    }

    @Test
    fun questionsNeverExceedTheApiLimit() {
        val long = "x".repeat(AssistantReports.MAX_QUESTION_CHARS * 2)
        assertEquals(AssistantReports.MAX_QUESTION_CHARS, AssistantReports.reportQuestion(ReportKind.ACTIONS, long).length)
        assertEquals(AssistantReports.MAX_QUESTION_CHARS, AssistantReports.analysisQuestion(long).length)
    }

    @Test
    fun everyReportKindMeetsTheApiMinimumLengthAndIsDistinct() {
        val instructions = ReportKind.entries.map { it.instruction }
        assertTrue(instructions.all { it.length >= 3 })
        assertEquals(instructions.size, instructions.toSet().size)
    }

    @Test
    fun analysisQuestionMatchesTheApiInstructionAndKeepsTheProposalGuard() {
        val question = AssistantReports.analysisQuestion("")
        assertEquals(AssistantReports.ANALYSIS_QUESTION, question)
        assertTrue(question.contains("unanswered questions"))
        assertTrue(question.contains("contradictions"))
        assertTrue(question.contains("Do not treat proposals as confirmed decisions."))
        assertTrue(AssistantReports.analysisQuestion("launch date").endsWith(" launch date"))
    }

    @Test
    fun savedTitleUsesSingularAndPluralAndStaysWithinTheApiLimit() {
        assertEquals("Meeting report · 1 meeting", AssistantReports.savedTitle("Meeting report", 1))
        assertEquals("Meeting report · 3 meetings", AssistantReports.savedTitle("Meeting report", 3))
        assertEquals(300, AssistantReports.savedTitle("x".repeat(500), 2).length)
    }

    @Test
    fun parseReadsAnswerCitationsAndAnalysisLists() {
        val result = AssistantReports.parse(
            JSONObject(
                """
                {
                  "answer": "  Pricing was deferred.  ",
                  "confidence": "high",
                  "abstained": false,
                  "citations": [
                    {"meeting_id": "m1", "title": "Kickoff", "quote": " Defer pricing. ", "start_seconds": 83.5},
                    {"meeting_id": "m2", "title": "", "quote": "No timestamp", "start_seconds": null}
                  ],
                  "unanswered_questions": ["Who owns the rollout?", "Who owns the rollout?", "", "  "],
                  "contradictions": ["Launch is May in one meeting and June in another."]
                }
                """.trimIndent()
            )
        )
        assertEquals("Pricing was deferred.", result.answer)
        assertEquals("high", result.confidence)
        assertFalse(result.abstained)
        assertEquals(2, result.citations.size)
        assertEquals("Kickoff", result.citations[0].title)
        assertEquals("Defer pricing.", result.citations[0].quote)
        assertEquals(83.5, result.citations[0].startSeconds!!, 0.0)
        assertEquals("Meeting evidence", result.citations[1].title)
        assertNull(result.citations[1].startSeconds)
        assertEquals(listOf("Who owns the rollout?"), result.unansweredQuestions)
        assertEquals(1, result.contradictions.size)
        assertTrue(result.hasInsights)
        assertTrue(result.isSaveable)
    }

    @Test
    fun parseToleratesMissingFieldsAndJsonNulls() {
        val result = AssistantReports.parse(
            JSONObject(
                """
                {
                  "answer": "Short.",
                  "citations": [
                    {"title": "No meeting id", "quote": "dropped"},
                    {"meeting_id": "m1", "quote": "kept", "start_seconds": -4}
                  ],
                  "unanswered_questions": [null, "Real question"],
                  "contradictions": null
                }
                """.trimIndent()
            )
        )
        assertEquals("low", result.confidence)
        assertFalse(result.abstained)
        assertEquals(1, result.citations.size)
        assertNull(result.citations[0].startSeconds) // a negative timestamp is not a position
        assertEquals(listOf("Real question"), result.unansweredQuestions)
        assertTrue(result.contradictions.isEmpty())
    }

    @Test
    fun anEmptyResponseParsesToAnUnsaveableResultWithoutInsights() {
        val result = AssistantReports.parse(JSONObject())
        assertEquals("", result.answer)
        assertFalse(result.hasInsights)
        assertFalse(result.isSaveable)
    }

    @Test
    fun anAbstentionIsNeverSaveableEvenWithAnAnswerText() {
        val result = AssistantReports.parse(
            JSONObject("""{"answer": "I could not find evidence.", "abstained": true, "confidence": "low"}""")
        )
        assertTrue(result.abstained)
        assertFalse(result.isSaveable)
    }

    @Test
    fun markdownIncludesEverySectionThatHasContent() {
        val result = AssistantResult(
            answer = "Launch moved.",
            confidence = "medium",
            abstained = false,
            citations = listOf(AssistantCitation("m1", "Kickoff", "Move to June", 125.0)),
            unansweredQuestions = listOf("Who approves the budget?"),
            contradictions = listOf("May vs June launch")
        )
        val markdown = AssistantReports.toMarkdown(
            "Meeting analysis · 2 meetings",
            "What changed?",
            result,
            listOf("Kickoff", "Review")
        )
        assertTrue(markdown.startsWith("# Meeting analysis · 2 meetings\n"))
        assertTrue(markdown.contains("**Question:** What changed?"))
        assertTrue(markdown.contains("**Meetings:** Kickoff, Review"))
        assertTrue(markdown.contains("**Confidence:** medium"))
        assertTrue(markdown.contains("## Answer\n\nLaunch moved."))
        assertTrue(markdown.contains("## Unanswered questions\n\n- Who approves the budget?"))
        assertTrue(markdown.contains("## Contradictions\n\n- May vs June launch"))
        assertTrue(markdown.contains("- Kickoff · 2:05: \u201CMove to June\u201D"))
    }

    @Test
    fun markdownOmitsEmptySectionsAndStatesAbstentions() {
        val result = AssistantResult("", "low", true, emptyList(), emptyList(), emptyList())
        val markdown = AssistantReports.toMarkdown("Report", "Q?", result, emptyList())
        assertTrue(markdown.contains("**Confidence:** Insufficient evidence"))
        assertTrue(markdown.contains("No answer was produced."))
        assertFalse(markdown.contains("## Unanswered questions"))
        assertFalse(markdown.contains("## Contradictions"))
        assertFalse(markdown.contains("## Evidence"))
        assertFalse(markdown.contains("**Meetings:**"))
    }
}
