package com.saurabhtiwari.voicetranscriber

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Callback acceptance tests launch MainActivity with a stable ActivityScenario intent and then
 * deliver callback links via the Activity's onNewIntent path. MainActivity consumes one-time
 * callback data by clearing its stored intent; launching ActivityScenario with that data causes
 * its lifecycle monitor to reject subsequent events because the tracked intent no longer matches.
 * Callback parsing and the manifest singleTop contract are independently covered by unit tests.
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
        // ActivityScenario tracks the exact launch Intent. MainActivity deliberately consumes a
        // callback by clearing the Activity's stored Intent during onCreate. When the Activity is
        // launched with callback data, ActivityScenario observes the cleared Intent instead of
        // the original one and discards ON_CREATE/STARTED/RESUMED notifications as mismatches.
        // Launch with a stable explicit Intent, then deliver the callback as a new intent. This
        // retains ActivityScenario lifecycle tracking and exercises MainActivity.onNewIntent.
        val launchIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val scenario = ActivityScenario.launch<MainActivity>(launchIntent)
        scenario.onActivity { activity ->
            // Invoke the protected Activity callback through reflection so the test exercises
            // the real framework entry point without widening production API visibility.
            val callback = MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java)
            callback.isAccessible = true
            callback.invoke(activity, Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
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
