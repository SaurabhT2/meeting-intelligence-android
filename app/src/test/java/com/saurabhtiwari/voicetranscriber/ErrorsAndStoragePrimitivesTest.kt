package com.saurabhtiwari.voicetranscriber

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files

class ErrorsAndStoragePrimitivesTest {
    // Trace: AND-P0-09-001..003 — stable error classification and safe nullable fields.
    @Test
    fun httpUnauthorizedIsRetryableForSessionRefreshPath() {
        assertEquals(FailureKind.RETRYABLE, classifyFailure(HttpException(401, "unauthorized")))
    }

    @Test
    fun timeoutAndRateLimitAreRetryable() {
        assertEquals(FailureKind.RETRYABLE, classifyFailure(HttpException(408, "timeout")))
        assertEquals(FailureKind.RETRYABLE, classifyFailure(HttpException(425, "too early")))
        assertEquals(FailureKind.RETRYABLE, classifyFailure(HttpException(429, "rate limited")))
        assertEquals(FailureKind.RETRYABLE, classifyFailure(SocketTimeoutException("timed out")))
    }

    @Test
    fun serverErrorsAreRetryableAtAndAboveFiveHundred() {
        for (status in listOf(500, 502, 503, 504, 599, 700)) {
            assertEquals("status $status", FailureKind.RETRYABLE, classifyFailure(HttpException(status, "server")))
        }
    }

    @Test
    fun ordinaryClientErrorsArePermanent() {
        for (status in listOf(400, 403, 404, 409, 422, 499)) {
            assertEquals("status $status", FailureKind.PERMANENT, classifyFailure(HttpException(status, "client")))
        }
    }

    @Test
    fun expiredSessionIsPermanentEvenThoughItIsAnIoException() {
        assertTrue(SessionExpiredException() is IOException)
        assertEquals(FailureKind.PERMANENT, classifyFailure(SessionExpiredException()))
    }

    @Test
    fun unknownRuntimeFailureIsPermanent() {
        assertEquals(FailureKind.PERMANENT, classifyFailure(IllegalArgumentException("bad input")))
        assertEquals(FailureKind.PERMANENT, classifyFailure(IllegalStateException("invalid state")))
    }

    @Test
    fun genericIoFailureIsRetryable() {
        assertEquals(FailureKind.RETRYABLE, classifyFailure(IOException("network unavailable")))
    }

    @Test
    fun defaultPollBackoffGrowsAndCapsAtFifteenSeconds() {
        val backoff = PollBackoff()
        assertEquals(
            listOf(3_000L, 4_500L, 6_750L, 10_125L, 15_000L, 15_000L),
            List(6) { backoff.next() }
        )
    }

    @Test
    fun pollBackoffResetRestoresInitialDelay() {
        val backoff = PollBackoff(initialMs = 800L, maxMs = 5_000L, factor = 2.0)
        assertEquals(800L, backoff.next())
        assertEquals(1_600L, backoff.next())
        backoff.reset()
        assertEquals(800L, backoff.next())
    }

    @Test
    fun pollBackoffHonorsCustomGrowthFactorAndCap() {
        val backoff = PollBackoff(initialMs = 1_000L, maxMs = 2_500L, factor = 1.25)
        assertEquals(listOf(1_000L, 1_250L, 1_562L, 1_952L, 2_440L, 2_500L), List(6) { backoff.next() })
    }

    @Test
    fun nullableJsonStringReturnsNullForMissingAndExplicitNull() {
        assertNull(JSONObject().optNullableString("missing"))
        assertNull(JSONObject().put("value", JSONObject.NULL).optNullableString("value"))
    }

    @Test
    fun nullableJsonStringRejectsBlankAndLiteralNull() {
        assertNull(JSONObject().put("value", "").optNullableString("value"))
        assertNull(JSONObject().put("value", "   ").optNullableString("value"))
        assertNull(JSONObject().put("value", "null").optNullableString("value"))
    }

    @Test
    fun nullableJsonStringPreservesNonBlankValueExactly() {
        assertEquals("  renewal  ", JSONObject().put("value", "  renewal  ").optNullableString("value"))
    }

    // Trace: AND-P0-12-001 — atomic writes must leave a complete readable file.
    @Test
    fun atomicWriteCreatesMissingParentDirectories() {
        val root = Files.createTempDirectory("atomic-parent").toFile()
        val target = File(root, "nested/deeper/state.json")
        writeTextAtomically(target, "{\"state\":\"ready\"}")
        assertTrue(target.isFile)
        assertEquals("{\"state\":\"ready\"}", target.readText())
    }

    @Test
    fun atomicWriteReplacesExistingContentWithUnicodeSafely() {
        val root = Files.createTempDirectory("atomic-unicode").toFile()
        val target = File(root, "transcript.txt")
        writeTextAtomically(target, "old")
        writeTextAtomically(target, "नमस्ते — réunion 🎙")
        assertEquals("नमस्ते — réunion 🎙", target.readText(Charsets.UTF_8))
    }

    @Test
    fun atomicWriteSupportsEmptyContentAndLeavesNoTemporaryFile() {
        val root = Files.createTempDirectory("atomic-empty").toFile()
        val target = File(root, "empty.json")
        writeTextAtomically(target, "previous")
        writeTextAtomically(target, "")
        assertEquals("", target.readText())
        assertFalse(File(root, "empty.json.tmp").exists())
        assertEquals(listOf("empty.json"), root.list()!!.toList())
    }
}