package com.saurabhtiwari.voicetranscriber

import java.io.IOException
import org.json.JSONObject
import kotlin.math.min

/**
 * A non-2xx HTTP response. Extends [IOException] so existing `catch (IOException)` blocks keep
 * working, while callers that care (token refresh, sync retry policy) can read [code].
 */
class HttpException(
    val code: Int,
    message: String,
    val apiCode: String = "HTTP_$code",
    val retryable: Boolean = code == 401 || code == 408 || code == 425 || code == 429 || code >= 500,
    val requestId: String? = null
) : IOException(message) {
    companion object {
        fun fromResponse(status: Int, body: String, headerRequestId: String? = null): HttpException {
            val payload = runCatching { JSONObject(body) }.getOrNull()
            val error = payload?.optJSONObject("error")
            val detail = payload?.opt("detail")
            val detailMessage = when (detail) {
                is JSONObject -> detail.optString("message").ifBlank { detail.optString("code") }
                is String -> detail
                else -> payload?.optString("message").orEmpty()
            }
            val message = error?.optString("message")?.takeIf { it.isNotBlank() }
                ?: detailMessage.takeIf { it.isNotBlank() }
                ?: "Request failed (HTTP $status)."
            val apiCode = error?.optString("code")?.takeIf { it.isNotBlank() } ?: "HTTP_$status"
            val defaultRetryable = status == 401 || status == 408 || status == 425 || status == 429 || status >= 500
            val retryable = error?.optBoolean("retryable", defaultRetryable) ?: defaultRetryable
            val requestId = payload?.optString("request_id")?.takeIf { it.isNotBlank() }
                ?: headerRequestId?.takeIf { it.isNotBlank() }
            return HttpException(status, message, apiCode, retryable, requestId)
        }
    }
}

/** The saved session can no longer be refreshed; the user has to sign in again. */
class SessionExpiredException(
    message: String = "Your session has expired. Please sign in again."
) : IOException(message)

internal enum class FailureKind { RETRYABLE, PERMANENT }

/**
 * Decides whether a failed network operation is worth retrying later.
 * Connectivity problems and transient server errors are retryable; client errors are not.
 */
internal fun classifyFailure(error: Throwable): FailureKind = when (error) {
    is SessionExpiredException -> FailureKind.PERMANENT
    is HttpException ->
        if (error.code == 401 || error.code == 408 || error.code == 425 ||
            error.code == 429 || error.code >= 500
        ) FailureKind.RETRYABLE else FailureKind.PERMANENT
    is IOException -> FailureKind.RETRYABLE
    else -> FailureKind.PERMANENT
}

/** Growing delay between status polls: 3 s, 4.5 s, 6.75 s ... capped at [maxMs]. */
internal class PollBackoff(
    private val initialMs: Long = 3_000L,
    private val maxMs: Long = 15_000L,
    private val factor: Double = 1.5
) {
    private var current = initialMs

    fun next(): Long {
        val value = current
        current = min(maxMs, (current * factor).toLong())
        return value
    }

    fun reset() {
        current = initialMs
    }
}
