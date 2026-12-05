package com.saurabhtiwari.voicetranscriber

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase1To3AuthHardeningTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForSignIn() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText("PRIVATE MEETING WORKSPACE")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun freshInstallRendersPrivateSignInGate() {
        waitForSignIn()
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
        compose.onNodeWithText("Work email").assertIsDisplayed()
        compose.onNodeWithText("Email me a sign-in link").assertIsDisplayed()
    }

    @Test
    fun invalidEmailKeepsSignInDisabled() {
        waitForSignIn()
        val button = compose.onNodeWithText("Email me a sign-in link")
        button.assertIsNotEnabled()
        compose.onNodeWithText("Work email").performTextInput("not-an-email")
        button.assertIsNotEnabled()
    }

    @Test
    fun emailShapedInputEnablesSignInAction() {
        waitForSignIn()
        compose.onNodeWithText("Work email").performTextInput("android-test@example.test")
        compose.onNodeWithText("Email me a sign-in link").assertIsEnabled()
    }
}
