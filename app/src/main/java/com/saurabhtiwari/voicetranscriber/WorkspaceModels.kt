package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject

/** One row of "My recordings": a transcription job, a synced meeting, or a transcript only on this device. */
data class RecordingItem(
    val id: String,
    val title: String,
    val status: String,
    val source: String,
    val createdAt: String,
    val meetingId: String?,
    val transcriptId: String?,
    val errorCode: String? = null,
    val isLocalOnly: Boolean = false,
    val updatedAt: String? = null
) {
    val progress: TranscriptionProgress
        get() = progressForStatus(status, updatedAt ?: createdAt)
}

data class TranscriptionProgress(
    val stage: String,
    val percent: Int?,
    val heartbeatAt: String,
    val terminal: Boolean
)

fun progressForStatus(status: String, heartbeatAt: String): TranscriptionProgress {
    val stage = when (status) {
        "upload_pending" -> "uploading"
        "succeeded" -> "completed"
        else -> status
    }
    return TranscriptionProgress(
        stage = stage,
        percent = when (status) {
            "queued" -> 0
            "succeeded" -> 100
            else -> null
        },
        heartbeatAt = heartbeatAt,
        terminal = status in setOf("succeeded", "failed", "cancelled")
    )
}

data class CloudJob(
    val jobId: String,
    val status: String,
    val meetingId: String?,
    val transcriptId: String?,
    val errorCode: String?,
    val progress: TranscriptionProgress? = null
)

data class PendingRecordingNote(
    val id: String,
    val startSeconds: Double,
    val body: String
)

data class MeetingDetail(
    val meetingId: String,
    val title: String,
    val source: String,
    val transcript: String,
    val language: String?,
    val model: String?,
    val segments: JSONArray,
    val speakers: JSONArray,
    val createdAt: String,
    val transcriptId: String? = null
)

data class TranscriptTranslationSegment(
    val start: Double?,
    val end: Double?,
    val speakerId: String?,
    val originalText: String,
    val translatedText: String
)

data class TranscriptTranslation(
    val translationId: String,
    val meetingId: String,
    val transcriptId: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val status: String,
    val model: String,
    val translatedText: String?,
    val translatedSegments: List<TranscriptTranslationSegment>,
    val errorCode: String?
)
 
/** Owner-scoped action surfaced in the cross-meeting My Actions workspace. */
data class WorkspaceActionItem(
    val id: String,
    val meetingId: String,
    val text: String,
    val assignee: String?,
    val dueDate: String?,
    val status: String,
    val evidenceStartSeconds: Double?,
    val createdAt: String,
    val completedAt: String?
)

data class ExecutiveMemorySummary(
    val pendingDecisions: Int,
    val openCommitments: Int,
    val overdueCommitments: Int,
    val dueSoonCommitments: Int,
    val observationsToReview: Int,
    val recentInteractions: Int
)

data class ExecutiveMemoryDecision(
    val id: String,
    val title: String,
    val decisionText: String,
    val status: String,
    val currentRevision: Int,
    val sourceMeetingId: String?
)

data class ExecutiveMemoryCommitment(
    val id: String,
    val text: String,
    val assignee: String?,
    val dueDate: String?
)

data class ExecutiveMemoryObservation(
    val id: String,
    val content: String,
    val entityId: String?,
    val sourceMeetingId: String?,
    val evidenceStartSeconds: Double?
)

data class ExecutiveMemoryBriefing(
    val period: String,
    val summary: ExecutiveMemorySummary,
    val pendingDecisions: List<ExecutiveMemoryDecision>,
    val openCommitments: List<ExecutiveMemoryCommitment>,
    val overdueCommitments: List<ExecutiveMemoryCommitment>,
    val dueSoonCommitments: List<ExecutiveMemoryCommitment>,
    val observationsToReview: List<ExecutiveMemoryObservation>
)

