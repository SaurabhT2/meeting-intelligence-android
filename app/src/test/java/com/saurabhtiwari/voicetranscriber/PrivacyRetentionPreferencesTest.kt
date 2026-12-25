package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class PrivacyRetentionPreferencesTest {
    @Test
    fun enforcementStatusDefaultsToDisabled() {
        val preferences = JSONObject(
            """{"audio_retention_days":90,"transcript_retention_days":90,"embedding_retention_days":90}"""
        ).toPrivacyRetentionPreferences()

        assertFalse(preferences.enforcementEnabled)
    }

    @Test
    fun enforcementStatusReflectsServiceResponse() {
        val preferences = JSONObject(
            """{"audio_retention_days":60,"transcript_retention_days":90,"embedding_retention_days":180,"enforcement_enabled":true}"""
        ).toPrivacyRetentionPreferences()

        assertTrue(preferences.enforcementEnabled)
    }
}
