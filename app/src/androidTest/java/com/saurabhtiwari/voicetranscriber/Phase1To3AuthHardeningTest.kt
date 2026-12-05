package com.saurabhtiwari.voicetranscriber

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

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

    private fun callback(uri: String) {
        compose.activityRule.scenario.onActivity { activity ->
            val callbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                .setClass(activity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            activity.startActivity(callbackIntent)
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

    @Test
    fun providerErrorLeavesUserSignedOut() {
        waitForSignIn()
        callback("meetingworkspace://auth/callback#error=access_denied&error_description=Access+denied")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Access denied").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
    }

    @Test
    fun callbackWithoutAuthorizationCodeCannotCreateSession() {
        waitForSignIn()
        callback("meetingworkspace://auth/callback?state=unexpected")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(
                "The sign-in link did not contain a valid code. Open the newest link from your email on this phone."
            ).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
    }

    @Test
    fun authorizationCodeWithoutDeviceVerifierCannotCreateSession() {
        waitForSignIn()
        callback("meetingworkspace://auth/callback?code=emulator-test-code")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(
                "This sign-in link was requested on another device or has expired. Request a new link on this phone."
            ).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
    }

    @Test
    fun signOutClearsPendingPkceVerifierAndRejectsCallbackReplay(): Unit = runBlocking {
        waitForSignIn()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val verifierStore = PkceVerifierStore(context)
        verifierStore.save("emulator-pending-pkce-verifier")

        WorkspaceBackend(context).signOut()

        assertNull(verifierStore.load())
        callback("meetingworkspace://auth/callback?code=replayed-after-signout")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(
                "This sign-in link was requested on another device or has expired. Request a new link on this phone."
            ).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
    }
}
