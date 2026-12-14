package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.Locale

/**
 * Phase 5 (P5-11, P5-12, P5-17, P5-22) client models and rules.
 *
 * Everything in this file is pure Kotlin so it is covered by JVM unit tests. The backend owns
 * authorization; the rules here only decide what the UI offers, never what is permitted.
 */

/** Due-state buckets computed by the API in the user's configured timezone. */
internal val DUE_STATE_ORDER = listOf("overdue", "due_today", "due_soon", "due_later", "unscheduled")

data class MyActionsSummary(
    val overdue: Int,
    val dueToday: Int,
    val dueSoon: Int,
    val dueLater: Int,
    val unscheduled: Int,
    val openCommitments: Int,
    val pendingApprovals: Int
)

/** An open, confirmed commitment from `GET /workflows/my-actions` `items`. */
data class MyActionCommitment(
    val id: String,
    val text: String,
    val assignee: String?,
    val dueDate: String?,
    val dueState: String,
    val meetingId: String?,
    val meetingTitle: String?
)

/** A workflow action (internal or external). [destination] is "internal", "email", "crm", ... */
data class WorkflowActionRow(
    val id: String,
    val actionType: String,
    val destination: String,
    val status: String,
    val requiresApproval: Boolean,
    val failureCode: String?,
    val failureMessage: String?,
    val summary: String,
    val createdAt: String,
    val draft: String? = null,
    val resultDraft: String? = null,
    val evidenceCount: Int = 0,
    val rollbackReason: String? = null,
    val compensationActionId: String? = null
)

/** A pending approval joined with the action it authorises. */
data class WorkflowApprovalRow(
    val id: String,
    val status: String,
    val requestedAt: String,
    val expiresAt: String?,
    val action: WorkflowActionRow?
)

data class WorkflowAuditEvent(
    val id: String,
    val eventType: String,
    val actorType: String,
    val createdAt: String,
    val detail: String?
)

data class WorkflowAttempt(
    val attemptNumber: Int,
    val status: String,
    val errorCode: String?,
    val errorMessage: String?,
    val startedAt: String,
    val completedAt: String?
)

data class MyActionsSnapshot(
    val summary: MyActionsSummary,
    val commitments: List<MyActionCommitment>,
    val workflowActions: List<WorkflowActionRow>,
    val pendingApprovals: List<WorkflowApprovalRow>
)

/** Audit trail and execution attempts shown for one workflow action. */
data class WorkflowHistory(
    val action: WorkflowActionRow,
    val events: List<WorkflowAuditEvent>,
    val attempts: List<WorkflowAttempt>
)

data class AppNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val status: String,
    val createdAt: String
)

data class NotificationPrefs(
    val timezone: String,
    val remindersEnabled: Boolean,
    val pushEnabled: Boolean,
    val reminderLeadDays: List<Int>
)

private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

/** Short human description of what an action will do, taken from its payload. */
internal fun describeWorkflowAction(actionType: String, destination: String, payload: JSONObject?): String {
    val explicit = listOf("summary", "title", "subject", "text", "description")
        .firstNotNullOfOrNull { key -> payload?.optNullableString(key) }
    if (explicit != null) return explicit.take(300)
    val readable = actionType.replace('_', ' ').trim()
    val target = if (destination == "internal") "" else " → ${destination.replace('_', ' ')}"
    return readable.replaceFirstChar { it.titlecase(Locale.ROOT) } + target
}

internal fun JSONObject.toWorkflowActionRow(): WorkflowActionRow {
    val type = optString("action_type")
    val destination = optString("destination", "internal")
    val payload = optJSONObject("payload")
    val result = optJSONObject("result")
    val rollback = result?.optJSONObject("rollback")
    return WorkflowActionRow(
        id = getString("id"),
        actionType = type,
        destination = destination,
        status = optString("status", "pending_approval"),
        requiresApproval = optBoolean("requires_approval", true),
        failureCode = optNullableString("failure_code"),
        failureMessage = optNullableString("failure_message"),
        summary = describeWorkflowAction(type, destination, payload),
        createdAt = optString("created_at"),
        draft = payload?.optNullableString("draft"),
        resultDraft = result?.optNullableString("draft"),
        evidenceCount = optJSONArray("evidence")?.length() ?: 0,
        rollbackReason = rollback?.optNullableString("reason"),
        compensationActionId = optNullableString("compensation_action_id")
    )
}

