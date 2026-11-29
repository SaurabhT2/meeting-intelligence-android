package com.saurabhtiwari.voicetranscriber

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase0To4EntryAcceptanceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun freshInstallShowsPrivateWorkspaceAuthenticationGate() {
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
        compose.onNodeWithText("Work email").assertIsDisplayed()
        compose.onNodeWithText("Authenticated access · Private audio · Your own workspace")
            .assertIsDisplayed()
    }

    @Test
    fun signInActionRequiresEmailShapedInput() {
        compose.onNodeWithText("Email me a sign-in link").assertIsNotEnabled()
        compose.onNodeWithText("Work email").performTextInput("acceptance@example.test")
        compose.onNodeWithText("Email me a sign-in link").assertIsEnabled()
    }
}
