package com.saurabhtiwari.voicetranscriber

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException

/**
 * Public client configuration shared with the web application.
 * These values are public project identifiers/keys; RLS and the user's
 * Supabase access token provide authorization. Never place service-role keys here.
 */
object WorkspaceConfig {
    val SUPABASE_URL = BuildConfig.SUPABASE_URL
    val SUPABASE_PUBLISHABLE_KEY = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    val API_BASE_URL = BuildConfig.API_BASE_URL
    const val AUDIO_BUCKET = "meeting-audio"
    const val AUTH_REDIRECT_URI = "meetingworkspace://auth/callback"
}

/** Transcript of one finished live chunk. [failed] chunks carry no text. */
data class LiveTextChunk(
    val index: Int,
    val startSeconds: Double,
    val text: String,
    val failed: Boolean
)

private fun JSONObject.toWorkspaceFeatureFlags() = WorkspaceFeatureFlags(
    liveTranscription = optBoolean("live_transcription", false),
    sharedGpuTranscription = optBoolean("shared_gpu_transcription", false),
    meetingNotes = optBoolean("meeting_notes", false),
    meetingAssistant = optBoolean("meeting_assistant", false),
    cloudInference = optBoolean("cloud_inference", false)
)

/** Matches the database's 500-character limit on meeting titles. */
private const val MAX_TITLE_LENGTH = 500

private val SUPPORTED_TRANSLATION_LANGUAGES = setOf(
    "hi", "mr", "bn", "gu", "ta", "te", "kn", "ml", "pa", "ur",
    "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pt", "ru", "zh"
)

/** Asks PostgREST to return the affected rows, so "nothing changed" (blocked by RLS) is detectable. */
private val RETURN_ROWS = mapOf("Prefer" to "return=representation")

/** AES-GCM encryption with a non-exportable Android Keystore key. */
internal class KeystoreBox(private val alias: String) {
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(alias)) return keyStore.getKey(alias, null) as SecretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    /** @throws GeneralSecurityException if the key is gone or the data was tampered with. */
    fun decrypt(encoded: String): String {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        if (payload.size <= 12) throw GeneralSecurityException("Stored value is too short.")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, payload.copyOfRange(0, 12)))
        return String(cipher.doFinal(payload.copyOfRange(12, payload.size)), StandardCharsets.UTF_8)
    }
}

class SecureSessionStore(context: Context) : SessionPersistence {
    private val preferences = context.applicationContext.getSharedPreferences(
        "meeting_workspace_session", Context.MODE_PRIVATE
    )
    private val box = KeystoreBox("meeting_workspace_session_key")

    override fun save(session: UserSession) {
        val json = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAtEpochSeconds)
            .put("user_id", session.userId)
            .put("email", session.email)
        preferences.edit().putString("session", box.encrypt(json.toString())).apply()
    }

    /**
     * Returns null when nothing usable is stored. Only data that can never be read again
     * (key invalidated, corrupted ciphertext) is deleted; a transient Keystore hiccup keeps it.
     */
    override fun load(): UserSession? {
        val encoded = preferences.getString("session", null) ?: return null
        return try {
            val json = JSONObject(box.decrypt(encoded))
            UserSession(
                accessToken = json.getString("access_token"),
                refreshToken = json.optString("refresh_token"),
                expiresAtEpochSeconds = json.optLong("expires_at"),
                userId = json.getString("user_id"),
                email = json.optString("email")
            )
        } catch (_: GeneralSecurityException) {
            clear(); null
        } catch (_: JSONException) {
            clear(); null
        } catch (_: IllegalArgumentException) {
            clear(); null
        } catch (_: Exception) {
            null
        }
    }

    override fun clear() {
        preferences.edit().remove("session").apply()
    }
}

/** Holds the PKCE code verifier between "email me a link" and "link opened". */
class PkceVerifierStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "meeting_workspace_pkce", Context.MODE_PRIVATE
    )
    private val box = KeystoreBox("meeting_workspace_session_key")

    fun save(verifier: String) {
        val json = JSONObject().put("v", verifier).put("t", System.currentTimeMillis())
        preferences.edit().putString("pending", box.encrypt(json.toString())).apply()
    }

    fun load(): String? {
        val encoded = preferences.getString("pending", null) ?: return null
        return try {
            val json = JSONObject(box.decrypt(encoded))
            if (System.currentTimeMillis() - json.getLong("t") > MAX_AGE_MS) { clear(); null }
            else json.getString("v")
        } catch (_: Exception) {
            null
        }
    }

    fun clear() {
        preferences.edit().remove("pending").apply()
    }

    private companion object {
        const val MAX_AGE_MS = 60L * 60L * 1000L
    }
}

data class WorkspaceFeatureFlags(
    val liveTranscription: Boolean,
    val sharedGpuTranscription: Boolean,
    val meetingNotes: Boolean,
    val meetingAssistant: Boolean,
    val cloudInference: Boolean
)

/**
 * Uses the same Supabase Auth project and versioned FastAPI contract as the web client.
 *
 * Authentication is handled centrally: every authenticated call goes through [authed], which
 * refreshes an expiring token first, and on a 401 refreshes once and retries once. The saved
 * session is only discarded when the auth server explicitly rejects the refresh token, never
 * because the device happens to be offline.
 */
data class OfflineTranscriptSyncResult(val meetingId: String, val transcriptId: String)

class WorkspaceBackend(context: Context) : OfflineTranscriptSyncBackend {
    private val appContext = context.applicationContext
    private val sessionStore = SecureSessionStore(appContext)
    private val pkceStore = PkceVerifierStore(appContext)
    private val devicePreferences = appContext.getSharedPreferences("meeting_workspace_device", Context.MODE_PRIVATE)
    private val sessions = SessionManager(
        persistence = sessionStore,
        refresher = { current ->
            withContext(Dispatchers.IO) {
                requestJson(
                    "POST",
                    WorkspaceConfig.SUPABASE_URL + "/auth/v1/token?grant_type=refresh_token",
                    headers = publicHeaders,
                    body = JSONObject().put("refresh_token", current.refreshToken)
                )
            }.toSession(previous = current)
        }
    )

    private val publicHeaders get() = mapOf("apikey" to WorkspaceConfig.SUPABASE_PUBLISHABLE_KEY)

    /** The saved user id without touching the network, or null when signed out. */
    override suspend fun savedUserId(): String? = sessions.active()?.userId

    suspend fun sendMagicLink(email: String) = withContext(Dispatchers.IO) {
        val pkce = Pkce.generate()
        val redirect = URLEncoder.encode(WorkspaceConfig.AUTH_REDIRECT_URI, "UTF-8")
        val body = JSONObject()
            .put("email", email.trim())
            .put("create_user", true)
            .put("code_challenge", pkce.challenge)
            .put("code_challenge_method", "s256")
        requestJson(
            "POST",
            WorkspaceConfig.SUPABASE_URL + "/auth/v1/otp?redirect_to=" + redirect,
            headers = publicHeaders,
            body = body
        )
        // Saved only after the request succeeded so a failure cannot clobber a pending link.
        pkceStore.save(pkce.verifier)
        Unit
    }

    /**
     * Completes the PKCE flow: the emailed link carries a one-time `code` that is useless without
     * the verifier that only this device holds, so another app that intercepts the custom-scheme
     * link cannot sign anyone in with it.
     */
    suspend fun completeMagicLink(callback: Uri): UserSession = withContext(Dispatchers.IO) {
        val parameters = linkedMapOf<String, String>()
        callback.queryParameterNames.forEach { name ->
            callback.getQueryParameter(name)?.let { parameters[name] = it }
        }
        val fragment = callback.fragment.orEmpty().removePrefix("#")
        if (fragment.isNotBlank()) {
            // Auth errors (expired link etc.) arrive in the fragment. Never read tokens from here.
            val fragmentUri = Uri.parse("https://callback.invalid/?" + fragment)
            fragmentUri.queryParameterNames.forEach { name ->
                if (name.startsWith("error")) fragmentUri.getQueryParameter(name)?.let { parameters[name] = it }
            }
        }
        val authError = parameters["error_description"] ?: parameters["error"]
        if (!authError.isNullOrBlank()) throw IOException(authError.replace('+', ' '))

        val code = parameters["code"]?.takeIf { it.isNotBlank() }
            ?: throw IOException("The sign-in link did not contain a valid code. Open the newest link from your email on this phone.")
        val verifier = pkceStore.load()
            ?: throw IOException("This sign-in link was requested on another device or has expired. Request a new link on this phone.")

        val token = try {
            requestJson(
                "POST",
                WorkspaceConfig.SUPABASE_URL + "/auth/v1/token?grant_type=pkce",
                headers = publicHeaders,
                body = JSONObject().put("auth_code", code).put("code_verifier", verifier)
            )
        } catch (error: HttpException) {
            if (error.code in 400..499) pkceStore.clear() // the code is single-use; start over
            throw error
        }
        pkceStore.clear()
        token.toSession(previous = null).also { saved -> sessions.adopt(saved) }
    }

