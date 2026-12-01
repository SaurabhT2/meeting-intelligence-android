package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reports offered for a set of selected meetings (P3-07). Each is a bounded instruction sent to the same
 * evidence-grounded assistant that answers questions, so a report cites its sources and can abstain.
 */
internal enum class ReportKind(val label: String, val instruction: String, val titlePrefix: String) {
    OVERVIEW(
        "Overview",
        "Prepare a concise report of key themes, decisions, risks and actions.",
        "Meeting report"
    ),
    DECISIONS(
        "Decisions",
        "Prepare a report of the decisions made across these meetings. " +
            "Separate confirmed decisions from proposals and say who owns each one.",
        "Decisions report"
    ),
    ACTIONS(
        "Actions",
        "Prepare a report of action items across these meetings, with the owner and due date when stated, " +
            "and note any that the evidence shows were completed.",
        "Actions report"
    ),
    RISKS(
        "Risks",
        "Prepare a report of risks, blockers and open concerns raised across these meetings.",
        "Risks report"
    )
}

/** One piece of source evidence returned with an answer. [startSeconds] is null when there is no timestamp. */
internal data class AssistantCitation(
    val meetingId: String,
    val title: String,
    val quote: String,
    val startSeconds: Double?
)

/** A parsed assistant response: answer, evidence and the analysis lists (P3-13 unanswered, P3-14 contradictions). */
internal data class AssistantResult(
    val answer: String,
    val confidence: String,
    val abstained: Boolean,
    val citations: List<AssistantCitation>,
    val unansweredQuestions: List<String>,
    val contradictions: List<String>
) {
    val hasInsights: Boolean get() = unansweredQuestions.isNotEmpty() || contradictions.isNotEmpty()

    /** An abstention or an empty answer is never offered for saving as a report. */
    val isSaveable: Boolean get() = !abstained && answer.isNotBlank()
}

internal object AssistantReports {
    /** The API accepts at most 20 meetings per assistant job. */
    const val MAX_MEETINGS = 20

    /** The API rejects questions longer than this. */
    const val MAX_QUESTION_CHARS = 4000

    /** Matches the instruction used by the API's /assistant/analyze endpoint. */
    const val ANALYSIS_QUESTION =
        "Across the supplied meeting evidence, identify unanswered questions, " +
            "contradictions between meetings, and the evidence-supported status of each. " +
            "Do not treat proposals as confirmed decisions."

    /** Meetings that can be analysed: synced to the workspace and transcribed, one entry per meeting. */
    fun eligibleMeetings(history: List<RecordingItem>): List<RecordingItem> =
        history
            .filter { it.status == "succeeded" && !it.isLocalOnly && !it.meetingId.isNullOrBlank() }
            .distinctBy { it.meetingId }

    /** Case-insensitive title filter; a blank [query] keeps everything. */
    fun filterByTitle(meetings: List<RecordingItem>, query: String): List<RecordingItem> {
        val needle = query.trim()
        if (needle.isEmpty()) return meetings
        return meetings.filter { it.title.contains(needle, ignoreCase = true) }
    }

    /** Adds or removes [meetingId]; selecting beyond [MAX_MEETINGS] leaves the selection unchanged. */
    fun toggle(selected: List<String>, meetingId: String): List<String> = when {
        meetingId in selected -> selected - meetingId
        selected.size >= MAX_MEETINGS -> selected
        else -> selected + meetingId
    }

    fun reportQuestion(kind: ReportKind, focus: String): String =
        withFocus(kind.instruction, "Focus on: ", focus)

    fun analysisQuestion(focus: String): String =
        withFocus(ANALYSIS_QUESTION, "", focus)

    private fun withFocus(base: String, prefix: String, focus: String): String {
        val extra = focus.trim()
        val text = if (extra.isEmpty()) base else "$base $prefix$extra"
        return text.take(MAX_QUESTION_CHARS)
    }

    /** Title stored with a saved report, bounded to the API's 300-character limit. */
    fun savedTitle(prefix: String, meetingCount: Int): String {
        val noun = if (meetingCount == 1) "meeting" else "meetings"
        return "$prefix · $meetingCount $noun".take(300)
    }

    fun parse(result: JSONObject): AssistantResult {
        val rawCitations = result.optJSONArray("citations") ?: JSONArray()
        val citations = (0 until rawCitations.length()).mapNotNull { index ->
            val item = rawCitations.optJSONObject(index) ?: return@mapNotNull null
            val meetingId = item.optString("meeting_id")
            if (meetingId.isBlank()) return@mapNotNull null
            AssistantCitation(
                meetingId = meetingId,
                title = item.optString("title").ifBlank { "Meeting evidence" },
                quote = item.optString("quote").trim(),
                startSeconds = if (item.isNull("start_seconds")) null
                else item.optDouble("start_seconds", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            )
        }
        return AssistantResult(
            answer = result.optString("answer").trim(),
            confidence = result.optString("confidence", "low").ifBlank { "low" },
            abstained = result.optBoolean("abstained", false),
            citations = citations,
            unansweredQuestions = strings(result.optJSONArray("unanswered_questions")),
            contradictions = strings(result.optJSONArray("contradictions"))
        )
    }

    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return (0 until array.length())
            .mapNotNull { index -> array.optString(index).trim().takeIf { it.isNotEmpty() && it != "null" } }
            .distinct()
    }

    /** Plain Markdown for sharing or copying a report or analysis. */
    fun toMarkdown(
        title: String,
        question: String,
        result: AssistantResult,
        meetingTitles: List<String>
    ): String = buildString {
        append("# ").append(title.trim().ifEmpty { "Meeting report" }).append("\n\n")
        append("**Question:** ").append(question.trim()).append('\n')
        if (meetingTitles.isNotEmpty()) {
            append("**Meetings:** ").append(meetingTitles.joinToString(", ")).append('\n')
        }
        append("**Confidence:** ")
            .append(if (result.abstained) "Insufficient evidence" else result.confidence)
            .append("\n\n")
        append("## Answer\n\n").append(result.answer.ifEmpty { "No answer was produced." }).append("\n")
        if (result.unansweredQuestions.isNotEmpty()) {
            append("\n## Unanswered questions\n\n")
            result.unansweredQuestions.forEach { append("- ").append(it).append('\n') }
        }
        if (result.contradictions.isNotEmpty()) {
            append("\n## Contradictions\n\n")
            result.contradictions.forEach { append("- ").append(it).append('\n') }
        }
        if (result.citations.isNotEmpty()) {
            append("\n## Evidence\n\n")
            result.citations.forEach { citation ->
                val stamp = citation.startSeconds?.let { " · " + SpeakerTranscripts.formatTimestamp(it) }.orEmpty()
                append("- ").append(citation.title).append(stamp)
                if (citation.quote.isNotEmpty()) append(": \u201C").append(citation.quote).append('\u201D')
                append('\n')
            }
        }
    }
}
