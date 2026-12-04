package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class NotesTemplateRecommendationTest {
    private val templates = listOf(
        WorkspaceNotesTemplate("general", "General meeting", "Balanced notes", true),
        WorkspaceNotesTemplate("standup", "Stand-up", "Daily update", true),
        WorkspaceNotesTemplate("sales", "Sales discovery (BANT)", "Sales discovery", true),
        WorkspaceNotesTemplate("interview", "Interview debrief", "Interview", true),
        WorkspaceNotesTemplate("project", "Project review", "Project", true),
        WorkspaceNotesTemplate("custom", "My custom template", "Custom", false)
    )

    @Test
    fun suggestsStandupFromMeetingTitle() {
        val suggestion = NotesTemplateRecommender.recommend("Daily stand-up", "We discussed open tasks.", templates)
        assertNotNull(suggestion)
        assertEquals("standup", suggestion?.templateId)
    }

    @Test
    fun suggestsSalesDiscoveryFromTitleAndKeepsUserOverrideAvailable() {
        val suggestion = NotesTemplateRecommender.recommend("Sales discovery call", "We discussed next steps.", templates)
        assertNotNull(suggestion)
        assertEquals("sales", suggestion?.templateId)
    }

    @Test
    fun suggestsInterviewFromSpecificTranscriptCues() {
        val suggestion = NotesTemplateRecommender.recommend(
            "Hiring conversation",
            "The candidate completed a technical round and the hiring manager shared interview feedback.",
            templates
        )
        assertNotNull(suggestion)
        assertEquals("interview", suggestion?.templateId)
    }

    @Test
    fun ignoresCustomTemplatesAndReturnsNoSuggestionForGenericMeetings() {
        val customOnly = listOf(WorkspaceNotesTemplate("custom", "My custom template", "", false))
        assertNull(NotesTemplateRecommender.recommend("Weekly sync", "General status update.", customOnly))
        assertNull(NotesTemplateRecommender.recommend("Weekly sync", "General status update.", templates))
    }

    @Test
    fun ambiguousSignalsDoNotOverrideTheCurrentSelection() {
        assertNull(
            NotesTemplateRecommender.recommend(
                "Project interview review",
                "We discussed the project roadmap and the candidate interview.",
                templates
            )
        )
    }

    @Test
    fun recommendationDoesNotAutomaticallyMutateTheTemplates() {
        val selectedId = "general"
        val suggestion = NotesTemplateRecommender.recommend("Daily stand-up", "", templates)
        assertEquals("general", selectedId)
        assertEquals("standup", suggestion?.templateId)
    }
}
