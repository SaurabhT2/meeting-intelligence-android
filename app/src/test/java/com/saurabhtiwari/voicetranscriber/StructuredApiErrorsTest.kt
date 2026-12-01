package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredApiErrorsTest {
    @Test
    fun parsesStructuredErrorCodeRetryabilityAndRequestId() {
        val error = HttpException.fromResponse(
            503,
            """{"error":{"code":"WORKER_UNAVAILABLE","message":"Worker unavailable","retryable":true},"request_id":"req-123"}"""
        )

        assertEquals(503, error.code)
        assertEquals("WORKER_UNAVAILABLE", error.apiCode)
        assertEquals("Worker unavailable", error.message)
        assertTrue(error.retryable)
        assertEquals("req-123", error.requestId)
    }

    @Test
    fun usesRequestIdHeaderWhenEnvelopeDoesNotContainOne() {
        val error = HttpException.fromResponse(
            409,
            """{"error":{"code":"CONFLICT","message":"Conflict","retryable":false}}""",
            "req-header"
        )

        assertEquals("req-header", error.requestId)
        assertFalse(error.retryable)
    }

    @Test
    fun explicitNonRetryableServerErrorOverridesStatusFallback() {
        val error = HttpException.fromResponse(
            503,
            """{"error":{"code":"MAINTENANCE","message":"Maintenance","retryable":false}}"""
        )

        assertFalse(error.retryable)
        assertEquals(FailureKind.PERMANENT, classifyFailure(error))
    }

    @Test
    fun doesNotExposeRawMalformedResponseBody() {
        val error = HttpException.fromResponse(502, "private upstream payload")

        assertEquals("HTTP_502", error.apiCode)
        assertEquals("Request failed (HTTP 502).", error.message)
        assertTrue(error.retryable)
        assertNull(error.requestId)
    }
}