fun JSONObject.toExecutiveMemoryBriefing(): ExecutiveMemoryBriefing {
    val summary = optJSONObject("summary") ?: JSONObject()
    fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }
    fun JSONObject.nullableDouble(key: String): Double? =
        if (isNull(key) || !has(key)) null else optDouble(key)
    fun decisions(key: String): List<ExecutiveMemoryDecision> {
        val rows = optJSONArray(key) ?: JSONArray()
        return (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                ExecutiveMemoryDecision(
                    id = row.optString("id"),
                    title = row.optString("title"),
                    decisionText = row.optString("decision_text"),
                    status = row.optString("status"),
                    currentRevision = row.optInt("current_revision", 1),
                    sourceMeetingId = row.nullableString("source_meeting_id")
                )
            }
        }
    }
    fun commitments(key: String): List<ExecutiveMemoryCommitment> {
        val rows = optJSONArray(key) ?: JSONArray()
        return (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                ExecutiveMemoryCommitment(
                    id = row.optString("id"),
                    text = row.optString("text"),
                    assignee = row.nullableString("assignee"),
                    dueDate = row.nullableString("due_date")
                )
            }
        }
    }
    val observations = optJSONArray("observations_to_review") ?: JSONArray()
    return ExecutiveMemoryBriefing(
        period = optString("period", "week"),
        summary = ExecutiveMemorySummary(
            pendingDecisions = summary.optInt("pending_decisions"),
            openCommitments = summary.optInt("open_commitments"),
            overdueCommitments = summary.optInt("overdue_commitments"),
            dueSoonCommitments = summary.optInt("due_soon_commitments"),
            observationsToReview = summary.optInt("observations_to_review"),
            recentInteractions = summary.optInt("recent_interactions")
        ),
        pendingDecisions = decisions("pending_decisions"),
        openCommitments = commitments("open_commitments"),
        overdueCommitments = commitments("overdue_commitments"),
        dueSoonCommitments = commitments("due_soon_commitments"),
        observationsToReview = (0 until observations.length()).mapNotNull { index ->
            observations.optJSONObject(index)?.let { row ->
                ExecutiveMemoryObservation(
                    id = row.optString("id"),
                    content = row.optString("content"),
                    entityId = row.nullableString("entity_id"),
                    sourceMeetingId = row.nullableString("source_meeting_id"),
                    evidenceStartSeconds = row.nullableDouble("evidence_start_seconds")
                )
            }
        }
    )
}

data class WorkspaceMeetingMark(
    val id: String,
    val meetingId: String,
    val startSeconds: Double,
    val kind: String,
    val label: String?,
    val note: String?
)

data class WorkspaceHumanNote(
    val id: String,
    val meetingId: String,
    val startSeconds: Double?,
    val body: String,
    val createdAt: String
)

data class WorkspaceFolder(
    val id: String,
    val name: String
)

data class WorkspaceTag(
    val id: String,
    val name: String,
    val color: String?
)

data class WorkspaceNotesTemplate(
    val id: String,
    val name: String,
    val description: String,
    val isBuiltin: Boolean
)


data class SpecialistAgentDescriptor(
    val name: String,
    val description: String,
    val autonomy: String
)

data class SpecialistAgentCitation(
    val evidenceId: String,
    val meetingId: String?,
    val title: String,
    val startSeconds: Double?,
    val quote: String
)

data class SpecialistAgentProposal(
    val workflowActionId: String,
    val approvalId: String,
    val status: String,
    val requiresApproval: Boolean,
    val draft: String
)

data class SpecialistAgentResult(
    val agent: String,
    val status: String,
    val answer: String,
    val citations: List<SpecialistAgentCitation>,
    val confidence: String?,
    val proposedAction: SpecialistAgentProposal?
)

fun JSONArray.toSpecialistAgentDescriptors(): List<SpecialistAgentDescriptor> =
    (0 until length()).mapNotNull { index ->
        optJSONObject(index)?.let { row ->
            SpecialistAgentDescriptor(
                name = row.optString("name"),
                description = row.optString("description"),
                autonomy = row.optString("autonomy")
            )
        }
    }

