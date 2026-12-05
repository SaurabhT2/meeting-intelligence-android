package com.saurabhtiwari.voicetranscriber

import java.net.URI

/**
 * Validates the only callback URI the Android client is allowed to consume.
 * Kept free of Android framework types so the routing contract is testable on the JVM.
 */
internal object AuthCallbackUri {
    fun extract(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return value.takeIf {
            uri.scheme.equals("meetingworkspace", ignoreCase = true) &&
                uri.host.equals("auth", ignoreCase = true) &&
                uri.path == "/callback"
        }
    }
}
