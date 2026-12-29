package com.saurabhtiwari.voicetranscriber

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TranscriptTranslationPanelAcceptanceTest {
    @get:Rule
    val compose = createComposeRule()

    private fun meeting(transcriptId: String?) = MeetingDetail(
        meetingId = "synthetic-meeting-1",
        title = "Synthetic translation acceptance",
        source = "web",
        transcript = "We will review the release plan on Friday.",
        language = "en",
        model = "synthetic",
        segments = JSONArray(),
        speakers = JSONArray(),
        createdAt = "2026-12-29T00:00:00Z",
        transcriptId = transcriptId
    )

    @Test
    fun translationIsDisabledWithoutSavedTranscriptIdentity() {
        compose.setContent { TranscriptTranslationPanel(meeting(transcriptId = null)) }
        compose.onNodeWithText("Translate transcript").assertIsDisplayed()
        compose.onNodeWithText("Translate locally").assertIsNotEnabled()
        compose.onNodeWithText(
            "This meeting does not expose a saved transcript ID, so translation cannot be started."
        ).assertIsDisplayed()
    }

    @Test
    fun savedTranscriptEnablesTranslationAndOffersSupportedLanguages() {
        compose.setContent { TranscriptTranslationPanel(meeting(transcriptId = "synthetic-transcript-1")) }
        compose.onNodeWithText("Translate locally").assertIsEnabled()
        compose.onNodeWithText("Hindi").assertIsDisplayed()
        compose.onNodeWithText("Hindi").performClick()
        compose.onNodeWithText("Marathi").assertIsDisplayed()
        compose.onNodeWithText("Bengali").assertIsDisplayed()
    }
}
