package com.saurabhtiwari.voicetranscriber

/**
 * A local-only, deterministic template recommender.
 *
 * Suggestions never change the selected template automatically. The user must explicitly apply
 * a suggestion and can always choose any other built-in or custom template from the existing menu.
 */
internal data class NotesTemplateSuggestion(
    val templateId: String,
    val templateName: String,
    val reason: String
)

internal object NotesTemplateRecommender {
    private data class Rule(
        val templateName: String,
        val titleCues: List<String>,
        val transcriptCues: List<String>
    )

    private data class ScoredTemplate(
        val template: WorkspaceNotesTemplate,
        val score: Int
    )

    private val rules = listOf(
        Rule(
            templateName = "Stand-up",
            titleCues = listOf("stand-up", "standup", "daily scrum"),
            transcriptCues = listOf("yesterday", "today", "blocker", "sprint", "daily update")
        ),
        Rule(
            templateName = "1:1",
            titleCues = listOf("1:1", "one-on-one", "one to one"),
            transcriptCues = listOf("career development", "manager feedback", "growth plan", "direct report", "performance feedback")
        ),
        Rule(
            templateName = "Sales discovery (BANT)",
            titleCues = listOf("sales discovery", "discovery call", "bant"),
            transcriptCues = listOf("buying authority", "purchase timeline", "sales pipeline", "prospect", "customer need", "budget")
        ),
        Rule(
            templateName = "Interview debrief",
            titleCues = listOf("interview", "candidate debrief"),
            transcriptCues = listOf("candidate", "hiring manager", "interviewer", "technical round", "panel interview", "interview feedback")
        ),
        Rule(
            templateName = "Project review",
            titleCues = listOf("project review", "sprint review"),
            transcriptCues = listOf("milestone", "delivery status", "project risk", "dependency", "roadmap", "release plan")
        ),
        Rule(
            templateName = "Lecture and study notes",
            titleCues = listOf("lecture", "class notes", "study notes"),
            transcriptCues = listOf("lesson", "seminar", "exam", "course material", "learning objective", "lecture notes")
        ),
        Rule(
            templateName = "Leadership review",
            titleCues = listOf("leadership review", "executive review", "board meeting"),
            transcriptCues = listOf("strategic priority", "quarterly business review", "executive sponsor", "steering committee", "business outcome", "leadership team")
        )
    )

    fun recommend(
        title: String,
        transcript: String,
        templates: List<WorkspaceNotesTemplate>
    ): NotesTemplateSuggestion? {
        if (title.isBlank() && transcript.isBlank()) return null

        val builtIns = templates.filter { it.isBuiltin }
        if (builtIns.isEmpty()) return null

        val titleText = normalize(title)
        val transcriptText = normalize(transcript)
        val scored = rules.mapNotNull { rule ->
            val template = builtIns.firstOrNull { it.name.equals(rule.templateName, ignoreCase = true) }
                ?: return@mapNotNull null
            val titleHits = rule.titleCues.count { cue -> containsCue(titleText, cue) }
            val transcriptHits = rule.transcriptCues.count { cue -> containsCue(transcriptText, cue) }
            val score = (titleHits * 4) + transcriptHits
            if (score == 0) null else ScoredTemplate(template, score)
        }.sortedByDescending { it.score }

        val best = scored.firstOrNull() ?: return null
        val runnerUp = scored.getOrNull(1)?.score ?: 0
        // A single strong title cue or several independent transcript cues are required. Ambiguous
        // meetings are left on the user's current selection rather than guessed.
        if (best.score < 4 || best.score - runnerUp < 2) return null

        return NotesTemplateSuggestion(
            templateId = best.template.id,
            templateName = best.template.name,
            reason = "Suggested from local meeting-title and transcript cues. Nothing has been changed."
        )
    }

    private fun normalize(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9:]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private fun containsCue(text: String, cue: String): Boolean {
        val normalizedCue = normalize(cue)
        return text.isNotBlank() && " $text ".contains(" $normalizedCue ")
    }
}
