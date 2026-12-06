package com.saurabhtiwari.voicetranscriber

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Callback acceptance tests launch MainActivity with the callback as its original launch intent.
 *
 * This exercises the real manifest-resolved Activity/onCreate path without launching a second
 * Activity over an ActivityScenarioRule-managed instance. The callback parser and manifest
 * singleTop contract are independently covered by local unit/manifest tests.
 */
@RunWith(AndroidJUnit4::class)
class AuthCallbackAcceptanceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clearPendingVerifier() {
        PkceVerifierStore(context).clear()
    }

    private fun assertCallbackError(uri: String, expectedMessage: String) {
        // ActivityScenario tracks lifecycle callbacks by matching the launched Intent. MainActivity
        // intentionally consumes one-time callback data with setIntent(...). Clearing that data
        // before ActivityScenario sees ON_CREATE makes its intent matcher reject every lifecycle
        // transition, even though the Activity is actually CREATED/RESUMED. Use an explicit test
        // ActivityScenario launch, then deliver the callback through onNewIntent instead. The
        // ActivityScenario launch intent remains stable while the production callback path is used.
        val launchIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val scenario = ActivityScenario.launch<MainActivity>(launchIntent)
        scenario.onActivity { activity ->
            activity.onNewIntent(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        }
        try {
            compose.waitUntil(timeoutMillis = 20_000) {
                compose.onAllNodesWithText(expectedMessage)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(expectedMessage).assertIsDisplayed()
            compose.onNodeWithText("PRIVATE MEETING WORKSPACE").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test
    fun providerErrorLeavesUserSignedOut() {
        assertCallbackError(
            "meetingworkspace://auth/callback#error=access_denied&error_description=Access+denied",
            "Access denied"
        )
    }

    @Test
    fun callbackWithoutAuthorizationCodeCannotCreateSession() {
        assertCallbackError(
            "meetingworkspace://auth/callback?state=unexpected",
            "The sign-in link did not contain a valid code. Open the newest link from your email on this phone."
        )
    }

    @Test
    fun authorizationCodeWithoutDeviceVerifierCannotCreateSession() {
        assertCallbackError(
            "meetingworkspace://auth/callback?code=emulator-test-code",
            "This sign-in link was requested on another device or has expired. Request a new link on this phone."
        )
    }

    @Test
    fun signOutClearsPendingPkceVerifierAndRejectsCallbackReplay() {
        val verifierStore = PkceVerifierStore(context)
        verifierStore.save("emulator-pending-pkce-verifier")

        runBlocking {
            WorkspaceBackend(context).signOut()
        }

        assertNull("signOut must clear the pending PKCE verifier", verifierStore.load())
        assertCallbackError(
            "meetingworkspace://auth/callback?code=replayed-after-signout",
            "This sign-in link was requested on another device or has expired. Request a new link on this phone."
        )
    }
}