    /**
     * Loads the saved session. If its token is (nearly) expired it is refreshed; when that fails
     * only because the device is offline the saved session is still returned so local features
     * keep working. Returns null only when signed out or the refresh token was rejected.
     */
    suspend fun restoreSession(): UserSession? = sessions.restore()

    suspend fun signOut() {
        val token = sessions.current()?.accessToken
        try {
            if (token != null) {
                withContext(Dispatchers.IO) {
                    requestText("POST", WorkspaceConfig.SUPABASE_URL + "/auth/v1/logout", publicHeaders, bearerToken = token)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Best effort: signing out must work offline too.
        } finally {
            sessions.invalidate()
            pkceStore.clear()
        }
    }

    /** Runs an authenticated request; see [SessionManager.authed]. */
    private suspend fun <T> authed(block: suspend (accessToken: String) -> T): T = sessions.authed(block)

    suspend fun loadCustomVocabulary(): String = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/user",
            headers = publicHeaders,
            bearerToken = token
        ).optJSONObject("user_metadata")?.optString("custom_vocabulary").orEmpty()
    }

    suspend fun saveCustomVocabulary(vocabulary: String) = authed { token ->
        require(vocabulary.length <= 2000) { "Custom vocabulary must be 2,000 characters or fewer." }
        requestJson(
            "PUT",
            WorkspaceConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/user",
            headers = publicHeaders,
            bearerToken = token,
            body = JSONObject().put(
                "data",
                JSONObject().put("custom_vocabulary", vocabulary.trim())
            )
        )
    }