internal fun JSONObject.toWorkflowApprovalRow() = WorkflowApprovalRow(
    id = getString("id"),
    status = optString("status", "pending"),
    requestedAt = optString("requested_at"),
    expiresAt = optNullableString("expires_at"),
    action = optJSONObject("action")?.takeIf { it.has("id") }?.toWorkflowActionRow()
)

internal fun JSONObject.toMyActionsSnapshot(): MyActionsSnapshot {
    val summary = optJSONObject("summary") ?: JSONObject()
    return MyActionsSnapshot(
        summary = MyActionsSummary(
            overdue = summary.optInt("overdue"),
            dueToday = summary.optInt("due_today"),
            dueSoon = summary.optInt("due_soon"),
            dueLater = summary.optInt("due_later"),
            unscheduled = summary.optInt("unscheduled"),
            openCommitments = summary.optInt("open_commitments"),
            pendingApprovals = summary.optInt("pending_approvals")
        ),
        commitments = optJSONArray("items").objects().map { row ->
            MyActionCommitment(
                id = row.getString("id"),
                text = row.optString("text"),
                assignee = row.optNullableString("assignee"),
                dueDate = row.optNullableString("due_date"),
                dueState = row.optString("due_state", "unscheduled"),
                meetingId = row.optNullableString("meeting_id"),
                meetingTitle = row.optJSONObject("meeting")?.optNullableString("title")
            )
        }.sortedWith(
            compareBy<MyActionCommitment> {
                DUE_STATE_ORDER.indexOf(it.dueState).let { index -> if (index < 0) DUE_STATE_ORDER.size else index }
            }.thenBy { it.dueDate ?: "9999-12-31" }
        ),
        workflowActions = optJSONArray("workflow_actions").objects().map { it.toWorkflowActionRow() },
        pendingApprovals = optJSONArray("pending_approvals").objects().map { it.toWorkflowApprovalRow() }
    )
}

internal fun JSONArray.toAuditEvents(): List<WorkflowAuditEvent> = objects().map { row ->
    WorkflowAuditEvent(
        id = row.optString("id"),
        eventType = row.optString("event_type"),
        actorType = row.optString("actor_type", "system"),
        createdAt = row.optString("created_at"),
        detail = row.optJSONObject("details")?.let { details ->
            listOf("reason", "message", "decision", "failure_code", "status")
                .firstNotNullOfOrNull { key -> details.optNullableString(key) }
        }
    )
}

internal fun JSONArray.toAttempts(): List<WorkflowAttempt> = objects().map { row ->
    WorkflowAttempt(
        attemptNumber = row.optInt("attempt_number"),
        status = row.optString("status"),
        errorCode = row.optNullableString("error_code"),
        errorMessage = row.optNullableString("error_message"),
        startedAt = row.optString("started_at"),
        completedAt = row.optNullableString("completed_at")
    )
}.sortedBy { it.attemptNumber }

internal fun JSONArray.toNotifications(): List<AppNotification> = objects().map { row ->
    AppNotification(
        id = row.getString("id"),
        type = row.optString("notification_type"),
        title = row.optString("title"),
        body = row.optString("body"),
        status = row.optString("status", "unread"),
        createdAt = row.optString("created_at")
    )
}

internal fun JSONObject.toNotificationPrefs(): NotificationPrefs {
    val days = optJSONArray("reminder_lead_days")
    val parsed = if (days == null) emptyList() else (0 until days.length()).map { days.optInt(it) }
    return NotificationPrefs(
        timezone = optString("timezone", "UTC").ifBlank { "UTC" },
        remindersEnabled = optBoolean("reminders_enabled", true),
        pushEnabled = optBoolean("push_enabled", false),
        reminderLeadDays = parsed.ifEmpty { listOf(1, 0) }
    )
}

