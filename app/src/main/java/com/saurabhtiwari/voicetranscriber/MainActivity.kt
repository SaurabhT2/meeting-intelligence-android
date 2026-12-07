package com.saurabhtiwari.voicetranscriber

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val auth: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WorkspaceTheme {
                val signedIn = auth.session
                when {
                    auth.restoring -> LoadingScreen("Opening your workspace…")
                    signedIn == null -> SignInScreenView(
                        busy = auth.busy,
                        message = auth.message,
                        error = auth.error,
                        onSendLink = auth::sendMagicLink
                    )
                    else -> MeetingWorkspaceScreen(
                        session = signedIn,
                        onSignOut = auth::signOut,
                        onSessionExpired = auth::onSessionExpired
                    )
                }
            }
        }
        // Only a fresh launch may consume a sign-in link. A recreated activity still carries the
        // original intent and must not replay a one-time code.
        val handled = savedInstanceState == null && handleAuthLink(intent)
        if (!handled) auth.restore()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthLink(intent)
    }

    private fun handleAuthLink(source: Intent?): Boolean {
        val link = AuthCallbackUri.extract(source?.dataString)?.let(Uri::parse) ?: return false
        source?.data = null // consume in place; do not replace ActivityScenario's tracked Intent
        auth.completeSignIn(link)
        return true
    }
}
