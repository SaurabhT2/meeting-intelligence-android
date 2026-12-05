package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthCallbackUriTest {
    @Test
    fun acceptsTheRegisteredMeetingWorkspaceCallback() {
        val callback = "meetingworkspace://auth/callback?code=one-time-code&state=expected"
        assertEquals(callback, AuthCallbackUri.extract(callback))
    }

    @Test
    fun acceptsProviderErrorCallbackInFragment() {
        val callback = "meetingworkspace://auth/callback#error=access_denied"
        assertEquals(callback, AuthCallbackUri.extract(callback))
    }

    @Test
    fun rejectsUnexpectedSchemesHostsAndPaths() {
        assertNull(AuthCallbackUri.extract("https://auth/callback?code=x"))
        assertNull(AuthCallbackUri.extract("meetingworkspace://other/callback?code=x"))
        assertNull(AuthCallbackUri.extract("meetingworkspace://auth/other?code=x"))
    }

    @Test
    fun rejectsNullBlankMalformedAndOpaqueUris() {
        assertNull(AuthCallbackUri.extract(null))
        assertNull(AuthCallbackUri.extract(""))
        assertNull(AuthCallbackUri.extract("not a uri"))
        assertNull(AuthCallbackUri.extract("meetingworkspace:auth/callback"))
    }
}