/** Body for `PUT /notifications/preferences`; the API replaces the whole record. */
internal fun NotificationPrefs.toRequestBody(): JSONObject = JSONObject()
    .put("timezone", timezone)
    .put("reminders_enabled", remindersEnabled)
    .put("push_enabled", pushEnabled)
    .put("reminder_lead_days", JSONArray(reminderLeadDays.distinct().sortedDescending()))

internal object Phase5Rules {
    private const val COMPENSATION_PREFIX = "compensate_"
    const val MIN_REASON_LENGTH = 3
    const val MAX_REASON_LENGTH = 2000

    /** Only an action that actually ran can be compensated, and compensations cannot nest. */
    fun canProposeRollback(action: WorkflowActionRow): Boolean =
        action.status == "succeeded" &&
            action.actionType == "prepare_follow_up_draft" &&
            action.destination == "internal" &&
            action.compensationActionId == null

    /** Approve/reject is offered only while the approval is still pending and unexpired. */
    fun canDecide(approval: WorkflowApprovalRow, nowIso: String): Boolean {
        // Never ask a user to approve an orphaned approval without the action details.
        if (approval.status != "pending" || approval.action == null) return false
        val expires = approval.expiresAt ?: return true
        // Compare instants, not timestamp strings: offsets and fractional seconds can change
        // lexical ordering even when they represent the same (or an earlier) instant.
        val expiryInstant = runCatching { OffsetDateTime.parse(expires).toInstant() }.getOrNull()
            ?: return false
        val nowInstant = runCatching { OffsetDateTime.parse(nowIso).toInstant() }.getOrNull()
            ?: return false
        return expiryInstant.isAfter(nowInstant)
    }

    /** Reason is required by the API for rollbacks (3..2000 characters after trimming). */
    fun validRollbackReason(reason: String): Boolean =
        reason.trim().length in MIN_REASON_LENGTH..MAX_REASON_LENGTH

    /**
     * Idempotency key for a rollback proposal. Stable per (action, attempt nonce) so a retried
     * request after a timeout cannot create a second compensating action. Length is 8..200.
     */
    fun rollbackIdempotencyKey(actionId: String, nonce: String): String =
        "android-rollback-$actionId-$nonce".take(200)

    /** Human label for a workflow action status. */
    fun statusLabel(status: String): String = when (status) {
        "proposed" -> "Proposed"
        "pending_approval" -> "Awaiting your approval"
        "approved" -> "Approved, queued"
        "executing" -> "Running"
        "succeeded" -> "Completed"
        "failed" -> "Failed"
        "cancelled" -> "Cancelled"
        "rolled_back" -> "Rolled back"
        "rejected" -> "Rejected"
        else -> status.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    fun dueStateLabel(state: String): String = when (state) {
        "overdue" -> "Overdue"
        "due_today" -> "Due today"
        "due_soon" -> "Due this week"
        "due_later" -> "Later"
        else -> "No due date"
    }

    /**
     * The push endpoint registered with `POST /notifications/push-subscriptions`. The API schema
     * requires an HTTPS URL, so the FCM registration token is wrapped in the FCM send URL; the
     * server-side sender extracts the token after the final slash.
     */
    const val FCM_ENDPOINT_PREFIX = "https://fcm.googleapis.com/fcm/send/"

    fun pushEndpoint(fcmToken: String): String = FCM_ENDPOINT_PREFIX + fcmToken.trim()

    /** Whether an incoming FCM data message should be shown, and with what text. */
    fun pushNotificationText(data: Map<String, String>): Pair<String, String>? {
        val title = data["title"]?.trim().orEmpty()
        val body = data["body"]?.trim().orEmpty()
        if (title.isEmpty() && body.isEmpty()) return null
        return (title.ifEmpty { "Meeting action due" }) to body
    }
}