    suspend fun loadFeatureFlags(): WorkspaceFeatureFlags = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/features", bearerToken = token).toWorkspaceFeatureFlags()
    }

    suspend fun loadPrivacyRetention(): PrivacyRetentionPreferences = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/privacy/retention",
            bearerToken = token
        ).toPrivacyRetentionPreferences()
    }

    suspend fun savePrivacyRetention(preferences: PrivacyRetentionPreferences): PrivacyRetentionPreferences =
        authed { token ->
            val body = JSONObject()
                .put("audio_retention_days", preferences.audioRetentionDays)
                .put("transcript_retention_days", preferences.transcriptRetentionDays)
                .put("embedding_retention_days", preferences.embeddingRetentionDays)
            requestJson(
                "PUT",
                WorkspaceConfig.API_BASE_URL + "/api/v1/privacy/retention",
                bearerToken = token,
                body = body
            ).toPrivacyRetentionPreferences()
        }

    suspend fun exportAccountData(): String = authed { token ->
        requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/account/export",
            bearerToken = token
        )
    }

    suspend fun deleteAccount() = authed { token ->
        requestJson(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/account/me",
            bearerToken = token,
            body = JSONObject().put("confirmation", "DELETE MY ACCOUNT")
        )
    }
    suspend fun loadRecordings(): List<RecordingItem> {
        val userId = sessions.active()?.userId ?: throw SessionExpiredException()
        val jobsUrl = Uri.parse(WorkspaceConfig.SUPABASE_URL + "/rest/v1/transcription_jobs")
            .buildUpon()
            .appendQueryParameter(
                "select",
                "id,status,source,filename,created_at,updated_at,meeting_id,transcript_id,error_code"
            )
            .appendQueryParameter("owner_id", "eq.$userId")
            .appendQueryParameter("order", "created_at.desc")
            .appendQueryParameter("limit", "100")
            .build().toString()
        val meetingsUrl = Uri.parse(WorkspaceConfig.SUPABASE_URL + "/rest/v1/meetings")
            .buildUpon()
            .appendQueryParameter("select", "id,title,source,created_at")
            .appendQueryParameter("owner_id", "eq.$userId")
            .appendQueryParameter("order", "created_at.desc")
            .appendQueryParameter("limit", "100")
            .build().toString()

        val (jobsText, meetingsText) = coroutineScope {
            val jobsRequest = async { authed { token -> requestText("GET", jobsUrl, publicHeaders, bearerToken = token) } }
            val meetingsRequest = async { authed { token -> requestText("GET", meetingsUrl, publicHeaders, bearerToken = token) } }
            jobsRequest.await() to meetingsRequest.await()
        }
        val jobs = JSONArray(jobsText)
        val meetings = JSONArray(meetingsText)
        val meetingById = mutableMapOf<String, JSONObject>()
        for (index in 0 until meetings.length()) {
            val row = meetings.getJSONObject(index)
            meetingById[row.getString("id")] = row
        }
        val linkedMeetingIds = mutableSetOf<String>()
        val result = mutableListOf<RecordingItem>()
        for (index in 0 until jobs.length()) {
            val row = jobs.getJSONObject(index)
            val meetingId = row.optNullableString("meeting_id")
            if (meetingId != null) linkedMeetingIds.add(meetingId)
            val linkedMeeting = meetingId?.let(meetingById::get)
            result += RecordingItem(
                id = row.getString("id"),
                title = linkedMeeting?.optString("title")?.takeIf { !it.isNullOrBlank() }
                    ?: row.optString("filename", "Audio recording"),
                status = row.optString("status", "queued"),
                source = row.optString("source"),
                createdAt = row.optString("created_at"),
                meetingId = meetingId,
                transcriptId = row.optNullableString("transcript_id"),
                errorCode = row.optNullableString("error_code"),
                updatedAt = row.optNullableString("updated_at")
            )
        }
        for (index in 0 until meetings.length()) {
            val row = meetings.getJSONObject(index)
            val meetingId = row.getString("id")
            if (meetingId !in linkedMeetingIds) {
                result += RecordingItem(
                    id = "meeting:$meetingId",
                    title = row.optString("title", "Untitled meeting"),
                    status = "succeeded",
                    source = row.optString("source"),
                    createdAt = row.optString("created_at"),
                    meetingId = meetingId,
                    transcriptId = null
                )
            }
        }
        return result.sortedByDescending { it.createdAt }
    }

    /**
     * Creates the job, uploads the audio and completes the upload. Each step is its own
     * authenticated call, so a token refresh never re-creates the job.
     */
    suspend fun createCloudUpload(
        file: File,
        fileName: String,
        contentType: String,
        language: String?,
        model: String? = null,
        initialPrompt: String? = null,
        idempotencyKey: String = UUID.randomUUID().toString(),
        onJobCreated: (jobId: String) -> Unit = {},
        onProgress: (sentBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): CloudJob {
        require(file.isFile && file.length() > 0L) { "The selected recording is empty or unavailable." }
        require(file.length() <= 50L * 1024L * 1024L) { "This workspace accepts audio files up to 50 MiB." }
        val createBody = JSONObject()
            .put("filename", fileName)
            .put("content_type", contentType)
            .put("source", "android_upload")
            .put("language", language ?: JSONObject.NULL)
            .put("model", model ?: JSONObject.NULL)
            .put("initial_prompt", initialPrompt?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        val uploadSession = authed { token ->
            requireFeatureEnabled(token, "shared_gpu_transcription")
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/transcriptions/upload",
                headers = mapOf("Idempotency-Key" to idempotencyKey),
                bearerToken = token,
                body = createBody
            )
        }
        val jobId = uploadSession.getJSONObject("job").getString("job_id")
        onJobCreated(jobId) // lets the caller cancel the job even while the upload is still running
        val uploadUrl = uploadSession.getString("upload_url")
        if (uploadSession.optBoolean("audio_object_exists", false)) {
            onProgress(file.length(), file.length())
        } else {
            authed { token -> uploadSignedFile(uploadUrl, file, contentType, token, onProgress) }
        }
        return authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/transcriptions/$jobId/complete-upload",
                bearerToken = token,
                body = JSONObject()
            )
        }.toCloudJob()
    }

    suspend fun getCloudJob(jobId: String): CloudJob = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/transcriptions/$jobId", bearerToken = token)
    }.toCloudJob()

    suspend fun cancelCloudJob(jobId: String): CloudJob = authed { token ->
        requestJson(
            "POST", WorkspaceConfig.API_BASE_URL + "/api/v1/transcriptions/$jobId/cancel",
            bearerToken = token, body = JSONObject()
        )
    }.toCloudJob()

    suspend fun getMeeting(meetingId: String): MeetingDetail = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId", bearerToken = token)
    }.toMeetingDetail()

    /** Queues an owner-authenticated translation on the Windows Local Agent only. */
    suspend fun createTranscriptTranslation(
        meetingId: String,
        transcriptId: String,
        targetLanguage: String
    ): TranscriptTranslation = authed { token ->
        require(meetingId.isNotBlank() && transcriptId.isNotBlank()) {
            "A saved meeting transcript is required before translation."
        }
        require(targetLanguage in SUPPORTED_TRANSLATION_LANGUAGES) {
            "Choose one of the supported translation languages."
        }
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId/transcript-translations",
            headers = mapOf("Idempotency-Key" to UUID.randomUUID().toString()),
            bearerToken = token,
            body = JSONObject()
                .put("transcript_id", transcriptId)
                .put("target_language", targetLanguage)
        ).toTranscriptTranslation()
    }

    /** Polls the durable translation record; no client-side inference or cloud fallback. */
    suspend fun getTranscriptTranslation(
        meetingId: String,
        translationId: String
    ): TranscriptTranslation = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL +
                "/api/v1/meetings/$meetingId/transcript-translations/$translationId",
            bearerToken = token
        ).toTranscriptTranslation()
    }

    /** Persists a meeting-scoped speaker label through the owner-authenticated API. */
    suspend fun setSpeakerDisplayName(meetingId: String, speakerId: String, name: String) {
        require(meetingId.isNotBlank() && speakerId.isNotBlank()) { "A meeting and speaker are required." }
        val clean = name.trim().take(SpeakerAliasStore.MAX_NAME_LENGTH)
        authed { token ->
            val url = WorkspaceConfig.API_BASE_URL +
                "/api/v1/meetings/$meetingId/speakers/labels/$speakerId"
            if (clean.isEmpty()) {
                requestJson("DELETE", url, bearerToken = token)
            } else {
                requestJson(
                    "PUT",
                    url,
                    bearerToken = token,
                    body = JSONObject().put("display_name", clean)
                )
            }
        }
    }

    // ---- rename / delete / search (Supabase Data API; owner-scoped by row-level security) ----------

    /** Renames a meeting. @throws IOException if the server did not change a row (e.g. not permitted). */
    suspend fun renameMeeting(meetingId: String, title: String) {
        val userId = sessions.active()?.userId ?: throw SessionExpiredException()
        val clean = title.trim().take(MAX_TITLE_LENGTH)
        require(clean.isNotEmpty()) { "A title is required." }
        val url = PostgrestUrl.build(
            WorkspaceConfig.SUPABASE_URL + "/rest/v1/meetings",
            "id" to "eq.$meetingId", "owner_id" to "eq.$userId"
        )
        val changed = authed { token ->
            requestText("PATCH", url, publicHeaders + RETURN_ROWS, token, JSONObject().put("title", clean).toString())
        }
        if (rowCount(changed) == 0) throw IOException("This recording could not be renamed. Check that you own it.")
    }

    /**
     * Deletes a meeting and the transcription jobs that point at it. The meeting row is what the
     * server cascades from; audio objects in storage are not removed by this call.
     * @throws IOException if the server did not delete the meeting (e.g. not permitted).
     */
    suspend fun deleteMeeting(meetingId: String) {
        val userId = sessions.active()?.userId ?: throw SessionExpiredException()
        val jobsUrl = PostgrestUrl.build(
            WorkspaceConfig.SUPABASE_URL + "/rest/v1/transcription_jobs",
            "meeting_id" to "eq.$meetingId", "owner_id" to "eq.$userId"
        )
        try {
            // Jobs reference the meeting, so they go first. Best effort: if this is refused, the meeting delete decides.
            authed { token -> requestText("DELETE", jobsUrl, publicHeaders, token) }
        } catch (_: HttpException) {
        }
        val meetingUrl = PostgrestUrl.build(
            WorkspaceConfig.SUPABASE_URL + "/rest/v1/meetings",
            "id" to "eq.$meetingId", "owner_id" to "eq.$userId"
        )
        val deleted = authed { token -> requestText("DELETE", meetingUrl, publicHeaders + RETURN_ROWS, token) }
        if (rowCount(deleted) == 0) throw IOException("This recording could not be deleted. Check that you own it.")
    }

    /** Removes a job that never produced a meeting (failed or cancelled). */
    suspend fun deleteJob(jobId: String) {
        val userId = sessions.active()?.userId ?: throw SessionExpiredException()
        val url = PostgrestUrl.build(
            WorkspaceConfig.SUPABASE_URL + "/rest/v1/transcription_jobs",
            "id" to "eq.$jobId", "owner_id" to "eq.$userId"
        )
        val deleted = authed { token -> requestText("DELETE", url, publicHeaders + RETURN_ROWS, token) }
        if (rowCount(deleted) == 0) throw IOException("This job could not be removed.")
    }

    suspend fun updateMeetingTranscript(meetingId: String, content: String) {
        require(content.isNotBlank()) { "Transcript text cannot be empty." }
        authed { token ->
            requestJson(
                "PATCH",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/transcript",
                bearerToken = token,
                body = JSONObject().put("content", content)
            )
        }
    }

    // ---- Phase 6 contextual location intelligence (all calls use the authenticated API) ----

    suspend fun getLocationPreferences(): JSONObject = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/locations/preferences", bearerToken = token)
    }

    suspend fun updateLocationPreferences(enabled: Boolean, allowExact: Boolean): JSONObject = authed { token ->
        requestJson(
            "PATCH",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/preferences",
            bearerToken = token,
            body = JSONObject().put("enabled", enabled).put("allow_exact", allowExact)
        )
    }

    suspend fun getMeetingLocationConsent(meetingId: String): JSONObject? = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}/consent",
            bearerToken = token
        )
        if (response.isBlank() || response == "null") null else JSONObject(response)
    }

    suspend fun updateMeetingLocationConsent(
        meetingId: String,
        enabled: Boolean,
        allowExact: Boolean
    ): JSONObject = authed { token ->
        requestJson(
            "PUT",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}/consent",
            bearerToken = token,
            body = JSONObject().put("enabled", enabled).put("allow_exact", allowExact)
        )
    }

    suspend fun createMeetingLocationSnapshot(
        meetingId: String,
        boundary: String,
        precision: String,
        latitude: Double?,
        longitude: Double?,
        venueLabel: String?,
        source: String,
        idempotencyKey: String = UUID.randomUUID().toString(),
        // ISO-8601 instant when the location was captured. Required by the API for device-location snapshots.
        capturedAt: String? = null
    ): JSONObject = authed { token ->
        val body = JSONObject()
            .put("boundary", boundary)
            .put("precision", precision)
            .put("latitude", latitude ?: JSONObject.NULL)
            .put("longitude", longitude ?: JSONObject.NULL)
            .put("venue_label", venueLabel?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("source", source)
            .put("idempotency_key", idempotencyKey)
        if (capturedAt != null) body.put("captured_at", capturedAt)
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}/snapshots",
            bearerToken = token,
            body = body
        )
    }

    suspend fun loadMeetingLocationSnapshots(meetingId: String): JSONArray = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}/snapshots",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun searchMeetingLocations(
        query: String? = null,
        from: String? = null,
        to: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        radiusMeters: Double? = null,
        entityId: String? = null,
        limit: Int = 100
    ): JSONArray = authed { token ->
        val builder = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/locations/search").buildUpon()
        query?.takeIf { it.isNotBlank() }?.let { builder.appendQueryParameter("q", it) }
        from?.let { builder.appendQueryParameter("from", it) }
        to?.let { builder.appendQueryParameter("to", it) }
        latitude?.let { builder.appendQueryParameter("latitude", it.toString()) }
        longitude?.let { builder.appendQueryParameter("longitude", it.toString()) }
        radiusMeters?.let { builder.appendQueryParameter("radius_meters", it.toString()) }
        entityId?.let { builder.appendQueryParameter("entity_id", it) }
        builder.appendQueryParameter("limit", limit.coerceIn(1, 500).toString())
        val response = requestText("GET", builder.build().toString(), bearerToken = token)
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun associateLocationWithEntity(
        snapshotId: String,
        entityId: String,
        associationType: String
    ): JSONObject = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/snapshots/${URLEncoder.encode(snapshotId, "UTF-8")}/associations",
            bearerToken = token,
            body = JSONObject().put("entity_id", entityId).put("association_type", associationType)
        )
    }

    suspend fun removeLocationEntityAssociation(snapshotId: String, entityId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/snapshots/${URLEncoder.encode(snapshotId, "UTF-8")}/associations/${URLEncoder.encode(entityId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    suspend fun getLocationAwareBriefing(entityId: String): JSONObject = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/briefings/${URLEncoder.encode(entityId, "UTF-8")}",
            bearerToken = token
        )
    }

    suspend fun getLocationTravelTimeline(from: String? = null, to: String? = null): JSONArray = authed { token ->
        val builder = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/locations/travel-timeline").buildUpon()
        from?.let { builder.appendQueryParameter("from", it) }
        to?.let { builder.appendQueryParameter("to", it) }
        val response = requestText("GET", builder.build().toString(), bearerToken = token)
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun exportLocationData(): JSONObject = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/locations/export", bearerToken = token)
    }

    suspend fun deleteLocationSnapshot(snapshotId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/snapshots/${URLEncoder.encode(snapshotId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    suspend fun deleteMeetingLocationData(meetingId: String): JSONObject = authed { token ->
        requestJson(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}",
            bearerToken = token
        )
    }

    suspend fun deleteAllLocationData(): JSONObject = authed { token ->
        requestJson("DELETE", WorkspaceConfig.API_BASE_URL + "/api/v1/locations", bearerToken = token)
    }

    // ---- Phase 6 completion: venues (P6-03), in-record map (P6-04), conference/offsite events (P6-08) ----

    suspend fun getMeetingLocationMap(meetingId: String): JSONObject = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/meetings/${URLEncoder.encode(meetingId, "UTF-8")}/map",
            bearerToken = token
        )
    }

    suspend fun loadLocationVenues(): JSONArray = authed { token ->
        val response = requestText("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/locations/venues", bearerToken = token)
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun createLocationVenue(snapshotId: String, name: String): JSONObject = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/venues",
            bearerToken = token,
            body = JSONObject().put("snapshot_id", snapshotId).put("name", name.trim())
        )
    }

    suspend fun deleteLocationVenue(venueId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/venues/${URLEncoder.encode(venueId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    /** Suggestions list only the caller's own saved venues near the snapshot; nothing is applied. */
    suspend fun suggestLocationVenues(snapshotId: String): JSONArray = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/snapshots/${URLEncoder.encode(snapshotId, "UTF-8")}/venue-suggestions",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun applyLocationVenue(snapshotId: String, venueId: String): JSONObject = authed { token ->
        requestJson(
            "PUT",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/snapshots/${URLEncoder.encode(snapshotId, "UTF-8")}/venue",
            bearerToken = token,
            body = JSONObject().put("venue_id", venueId)
        )
    }

    suspend fun loadLocationEvents(): JSONArray = authed { token ->
        val response = requestText("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events", bearerToken = token)
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun createLocationEvent(
        name: String,
        kind: String,
        startsOn: String,
        endsOn: String,
        timezone: String,
        venueLabel: String?
    ): JSONObject = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events",
            bearerToken = token,
            body = JSONObject()
                .put("name", name.trim())
                .put("kind", kind)
                .put("starts_on", startsOn.trim())
                .put("ends_on", endsOn.trim())
                .put("timezone", timezone.trim())
                .put("venue_label", venueLabel?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        )
    }

    suspend fun attachMeetingToLocationEvent(eventId: String, meetingId: String) = authed { token ->
        requestText(
            "PUT",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events/${URLEncoder.encode(eventId, "UTF-8")}/meetings/${URLEncoder.encode(meetingId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    suspend fun detachMeetingFromLocationEvent(eventId: String, meetingId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events/${URLEncoder.encode(eventId, "UTF-8")}/meetings/${URLEncoder.encode(meetingId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    suspend fun deleteLocationEvent(eventId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events/${URLEncoder.encode(eventId, "UTF-8")}",
            bearerToken = token
        )
        Unit
    }

    suspend fun getLocationEventBriefing(eventId: String): JSONObject = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/locations/events/${URLEncoder.encode(eventId, "UTF-8")}/briefing",
            bearerToken = token
        )
    }

    /**
     * Runs a question on the durable assistant job queue and waits for the result. [meetingId] limits it to one
     * meeting; [meetingIds] limits it to up to [AssistantReports.MAX_MEETINGS] selected meetings (reports and
     * analysis). With neither, the API picks candidate meetings from the whole library.
     */
    suspend fun askMeetings(
        question: String,
        meetingId: String? = null,
        meetingIds: List<String>? = null
    ): JSONObject =
        withContext(Dispatchers.IO) {
            authed { token ->
                requireFeatureEnabled(token, "meeting_assistant")
                val cleanQuestion = question.trim()
                require(cleanQuestion.length >= 3) { "Enter a question with at least three characters." }
                require(cleanQuestion.length <= AssistantReports.MAX_QUESTION_CHARS) {
                    "Shorten the question to ${AssistantReports.MAX_QUESTION_CHARS} characters or fewer."
                }
                val body = JSONObject().put("question", cleanQuestion)
                if (!meetingId.isNullOrBlank()) {
                    body.put("meeting_id", meetingId)
                } else if (!meetingIds.isNullOrEmpty()) {
                    val unique = meetingIds.filter { it.isNotBlank() }.distinct()
                    require(unique.isNotEmpty()) { "Select at least one meeting." }
                    require(unique.size <= AssistantReports.MAX_MEETINGS) {
                        "Select at most ${AssistantReports.MAX_MEETINGS} meetings."
                    }
                    body.put("meeting_ids", JSONArray(unique))
                }
                val base = WorkspaceConfig.API_BASE_URL.trimEnd('/')
                val created = requestJson(
                    "POST",
                    "$base/api/v1/assistant/jobs",
                    publicHeaders,
                    token,
                    body
                )
                val jobId = created.optString("job_id")
                if (jobId.isBlank()) throw IOException("The assistant queue did not return a job ID.")
                repeat(180) {
                    delay(1500)
                    currentCoroutineContext().ensureActive()
                    val state = requestJson(
                        "GET",
                        "$base/api/v1/assistant/jobs/${URLEncoder.encode(jobId, "UTF-8")}",
                        publicHeaders,
                        token
                    )
                    when (state.optString("status")) {
                        "succeeded" -> return@authed state.optJSONObject("result")
                            ?: throw IOException("The assistant job completed without a result.")
                        "failed", "cancelled" -> throw IOException(
                            state.optString("error_code").ifBlank { "The local assistant worker failed." }
                        )
                    }
                }
                throw IOException("The assistant is still processing. Refresh and retry shortly.")
            }
        }

    /**
     * Saves an answer, report or analysis to the owner-scoped store. [sourceMeetingIds] are the meetings a report
     * was generated from; they are saved alongside any cited meetings (the API requires at least one, and checks
     * that the owner owns each). Text is clamped to the API's field limits.
     */
    suspend fun saveAssistantAnswer(
        question: String,
        result: JSONObject,
        title: String = "Saved meeting answer",
        sourceMeetingIds: List<String> = emptyList()
    ): JSONObject =
        withContext(Dispatchers.IO) {
            authed { token ->
                val citations = result.optJSONArray("citations") ?: JSONArray()
                val meetingIds = JSONArray()
                val seen = mutableSetOf<String>()
                for (index in 0 until citations.length()) {
                    val meetingId = citations.optJSONObject(index)?.optString("meeting_id").orEmpty()
                    if (meetingId.isNotBlank() && seen.add(meetingId)) meetingIds.put(meetingId)
                }
                for (meetingId in sourceMeetingIds) {
                    if (meetingId.isNotBlank() && seen.add(meetingId)) meetingIds.put(meetingId)
                }
                require(meetingIds.length() > 0) { "There is no cited meeting evidence to save." }
                require(meetingIds.length() <= AssistantReports.MAX_MEETINGS) {
                    "A saved answer can reference at most ${AssistantReports.MAX_MEETINGS} meetings."
                }
                val body = JSONObject()
                    .put("title", title.trim().ifBlank { "Saved meeting answer" }.take(300))
                    .put("question", question.trim().take(AssistantReports.MAX_QUESTION_CHARS))
                    .put("answer", result.optString("answer").take(20_000))
                    .put("citations", citations)
                    .put("meeting_ids", meetingIds)
                    .put("confidence", result.optString("confidence", "low"))
                    .put("prompt_version", result.optString("prompt_version"))
                requestJson(
                    "POST",
                    WorkspaceConfig.API_BASE_URL.trimEnd('/') + "/api/v1/assistant/answers",
                    publicHeaders,
                    token,
                    body
                )
            }
        }

    suspend fun listSavedAssistantAnswers(): JSONArray = withContext(Dispatchers.IO) {
        authed { token ->
            val text = requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL.trimEnd('/') + "/api/v1/assistant/answers",
                publicHeaders,
                token
            )
            if (text.isBlank()) JSONArray() else JSONArray(text)
        }
    }

    suspend fun deleteSavedAssistantAnswer(answerId: String) = withContext(Dispatchers.IO) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL.trimEnd('/') +
                    "/api/v1/assistant/answers/${URLEncoder.encode(answerId, "UTF-8")}",
                publicHeaders,
                token
            )
        }
    }

    suspend fun createMeetingAudioClip(meetingId: String, clip: AudioClip, file: File): AudioClip {
        require(file.isFile && file.length() > 0L) { "The generated audio clip is empty or unavailable." }
        require(file.length() <= 50L * 1024L * 1024L) { "This workspace accepts audio clips up to 50 MiB." }
        val session = authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/clips",
                bearerToken = token,
                body = JSONObject()
                    .put("id", clip.id)
                    .put("label", clip.label)
                    .put("start_ms", clip.startMs)
                    .put("end_ms", clip.endMs)
                    .put("content_type", "audio/wav")
            )
        }
        val uploadUrl = session.getString("upload_url")
        authed { token -> uploadSignedFile(uploadUrl, file, "audio/wav", token) { _, _ -> } }
        return authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/clips/${clip.id}/complete",
                bearerToken = token,
                body = JSONObject()
            ).toWorkspaceAudioClip()
        }
    }

    suspend fun loadMeetingAudioClips(meetingId: String): List<AudioClip> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/clips",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceAudioClip() }
    }

    suspend fun getMeetingAudioClipShareUrl(meetingId: String, clipId: String): String {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/clips",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            if (row.optString("id") == clipId) {
                return row.optString("download_url").takeIf { it.isNotBlank() }
                    ?: throw IOException("This highlight has not finished uploading.")
            }
        }
        throw IOException("The shared highlight could not be found.")
    }

    suspend fun deleteMeetingAudioClip(meetingId: String, clipId: String) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/clips/$clipId",
                bearerToken = token
            )
        }
    }

    suspend fun createMeetingPhotoAttachment(
        meetingId: String,
        file: File,
        filename: String,
        contentType: String
    ): PhotoAttachment {
        require(file.isFile && file.length() > 0L) { "The selected photo is empty or unavailable." }
        require(file.length() <= 10L * 1024L * 1024L) { "Photos must be no larger than 10 MiB." }
        require(contentType in setOf("image/jpeg", "image/png", "image/webp")) {
            "Choose a JPEG, PNG or WebP image."
        }
        val photoId = UUID.randomUUID().toString().lowercase()
        val session = authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/photos",
                bearerToken = token,
                body = JSONObject()
                    .put("id", photoId)
                    .put("filename", filename)
                    .put("content_type", contentType)
                    .put("size_bytes", file.length())
            )
        }
        try {
            return authed { token ->
                uploadSignedFile(
                    session.getString("upload_url"),
                    file,
                    contentType,
                    token
                ) { _, _ -> }
                requestJson(
                    "POST",
                    WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/photos/$photoId/complete",
                    bearerToken = token,
                    body = JSONObject()
                ).toWorkspacePhotoAttachment()
            }
        } catch (error: Exception) {
            runCatching {
                authed { token ->
                    requestText(
                        "DELETE",
                        WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/photos/$photoId",
                        bearerToken = token
                    )
                }
            }
            throw error
        }
    }

    suspend fun loadMeetingPhotoAttachments(meetingId: String): List<PhotoAttachment> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/photos",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspacePhotoAttachment() }
    }

    suspend fun deleteMeetingPhotoAttachment(meetingId: String, photoId: String) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/photos/$photoId",
                bearerToken = token
            )
        }
    }

    private fun JSONObject.toWorkspacePhotoAttachment() = PhotoAttachment(
        id = getString("id"),
        filename = getString("filename"),
        contentType = getString("content_type"),
        sizeBytes = optLong("size_bytes"),
        status = optString("status"),
        downloadUrl = optString("download_url").takeIf { it.isNotBlank() && it != "null" }
    )

    private fun JSONObject.toWorkspaceAudioClip() = AudioClip(
        id = getString("id"),
        label = getString("label"),
        startMs = getInt("start_ms"),
        endMs = getInt("end_ms")
    )

    suspend fun getMeetingAudioDownload(meetingId: String): JSONObject = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/audio",
            bearerToken = token
        )
    }

    suspend fun getMeetingIntelligencePreferences(): JSONObject = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/preferences",
            bearerToken = token
        )
    }

    suspend fun updateAutoGenerateNotes(enabled: Boolean): JSONObject = authed { token ->
        requestJson(
            "PATCH",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/preferences",
            bearerToken = token,
            body = JSONObject().put("auto_generate_notes", enabled)
        )
    }

    suspend fun loadFolders(): List<WorkspaceFolder> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/folders",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceFolder() }
    }

    suspend fun createFolder(name: String): WorkspaceFolder = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/folders",
            bearerToken = token,
            body = JSONObject().put("name", name.trim())
        ).toWorkspaceFolder()
    }

    suspend fun getMeetingFolder(meetingId: String): String? = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/folder",
            bearerToken = token
        ).optNullableString("folder_id")
    }

    suspend fun setMeetingFolder(meetingId: String, folderId: String?) {
        authed { token ->
            requestJson(
                "PUT",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/folder",
                bearerToken = token,
                body = JSONObject().put("folder_id", folderId ?: JSONObject.NULL)
            )
        }
    }

    suspend fun loadTags(): List<WorkspaceTag> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/tags",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceTag() }
    }

    suspend fun createTag(name: String, color: String? = null): WorkspaceTag = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/tags",
            bearerToken = token,
            body = JSONObject()
                .put("name", name.trim())
                .put("color", color ?: JSONObject.NULL)
        ).toWorkspaceTag()
    }

    suspend fun loadMeetingTags(meetingId: String): List<WorkspaceTag> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/tags",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceTag() }
    }

    /**
     * Loads owner-confirmed participant/customer/project/topic metadata for the visible meetings.
     * Suggested or rejected observations are excluded by the API facet contract.
     */
    suspend fun loadMeetingSearchFacets(meetingIds: List<String>): Map<String, MeetingFacets> {
        val ids = meetingIds.filter(String::isNotBlank).distinct().take(100)
        if (ids.isEmpty()) return emptyMap()
        val builder = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/library/facets").buildUpon()
        ids.forEach { builder.appendQueryParameter("meeting_ids", it) }
        val response = authed { token ->
            requestText("GET", builder.build().toString(), bearerToken = token)
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        val result = linkedMapOf<String, MeetingFacets>()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val meetingId = row.optString("meeting_id").takeIf(String::isNotBlank) ?: continue
            val name = row.optString("canonical_name").trim().takeIf(String::isNotBlank) ?: continue
            val current = result[meetingId] ?: MeetingFacets()
            result[meetingId] = when (row.optString("entity_type")) {
                "person" -> current.copy(participants = current.participants + name)
                "account" -> current.copy(customers = current.customers + name)
                "project" -> current.copy(projects = current.projects + name)
                "topic" -> current.copy(topics = current.topics + name)
                else -> current
            }
        }
        return result
    }

    suspend fun assignMeetingTag(meetingId: String, tagId: String) {
        authed { token ->
            requestText(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/tags/$tagId",
                bearerToken = token
            )
        }
    }

    suspend fun unassignMeetingTag(meetingId: String, tagId: String) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/tags/$tagId",
                bearerToken = token
            )
        }
    }

    /** Loads and saves timestamped bookmarks and human notes for one meeting. */
    suspend fun loadMeetingMarks(meetingId: String): List<WorkspaceMeetingMark> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/marks",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceMeetingMark() }
    }

    suspend fun createMeetingMark(
        meetingId: String,
        startSeconds: Double,
        label: String = "Bookmark"
    ): WorkspaceMeetingMark = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/marks",
            bearerToken = token,
            body = JSONObject()
                .put("start_seconds", startSeconds.coerceAtLeast(0.0))
                .put("kind", "bookmark")
                .put("label", label)
        ).toWorkspaceMeetingMark()
    }

    suspend fun deleteMeetingMark(meetingId: String, markId: String) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/marks/$markId",
                bearerToken = token
            )
        }
    }

    suspend fun loadHumanNotes(meetingId: String): List<WorkspaceHumanNote> {
        val response = authed { token ->
            requestText(
                "GET",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/human-notes",
                bearerToken = token
            )
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceHumanNote() }
    }

    suspend fun createHumanNote(
        meetingId: String,
        body: String,
        startSeconds: Double?
    ): WorkspaceHumanNote = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/meetings/$meetingId/human-notes",
            bearerToken = token,
            body = JSONObject()
                .put("body", body.trim())
                .put("start_seconds", startSeconds?.coerceAtLeast(0.0) ?: JSONObject.NULL)
        ).toWorkspaceHumanNote()
    }

    /** Loads the signed-in user's cross-meeting action ledger. */
    suspend fun loadActionItems(status: String? = null): List<WorkspaceActionItem> {
        val builder = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/library/actions").buildUpon()
        status?.let { builder.appendQueryParameter("status", it) }
        val response = authed { token ->
            requestText("GET", builder.build().toString(), bearerToken = token)
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toWorkspaceActionItem() }
    }

    /** Uses the API's durable, owner-scoped commitment ledger (never local action state). */
    suspend fun loadCommitments(): List<WorkspaceCommitment> = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/commitments?include_history=false&limit=200",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" }).toWorkspaceCommitments()
    }

    suspend fun reviewCommitment(id: String, reviewState: String): WorkspaceCommitment = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/commitments/$id/review",
            bearerToken = token,
            body = JSONObject().put("review_state", reviewState)
        ).toWorkspaceCommitment()
    }

    suspend fun closeCommitment(id: String, evidence: String): WorkspaceCommitment = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/commitments/$id/close",
            bearerToken = token,
            body = JSONObject().put("closure_evidence", evidence.trim())
        ).toWorkspaceCommitment()
    }

    suspend fun loadCarryForwardSuggestions(meetingId: String): List<WorkspaceCommitment> = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/commitments/carry-forward-suggestions")
            .buildUpon().appendQueryParameter("meeting_id", meetingId).appendQueryParameter("limit", "50").build()
        val response = requestText("GET", url.toString(), bearerToken = token)
        JSONArray(response.ifBlank { "[]" }).toWorkspaceCommitments()
    }

    suspend fun carryForwardCommitment(id: String, meetingId: String): WorkspaceCommitment = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/commitments/$id/carry-forward",
            bearerToken = token,
            body = JSONObject().put("meeting_id", meetingId).put("update_due_date", false)
        ).toWorkspaceCommitment()
    }

    suspend fun loadCommitmentEvents(id: String): List<WorkspaceCommitmentEvent> = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/commitments/$id/events",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" }).toWorkspaceCommitmentEvents()
    }

    suspend fun loadPromiseDelivery(windowDays: Int = 90): PromiseDeliveryReport = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/memory/promise-delivery")
            .buildUpon().appendQueryParameter("window_days", windowDays.toString()).build()
        requestJson("GET", url.toString(), bearerToken = token).toPromiseDeliveryReport()
    }

    // ---- Phase 5: My Actions, approvals, audit/rollback, notifications, push -----------------

    /** P5-11: unified commitments + workflow actions + pending approvals. */
    suspend fun loadMyActions(): MyActionsSnapshot = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/workflows/my-actions", bearerToken = token)
            .toMyActionsSnapshot()
    }

    /** P5-17/P5-22: records the user's explicit decision; the API enforces ownership and state. */
    suspend fun decideWorkflowApproval(approvalId: String, approve: Boolean, reason: String?) = authed { token ->
        val body = JSONObject().put("decision", if (approve) "approved" else "rejected")
        reason?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("reason", it) }
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/workflows/approvals/$approvalId/decision",
            bearerToken = token,
            body = body
        )
    }

    suspend fun loadWorkflowAudit(actionId: String): List<WorkflowAuditEvent> = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/workflows/audit").buildUpon()
            .appendQueryParameter("action_id", actionId).build().toString()
        JSONArray(requestText("GET", url, bearerToken = token).ifBlank { "[]" }).toAuditEvents()
    }

    suspend fun loadWorkflowAttempts(actionId: String): List<WorkflowAttempt> = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/workflows/actions/$actionId/attempts",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" }).toAttempts()
    }

    /** P5-22: proposes a compensating action. It still needs explicit approval before it runs. */
    suspend fun proposeWorkflowRollback(actionId: String, reason: String, idempotencyKey: String) = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/workflows/actions/$actionId/rollback",
            bearerToken = token,
            body = JSONObject()
                .put("reason", reason.trim())
                .put("payload", JSONObject())
                .put("idempotency_key", idempotencyKey)
        )
    }

    suspend fun loadNotifications(status: String = "unread"): List<AppNotification> = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/notifications").buildUpon()
            .appendQueryParameter("status", status).build().toString()
        JSONArray(requestText("GET", url, bearerToken = token).ifBlank { "[]" }).toNotifications()
    }

    suspend fun setNotificationStatus(notificationId: String, status: String) = authed { token ->
        require(status == "read" || status == "dismissed")
        requestJson(
            "PATCH",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notifications/$notificationId",
            bearerToken = token,
            body = JSONObject().put("status", status)
        )
    }

    suspend fun loadNotificationPrefs(): NotificationPrefs = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notifications/preferences",
            bearerToken = token
        ).toNotificationPrefs()
    }

    suspend fun saveNotificationPrefs(prefs: NotificationPrefs): NotificationPrefs = authed { token ->
        requestJson(
            "PUT",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notifications/preferences",
            bearerToken = token,
            body = prefs.toRequestBody()
        ).toNotificationPrefs()
    }

    /** P5-12: registers this device's FCM token. Returns the subscription id used to unregister. */
    suspend fun registerPushSubscription(fcmToken: String, deviceLabel: String): String = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notifications/push-subscriptions",
            bearerToken = token,
            body = JSONObject()
                .put("platform", "android")
                .put("endpoint", Phase5Rules.pushEndpoint(fcmToken))
                .put("device_label", deviceLabel.take(120))
        ).getString("id")
    }

    suspend fun deletePushSubscription(subscriptionId: String) {
        try {
            authed { token ->
                requestText(
                    "DELETE",
                    WorkspaceConfig.API_BASE_URL + "/api/v1/notifications/push-subscriptions/$subscriptionId",
                    bearerToken = token
                )
            }
        } catch (error: HttpException) {
            if (error.code != 404) throw error // already removed server-side
        }
    }

    suspend fun exportCalendarIcs(): String = authed { token ->
        val content = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/calendar/ics",
            headers = mapOf("Accept" to "text/calendar"),
            bearerToken = token
        )
        require(content.isNotBlank()) { "Calendar export returned an empty file." }
        content
    }

    suspend fun loadIntegrationDirectory(): IntegrationDirectory = authed { token ->
        requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/integrations/providers",
            bearerToken = token
        ).toIntegrationDirectory()
    }

    suspend fun startGoogleWorkspaceOAuth(): JSONObject = authed { token ->
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/integrations/oauth/google/start",
            bearerToken = token,
            body = JSONObject()
        )
    }

    suspend fun createIntegrationWebhook(
        name: String,
        targetUrl: String,
        eventTypes: List<String>
    ): JSONObject = authed { token ->
        val cleanName = name.trim()
        val cleanUrl = targetUrl.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 120) { "Enter a webhook name." }
        require(cleanUrl.startsWith("https://", ignoreCase = true)) { "Webhook endpoint must use HTTPS." }
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/integrations/webhooks",
            bearerToken = token,
            body = JSONObject()
                .put("name", cleanName)
                .put("target_url", cleanUrl)
                .put("event_types", JSONArray(eventTypes.distinct()))
        )
    }

    suspend fun deleteIntegrationWebhook(webhookId: String) = authed { token ->
        requestText(
            "DELETE",
            WorkspaceConfig.API_BASE_URL + "/api/v1/integrations/webhooks/$webhookId",
            bearerToken = token
        )
    }

    suspend fun loadSpecialistAgents(): List<SpecialistAgentDescriptor> = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/agents",
            bearerToken = token
        )
        JSONArray(response.ifBlank { "[]" }).toSpecialistAgentDescriptors()
    }

    suspend fun runSpecialistAgent(
        name: String,
        question: String,
        meetingId: String?,
        entityId: String?,
        createProposal: Boolean,
        idempotencyKey: String?
    ): SpecialistAgentResult = authed { token ->
        val cleanQuestion = question.trim()
        require(cleanQuestion.length in 3..4000) { "Enter a question between 3 and 4,000 characters." }
        val meetingIds = JSONArray().apply {
            meetingId?.trim()?.takeIf { it.isNotEmpty() }?.let(::put)
        }
        val body = JSONObject()
            .put("question", cleanQuestion)
            .put("meeting_ids", meetingIds)
            .put("entity_id", entityId?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
            .put("create_proposal", createProposal)
            .put("idempotency_key", if (createProposal) (idempotencyKey ?: UUID.randomUUID().toString()) else JSONObject.NULL)
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/agents/${Uri.encode(name)}/run",
            bearerToken = token,
            body = body
        ).toSpecialistAgentResult()
    }

    /** Loads the owner-scoped daily/weekly Executive Memory briefing. */
    suspend fun loadExecutiveMemoryBriefing(period: String = "week"): ExecutiveMemoryBriefing {
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/memory/briefing")
            .buildUpon()
            .appendQueryParameter("period", period)
            .build()
            .toString()
        val response = authed { token ->
            requestText("GET", url, bearerToken = token)
        }
        return JSONObject(response).toExecutiveMemoryBriefing()
    }

    /**
     * Authenticated pass-through for the complete Executive Memory API surface.
     * Restrict paths to the memory namespace; the API remains the sole owner of memory logic.
     */
    suspend fun memoryRequest(
        path: String,
        method: String = "GET",
        body: JSONObject? = null
    ): String {
        require(path.startsWith("/api/v1/memory")) { "Memory requests must stay within the memory API." }
        return authed { token ->
            requestText(
                method,
                WorkspaceConfig.API_BASE_URL + path,
                bearerToken = token,
                body = body?.toString()
            )
        }
    }

    /** Loads owner-scoped account or project entities for explicit location association. */
    suspend fun loadMemoryEntities(entityType: String): JSONArray = withContext(Dispatchers.IO) {
        require(entityType in setOf("account", "project")) { "Choose an account or project." }
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/memory/entities")
            .buildUpon()
            .appendQueryParameter("entity_type", entityType)
            .appendQueryParameter("limit", "200")
            .build()
            .toString()
        val response = authed { token ->
            requestText("GET", url, bearerToken = token)
        }
        JSONArray(response.ifBlank { "[]" })
    }

    suspend fun reviewMemoryObservation(
        observationId: String,
        reviewState: String,
        content: String? = null
    ) {
        require(reviewState in setOf("confirmed", "corrected", "rejected"))
        if (reviewState == "corrected") require(!content.isNullOrBlank())
        authed { token ->
            val body = JSONObject().put("review_state", reviewState)
            content?.let { body.put("content", it.trim()) }
            requestJson(
                "PATCH",
                WorkspaceConfig.API_BASE_URL + "/api/v1/memory/observations/$observationId/review",
                bearerToken = token,
                body = body
            )
        }
    }

    suspend fun updateMemoryDecision(
        decisionId: String,
        expectedRevision: Int,
        status: String,
        changeNote: String
    ) {
        require(status in setOf("accepted", "rejected", "implemented", "reversed"))
        authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL + "/api/v1/memory/decisions/$decisionId/revisions",
                bearerToken = token,
                body = JSONObject()
                    .put("expected_revision", expectedRevision)
                    .put("status", status)
                    .put("change_note", changeNote.trim().ifBlank { "Reviewed on Android." })
            )
        }
    }

    suspend fun createActionItem(
        meetingId: String,
        text: String,
        assignee: String?,
        dueDate: String?,
        evidenceStartSeconds: Double?
    ): WorkspaceActionItem = authed { token ->
        val body = JSONObject()
            .put("meeting_id", meetingId)
            .put("text", text.trim())
            .put("assignee", assignee?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("due_date", dueDate?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put(
                "evidence_start_seconds",
                evidenceStartSeconds?.let { it } ?: JSONObject.NULL
            )
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/library/actions",
            bearerToken = token,
            body = body
        ).toWorkspaceActionItem()
    }

    suspend fun updateActionStatus(actionId: String, status: String): WorkspaceActionItem =
        authed { token ->
            requestJson(
                "PATCH",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/actions/$actionId",
                bearerToken = token,
                body = JSONObject().put("status", status)
            ).toWorkspaceActionItem()
        }

    suspend fun deleteActionItem(actionId: String) {
        authed { token ->
            requestText(
                "DELETE",
                WorkspaceConfig.API_BASE_URL + "/api/v1/library/actions/$actionId",
                bearerToken = token
            )
        }
    }

    /**
     * Ids of the user's meetings whose transcript contains [term]. Search is a convenience, so a
     * refusal (the table is not readable by this client, or the filter is rejected) yields no
     * server matches rather than an error; matching on titles and on-device text still works.
     */
    suspend fun searchTranscripts(term: String): Set<String> {
        if (term.trim().length < 2) return emptySet()
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/library/search")
            .buildUpon()
            .appendQueryParameter("query", term.trim())
            .appendQueryParameter("limit", "100")
            .build()
            .toString()
        val response = try {
            authed { token -> requestText("GET", url, bearerToken = token) }
        } catch (error: HttpException) {
            if (error.code in 400..499 && error.code != 401) return emptySet()
            throw error
        }
        val rows = JSONArray(response.ifBlank { "[]" })
        return (0 until rows.length())
            .mapNotNull { rows.optJSONObject(it)?.optNullableString("meeting_id") }
            .toSet()
    }

    private fun rowCount(responseText: String): Int =
        if (responseText.isBlank()) 0 else JSONArray(responseText).length()

    override suspend fun syncOfflineTranscript(
        eventId: String,
        title: String,
        startedAt: String,
        endedAt: String,
        transcript: String,
        language: String?
    ): OfflineTranscriptSyncResult {
        val deviceId = devicePreferences.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            devicePreferences.edit().putString("device_id", it).apply()
        }
        val body = JSONObject()
            .put("client_event_id", eventId)
            .put("device_id", deviceId)
            .put("title", title)
            .put("started_at", startedAt)
            .put("ended_at", endedAt)
            .put("transcript", transcript)
            .put("language", language ?: JSONObject.NULL)
            .put("model", WhisperModelManager.MODEL_ID)
        val response = authed { token ->
            requestJson("POST", WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/sync", bearerToken = token, body = body)
        }
        return OfflineTranscriptSyncResult(
            meetingId = response.getString("meeting_id"),
            transcriptId = response.getString("transcript_id")
        )
    }

    override suspend fun markLiveSessionFinalTranscript(
        meetingId: String,
        sessionId: String,
        transcriptId: String
    ) {
        val body = JSONObject().put("transcript_id", transcriptId)
        authed { token ->
            requestJson(
                "POST",
                WorkspaceConfig.API_BASE_URL +
                    "/api/v1/meetings/$meetingId/live-sessions/$sessionId/final-transcript",
                bearerToken = token,
                body = body
            )
        }
    }

    suspend fun loadNotesTemplates(): List<WorkspaceNotesTemplate> = authed { token ->
        val response = requestText(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notes/templates",
            bearerToken = token
        )
        val rows = JSONArray(response.ifBlank { "[]" })
        (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                WorkspaceNotesTemplate(
                    id = row.getString("id"),
                    name = row.getString("name"),
                    description = row.optString("description"),
                    isBuiltin = row.optBoolean("is_builtin")
                )
            }
        }
    }

    suspend fun createNotesTemplate(
        name: String,
        prompt: String,
        sectionNames: List<String>
    ): WorkspaceNotesTemplate = authed { token ->
        val sections = JSONArray()
        sectionNames.forEachIndexed { index, heading ->
            val key = heading.lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "section_${index + 1}" }
            sections.put(JSONObject().put("key", key).put("heading", heading))
        }
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/notes/templates",
            bearerToken = token,
            body = JSONObject()
                .put("name", name.trim())
                .put("description", "Custom meeting summary template")
                .put("prompt", prompt.trim())
                .put("sections", sections)
        ).toWorkspaceNotesTemplate()
    }

    suspend fun getMeetingNotes(
        meetingId: String,
        templateId: String,
        tone: String = "professional",
        outputLanguage: String = "auto"
    ): JSONObject = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId/notes")
            .buildUpon()
            .appendQueryParameter("template_id", templateId)
            .appendQueryParameter("tone", tone)
            .appendQueryParameter("output_language", outputLanguage)
            .build()
            .toString()
        requestJson("GET", url, bearerToken = token)
    }

    suspend fun generateMeetingNotes(
        meetingId: String,
        templateId: String,
        regenerate: Boolean = false,
        tone: String = "professional",
        outputLanguage: String = "auto"
    ): JSONObject = authed { token ->
        requireFeatureEnabled(token, "meeting_notes")
        requestJson(
            "POST",
            WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId/notes",
            bearerToken = token,
            body = JSONObject()
                .put("template_id", templateId)
                .put("regenerate", regenerate)
                .put("tone", tone)
                .put("output_language", outputLanguage)
        )
    }

    suspend fun getMeetingNotesStatus(
        meetingId: String,
        templateId: String,
        tone: String = "professional",
        outputLanguage: String = "auto"
    ): JSONObject = authed { token ->
        val url = Uri.parse(WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId/notes/status")
            .buildUpon()
            .appendQueryParameter("template_id", templateId)
            .appendQueryParameter("tone", tone)
            .appendQueryParameter("output_language", outputLanguage)
            .build()
            .toString()
        requestJson("GET", url, bearerToken = token)
    }

    suspend fun getMeetingNotesJob(meetingId: String, jobId: String): JSONObject = authed { token ->
        requestJson("GET", WorkspaceConfig.API_BASE_URL + "/api/v1/meetings/$meetingId/notes/jobs/$jobId", bearerToken = token)
    }

    // ---- live transcription (see sql/001_live_transcription.sql in the agent bundle) -----------

    /** Creates the server-side session that streamed chunks are attached to. */
    suspend fun createLiveSession(language: String?): String {
        val body = JSONObject().put("language", language ?: JSONObject.NULL)
        val response = authed { token ->
            requireFeatureEnabled(token, "live_transcription")
            requestText(
                "POST", WorkspaceConfig.SUPABASE_URL + "/rest/v1/live_sessions",
                publicHeaders + ("Prefer" to "return=representation"), token, body.toString()
            )
        }
        return JSONArray(response).getJSONObject(0).getString("id")
    }

    /**
     * Uploads one audio chunk and registers it for transcription. Safe to repeat after a failure:
     * an already-uploaded file or already-registered chunk counts as success.
     */
    suspend fun uploadLiveChunk(
        sessionId: String,
        index: Int,
        startSeconds: Double,
        durationSeconds: Double,
        audio: ByteArray
    ) {
        val userId = sessions.active()?.userId ?: throw SessionExpiredException()
        val objectPath = "live/$userId/$sessionId/$index.aac"
        authed { token ->
            try {
                send(
                    "POST",
                    WorkspaceConfig.SUPABASE_URL + "/storage/v1/object/" + WorkspaceConfig.AUDIO_BUCKET + "/" + objectPath,
                    publicHeaders + ("x-upsert" to "false"), token, audio, "audio/aac"
                )
            } catch (error: HttpException) {
                if (!isDuplicate(error)) throw error
            }
            val row = JSONObject()
                .put("session_id", sessionId)
                .put("chunk_index", index)
                .put("audio_object_path", objectPath)
                .put("start_seconds", startSeconds)
                .put("duration_seconds", durationSeconds)
            try {
                requestText(
                    "POST", WorkspaceConfig.SUPABASE_URL + "/rest/v1/live_chunks",
                    publicHeaders + ("Prefer" to "resolution=ignore-duplicates,return=minimal"), token, row.toString()
                )
            } catch (error: HttpException) {
                if (error.code != 409) throw error
            }
        }
    }

    /** Chunks after [afterIndex] that the worker has finished (or given up on), oldest first. */
    suspend fun fetchLiveChunkResults(sessionId: String, afterIndex: Int): List<LiveTextChunk> {
        val url = Uri.parse(WorkspaceConfig.SUPABASE_URL + "/rest/v1/live_chunks").buildUpon()
            .appendQueryParameter("select", "chunk_index,start_seconds,text,status")
            .appendQueryParameter("session_id", "eq.$sessionId")
            .appendQueryParameter("chunk_index", "gt.$afterIndex")
            .appendQueryParameter("status", "in.(succeeded,failed)")
            .appendQueryParameter("order", "chunk_index.asc")
            .build().toString()
        val rows = JSONArray(authed { token -> requestText("GET", url, publicHeaders, token) })
        return (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            LiveTextChunk(
                index = row.getInt("chunk_index"),
                startSeconds = row.optDouble("start_seconds", 0.0),
                text = row.optString("text").takeIf { !row.isNull("text") }.orEmpty().trim(),
                failed = row.optString("status") == "failed"
            )
        }
    }

    suspend fun closeLiveSession(sessionId: String) {
        val body = JSONObject().put("status", "closed").put("closed_at", java.time.Instant.now().toString())
        authed { token ->
            requestText(
                "PATCH", WorkspaceConfig.SUPABASE_URL + "/rest/v1/live_sessions?id=eq.$sessionId",
                publicHeaders + ("Prefer" to "return=minimal"), token, body.toString()
            )
        }
    }

    private fun isDuplicate(error: HttpException) =
        error.code == 409 || error.message.orEmpty().contains("already exists", ignoreCase = true)

    private suspend fun uploadSignedFile(
        signedUrl: String,
        file: File,
        contentType: String,
        accessToken: String,
        onProgress: (sentBytes: Long, totalBytes: Long) -> Unit
    ) {
        val target = if (signedUrl.startsWith("/")) {
            WorkspaceConfig.SUPABASE_URL + "/storage/v1" + signedUrl
        } else signedUrl
        val total = file.length()
        val coroutine = currentCoroutineContext()
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 30_000
            readTimeout = 120_000
            doOutput = true
            setFixedLengthStreamingMode(total)
            setRequestProperty("apikey", WorkspaceConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Cache-Control", "max-age=3600")
            setRequestProperty("x-upsert", "false")
        }
        try {
            file.inputStream().buffered().use { input ->
                connection.outputStream.buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var sent = 0L
                    var lastReport = 0L
                    while (true) {
                        coroutine.ensureActive() // cancelling the coroutine aborts the upload
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        sent += count
                        if (sent - lastReport >= 256 * 1024 || sent == total) {
                            lastReport = sent
                            onProgress(sent, total)
                        }
                    }
                }
            }
            val status = connection.responseCode
            val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw HttpException.fromResponse(status, response, connection.getHeaderField("X-Request-ID"))
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun nowSeconds(): Long = System.currentTimeMillis() / 1000L

    private fun JSONObject.toSession(previous: UserSession?): UserSession {
        val user = optJSONObject("user")
        val userId = user?.optString("id")?.takeIf { it.isNotBlank() }
            ?: previous?.userId
            ?: throw IOException("The sign-in response did not include a user.")
        val expiresAt = optLong("expires_at", 0L).takeIf { it > 0L }
            ?: (nowSeconds() + optLong("expires_in", 3600L))
        return UserSession(
            accessToken = getString("access_token"),
            refreshToken = optString("refresh_token", previous?.refreshToken.orEmpty()),
            expiresAtEpochSeconds = expiresAt,
            userId = userId,
            email = user?.optString("email")?.takeIf { it.isNotBlank() } ?: previous?.email.orEmpty()
        )
    }

    private fun requireFeatureEnabled(token: String, flag: String) {
        val flags = requestJson(
            "GET",
            WorkspaceConfig.API_BASE_URL + "/api/v1/features",
            bearerToken = token
        ).toWorkspaceFeatureFlags()
        val enabled = when (flag) {
            "live_transcription" -> flags.liveTranscription
            "shared_gpu_transcription" -> flags.sharedGpuTranscription
            "meeting_notes" -> flags.meetingNotes
            "meeting_assistant" -> flags.meetingAssistant
            "cloud_inference" -> flags.cloudInference
            else -> false
        }
        check(enabled) { "This capability is currently disabled by the workspace release configuration." }
    }

    private fun requestJson(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        bearerToken: String? = null,
        body: JSONObject? = null
    ): JSONObject {
        val text = requestText(method, url, headers, bearerToken, body?.toString())
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }

    private fun requestText(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        bearerToken: String? = null,
        body: String? = null
    ): String = send(method, url, headers, bearerToken, body?.toByteArray(StandardCharsets.UTF_8), "application/json")

    private fun send(
        method: String,
        url: String,
        headers: Map<String, String>,
        bearerToken: String?,
        body: ByteArray?,
        contentType: String
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
            if (bearerToken != null) setRequestProperty("Authorization", "Bearer " + bearerToken)
            if (body != null) {
                doOutput = true
                setFixedLengthStreamingMode(body.size)
                setRequestProperty("Content-Type", contentType)
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw HttpException.fromResponse(
                    status,
                    response,
                    connection.getHeaderField("X-Request-ID")
                )
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.toWorkspaceNotesTemplate() = WorkspaceNotesTemplate(
        id = getString("id"),
        name = getString("name"),
        description = optString("description"),
        isBuiltin = optBoolean("is_builtin")
    )

    private fun JSONObject.toWorkspaceFolder() = WorkspaceFolder(
        id = getString("id"),
        name = getString("name")
    )

    private fun JSONObject.toWorkspaceTag() = WorkspaceTag(
        id = getString("id"),
        name = getString("name"),
        color = optNullableString("color")
    )

    private fun JSONObject.toWorkspaceMeetingMark() = WorkspaceMeetingMark(
        id = getString("id"),
        meetingId = getString("meeting_id"),
        startSeconds = optDouble("start_seconds"),
        kind = optString("kind", "bookmark"),
        label = optNullableString("label"),
        note = optNullableString("note")
    )

    private fun JSONObject.toWorkspaceHumanNote() = WorkspaceHumanNote(
        id = getString("id"),
        meetingId = getString("meeting_id"),
        startSeconds = if (isNull("start_seconds")) null
            else optDouble("start_seconds").takeIf { it.isFinite() },
        body = getString("body"),
        createdAt = optString("created_at")
    )

    private fun JSONObject.toWorkspaceActionItem() = WorkspaceActionItem(
        id = getString("id"),
        meetingId = getString("meeting_id"),
        text = getString("text"),
        assignee = optNullableString("assignee"),
        dueDate = optNullableString("due_date"),
        status = optString("status", "open"),
        evidenceStartSeconds = if (isNull("evidence_start_seconds")) null
            else optDouble("evidence_start_seconds").takeIf { it.isFinite() },
        createdAt = optString("created_at"),
        completedAt = optNullableString("completed_at")
    )

    private fun JSONObject.toCloudJob(): CloudJob {
        val progressRow = optJSONObject("progress")
        val progress = progressRow?.let { row ->
            TranscriptionProgress(
                stage = row.optString("stage"),
                percent = if (row.isNull("percent")) null else row.optInt("percent"),
                heartbeatAt = row.optString("heartbeat_at"),
                terminal = row.optBoolean("terminal")
            )
        }
        return CloudJob(
            jobId = optString("job_id"),
            status = optString("status"),
            meetingId = optNullableString("meeting_id"),
            transcriptId = optNullableString("transcript_id"),
            errorCode = optNullableString("error_code"),
            progress = progress
        )
    }

    private fun JSONObject.toMeetingDetail() = MeetingDetail(
        meetingId = optString("meeting_id"),
        title = optString("title", "Untitled meeting"),
        source = optString("source"),
        transcript = optString("transcript"),
        language = optNullableString("language"),
        model = optNullableString("model"),
        segments = optJSONArray("segments") ?: JSONArray(),
        speakers = optJSONArray("speakers") ?: JSONArray(),
        createdAt = optString("created_at"),
        transcriptId = optNullableString("transcript_id")
    )

    private fun JSONObject.toTranscriptTranslation(): TranscriptTranslation {
        val rows = optJSONArray("translated_segments") ?: JSONArray()
        val segments = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(
                    TranscriptTranslationSegment(
                        start = if (row.isNull("start")) null else row.optDouble("start").takeIf { it.isFinite() },
                        end = if (row.isNull("end")) null else row.optDouble("end").takeIf { it.isFinite() },
                        speakerId = row.optNullableString("speaker_id"),
                        originalText = row.optString("original_text"),
                        translatedText = row.optString("translated_text")
                    )
                )
            }
        }
        return TranscriptTranslation(
            translationId = getString("translation_id"),
            meetingId = getString("meeting_id"),
            transcriptId = getString("transcript_id"),
            sourceLanguage = optString("source_language", "auto"),
            targetLanguage = getString("target_language"),
            status = getString("status"),
            model = optString("model"),
            translatedText = optNullableString("translated_text"),
            translatedSegments = segments,
            errorCode = optNullableString("error_code")
        )
    }
}