fun JSONObject.toSpecialistAgentResult(): SpecialistAgentResult {
    val citationRows = optJSONArray("citations") ?: JSONArray()
    val citations = (0 until citationRows.length()).mapNotNull { index ->
        citationRows.optJSONObject(index)?.let { row ->
            SpecialistAgentCitation(
                evidenceId = row.optString("evidence_id"),
                meetingId = if (row.isNull("meeting_id")) null else row.optString("meeting_id"),
                title = row.optString("title"),
                startSeconds = if (row.isNull("start_seconds")) null
                    else row.optDouble("start_seconds").takeIf { it.isFinite() },
                quote = row.optString("quote")
            )
        }
    }
    val proposal = optJSONObject("proposed_action")?.let { row ->
        SpecialistAgentProposal(
            workflowActionId = row.optString("workflow_action_id"),
            approvalId = row.optString("approval_id"),
            status = row.optString("status"),
            requiresApproval = row.optBoolean("requires_approval"),
            draft = row.optString("draft")
        )
    }
    return SpecialistAgentResult(
        agent = optString("agent"),
        status = optString("status"),
        answer = optString("answer"),
        citations = citations,
        confidence = if (isNull("confidence")) null else optString("confidence"),
        proposedAction = proposal
    )
}


data class IntegrationProvider(
    val provider: String,
    val category: String,
    val mode: String,
    val status: String
)

data class IntegrationConnection(
    val id: String,
    val provider: String,
    val status: String,
    val externalAccountId: String?
)

data class IntegrationWebhook(
    val id: String,
    val name: String,
    val targetUrl: String,
    val eventTypes: List<String>,
    val enabled: Boolean
)

data class IntegrationDirectory(
    val providers: List<IntegrationProvider>,
    val connections: List<IntegrationConnection>,
    val webhooks: List<IntegrationWebhook>
)

fun JSONObject.toIntegrationDirectory(): IntegrationDirectory {
    val providers = optJSONArray("providers") ?: JSONArray()
    val connections = optJSONArray("connections") ?: JSONArray()
    val webhooks = optJSONArray("webhooks") ?: JSONArray()
    return IntegrationDirectory(
        providers = (0 until providers.length()).mapNotNull { index ->
            providers.optJSONObject(index)?.let { row ->
                IntegrationProvider(
                    provider = row.optString("provider"),
                    category = row.optString("category"),
                    mode = row.optString("mode"),
                    status = row.optString("status")
                )
            }
        },
        connections = (0 until connections.length()).mapNotNull { index ->
            connections.optJSONObject(index)?.let { row ->
                IntegrationConnection(
                    id = row.optString("id"),
                    provider = row.optString("provider"),
                    status = row.optString("status"),
                    externalAccountId = if (row.isNull("external_account_id")) null
                        else row.optString("external_account_id")
                )
            }
        },
        webhooks = (0 until webhooks.length()).mapNotNull { index ->
            webhooks.optJSONObject(index)?.let { row ->
                val events = row.optJSONArray("event_types") ?: JSONArray()
                IntegrationWebhook(
                    id = row.optString("id"),
                    name = row.optString("name"),
                    targetUrl = row.optString("target_url"),
                    eventTypes = (0 until events.length()).mapNotNull { eventIndex ->
                        events.optString(eventIndex).takeIf { it.isNotBlank() }
                    },
                    enabled = row.optBoolean("enabled")
                )
            }
        }
    )
}

data class PrivacyRetentionPreferences(
    val audioRetentionDays: Int = 90,
    val transcriptRetentionDays: Int = 90,
    val embeddingRetentionDays: Int = 90,
    val updatedAt: String? = null,
    val enforcementEnabled: Boolean = false
)

fun JSONObject.toPrivacyRetentionPreferences() = PrivacyRetentionPreferences(
    audioRetentionDays = optInt("audio_retention_days", 90),
    transcriptRetentionDays = optInt("transcript_retention_days", 90),
    embeddingRetentionDays = optInt("embedding_retention_days", 90),
    updatedAt = optNullableString("updated_at"),
    enforcementEnabled = optBoolean("enforcement_enabled", false)
)
