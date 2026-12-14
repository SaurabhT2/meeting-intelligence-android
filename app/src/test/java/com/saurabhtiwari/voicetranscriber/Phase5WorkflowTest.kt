package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5WorkflowTest {
    private val myActionsJson = """
    {
      "items": [
        {"id":"c3","text":"Later thing","assignee":null,"due_date":"2026-12-30","due_state":"due_later","meeting_id":"m1","meeting":{"id":"m1","title":"Planning"}},
        {"id":"c1","text":"Send budget","assignee":"Asha","due_date":"2026-11-20","due_state":"overdue","meeting_id":"m2","meeting":{"id":"m2","title":"Budget review"}},
        {"id":"c2","text":"No date","due_date":null,"due_state":"unscheduled","meeting_id":"m1","meeting":null},
        {"id":"c0","text":"Earlier overdue","due_date":"2026-11-10","due_state":"overdue","meeting_id":"m2"}
      ],
      "workflow_actions": [
        {"id":"a1","action_type":"draft_follow_up","destination":"internal","status":"succeeded","requires_approval":true,
         "payload":{"subject":"Follow up on budget"},"failure_code":null,"created_at":"2026-11-29T10:00:00Z"},
        {"id":"a2","action_type":"send_email","destination":"email","status":"failed","requires_approval":true,
         "payload":{},"failure_code":"PROVIDER_NOT_CONNECTED","failure_message":"No email provider","created_at":"2026-11-29T11:00:00Z"}
      ],
      "pending_approvals": [
        {"id":"p1","status":"pending","requested_at":"2026-11-29T12:00:00Z","expires_at":"2026-12-06T12:00:00Z",
         "action":{"id":"a3","action_type":"create_task","destination":"task_manager","status":"pending_approval","payload":{"title":"Prepare deck"}}},
        {"id":"p2","status":"pending","requested_at":"2026-11-29T12:00:00Z","action":null}
      ],
      "summary": {"overdue":2,"due_today":0,"due_soon":0,"due_later":1,"unscheduled":1,"open_commitments":4,"pending_approvals":2}
    }
    """.trimIndent()

    @Test
    fun parsesSummaryCounts() {
        val summary = JSONObject(myActionsJson).toMyActionsSnapshot().summary
        assertEquals(2, summary.overdue)
        assertEquals(1, summary.dueLater)
        assertEquals(4, summary.openCommitments)
        assertEquals(2, summary.pendingApprovals)
    }

    @Test
    fun commitmentsAreOrderedByUrgencyThenDueDate() {
        val ids = JSONObject(myActionsJson).toMyActionsSnapshot().commitments.map { it.id }
        assertEquals(listOf("c0", "c1", "c3", "c2"), ids)
    }

    @Test
    fun commitmentCarriesMeetingTitleAndNullOwner() {
        val rows = JSONObject(myActionsJson).toMyActionsSnapshot().commitments.associateBy { it.id }
        assertEquals("Budget review", rows.getValue("c1").meetingTitle)
        assertEquals("Asha", rows.getValue("c1").assignee)
        assertNull(rows.getValue("c3").assignee)
        assertNull(rows.getValue("c2").meetingTitle)
    }

    @Test
    fun workflowActionSummaryPrefersPayloadThenFallsBackToType() {
        val actions = JSONObject(myActionsJson).toMyActionsSnapshot().workflowActions.associateBy { it.id }
        assertEquals("Follow up on budget", actions.getValue("a1").summary)
        assertEquals("Send email → email", actions.getValue("a2").summary)
        assertEquals("PROVIDER_NOT_CONNECTED", actions.getValue("a2").failureCode)
    }

    @Test
    fun approvalsKeepJoinedActionAndToleratesNullAction() {
        val approvals = JSONObject(myActionsJson).toMyActionsSnapshot().pendingApprovals
        assertEquals(2, approvals.size)
        assertEquals("Prepare deck", approvals[0].action?.summary)
        assertEquals("task_manager", approvals[0].action?.destination)
        assertNull(approvals[1].action)
        assertNull(approvals[1].expiresAt)
    }

    @Test
    fun emptyResponseParsesToEmptySnapshot() {
        val snapshot = JSONObject("{}").toMyActionsSnapshot()
        assertTrue(snapshot.commitments.isEmpty())
        assertTrue(snapshot.workflowActions.isEmpty())
        assertTrue(snapshot.pendingApprovals.isEmpty())
        assertEquals(0, snapshot.summary.openCommitments)
    }

    @Test
    fun rollbackIsOfferedOnlyForUncompensatedInternalFollowUpDrafts() {
        fun action(status: String, type: String, destination: String = "internal", compensationId: String? = null) =
            WorkflowActionRow(
                "a", type, destination, status, true, null, null, "s", "2026-11-29T00:00:00Z",
                compensationActionId = compensationId
            )
        assertTrue(Phase5Rules.canProposeRollback(action("succeeded", "prepare_follow_up_draft")))
        assertFalse(Phase5Rules.canProposeRollback(action("succeeded", "send_email", "email")))
        assertFalse(Phase5Rules.canProposeRollback(action("succeeded", "prepare_follow_up_draft", "email")))
        assertFalse(Phase5Rules.canProposeRollback(action("succeeded", "prepare_follow_up_draft", compensationId = "c1")))
        assertFalse(Phase5Rules.canProposeRollback(action("failed", "prepare_follow_up_draft")))
        assertFalse(Phase5Rules.canProposeRollback(action("rolled_back", "prepare_follow_up_draft")))
        assertFalse(Phase5Rules.canProposeRollback(action("pending_approval", "prepare_follow_up_draft")))
    }

    @Test
    fun approvalDecisionsAreBlockedAfterExpiryOrDecision() {
        val now = "2026-12-01T00:00:00Z"
        fun approval(status: String, expires: String?) =
            WorkflowApprovalRow(
                "p", status, "2026-11-29T00:00:00Z", expires,
                WorkflowActionRow("a", "create_task", "internal", "pending_approval", true, null, null, "Prepare task", "2026-11-29T00:00:00Z")
            )
        assertTrue(Phase5Rules.canDecide(approval("pending", null), now))
        assertTrue(Phase5Rules.canDecide(approval("pending", "2026-12-06T12:00:00Z"), now))
        assertFalse(Phase5Rules.canDecide(approval("pending", "2026-11-30T12:00:00Z"), now))
        assertFalse(Phase5Rules.canDecide(approval("approved", null), now))
        assertFalse(Phase5Rules.canDecide(approval("expired", null), now))
        // A missing joined action is not safe to present for user approval.
        assertFalse(Phase5Rules.canDecide(approval("pending", null).copy(action = null), now))
    }

    @Test
    fun approvalExpiryComparesActualInstantsAcrossOffsetsAndFailsClosed() {
        fun approval(expires: String) =
            WorkflowApprovalRow(
                "p", "pending", "2026-11-29T00:00:00Z", expires,
                WorkflowActionRow("a", "create_task", "internal", "pending_approval", true, null, null, "Prepare task", "2026-11-29T00:00:00Z")
            )

        // 05:00 at UTC+05:30 is 23:30Z on the previous day: already expired.
        assertFalse(
            Phase5Rules.canDecide(
                approval("2026-12-01T05:00:00+05:30"),
                "2026-12-01T00:00:00Z"
            )
        )
        // 00:30Z is still in the future relative to 00:00Z, despite the local offset.
        assertTrue(
            Phase5Rules.canDecide(
                approval("2026-12-01T00:30:00Z"),
                "2026-12-01T01:00:00+01:00"
            )
        )
        // Expiry is exclusive: an approval cannot be decided at the exact expiry instant.
        assertFalse(
            Phase5Rules.canDecide(
                approval("2026-12-01T00:00:00Z"),
                "2026-12-01T01:00:00+01:00"
            )
        )
        assertFalse(Phase5Rules.canDecide(approval("not-a-timestamp"), "2026-12-01T00:00:00Z"))
        assertFalse(Phase5Rules.canDecide(approval("2026-12-02T00:00:00Z"), "invalid-now"))
    }

    @Test
    fun rollbackReasonMatchesApiLimits() {
        assertFalse(Phase5Rules.validRollbackReason("  ab "))
        assertTrue(Phase5Rules.validRollbackReason("abc"))
        assertTrue(Phase5Rules.validRollbackReason("x".repeat(2000)))
        assertFalse(Phase5Rules.validRollbackReason("x".repeat(2001)))
    }

    @Test
    fun rollbackIdempotencyKeyIsStableBoundedAndLongEnough() {
        val key = Phase5Rules.rollbackIdempotencyKey("11111111-2222-3333-4444-555555555555", "n1")
        assertEquals(key, Phase5Rules.rollbackIdempotencyKey("11111111-2222-3333-4444-555555555555", "n1"))
        assertTrue(key.length in 8..200)
        assertTrue(Phase5Rules.rollbackIdempotencyKey("a".repeat(300), "n").length <= 200)
        assertFalse(key == Phase5Rules.rollbackIdempotencyKey("11111111-2222-3333-4444-555555555555", "n2"))
    }

    @Test
    fun pushEndpointIsHttpsAndRoundTripsToken() {
        val token = "dXNlcjpkZXZpY2U:APA91b-_token"
        val endpoint = Phase5Rules.pushEndpoint("  $token ")
        assertTrue(endpoint.startsWith("https://"))
        assertEquals(token, endpoint.substringAfterLast('/'))
    }

    @Test
    fun pushTextRequiresTitleOrBody() {
        assertNull(Phase5Rules.pushNotificationText(emptyMap()))
        assertNull(Phase5Rules.pushNotificationText(mapOf("title" to "  ", "body" to "")))
        assertEquals("Due" to "Send budget", Phase5Rules.pushNotificationText(mapOf("title" to "Due", "body" to "Send budget")))
        assertEquals("Meeting action due" to "Send budget", Phase5Rules.pushNotificationText(mapOf("body" to "Send budget")))
    }

    @Test
    fun notificationPrefsRoundTripAndDefaults() {
        val prefs = JSONObject(
            """{"timezone":"Asia/Kolkata","reminders_enabled":false,"push_enabled":true,"reminder_lead_days":[0,3,1]}"""
        ).toNotificationPrefs()
        assertEquals("Asia/Kolkata", prefs.timezone)
        assertFalse(prefs.remindersEnabled)
        assertTrue(prefs.pushEnabled)
        val body = prefs.toRequestBody()
        assertEquals(listOf(3, 1, 0), (0 until body.getJSONArray("reminder_lead_days").length()).map { body.getJSONArray("reminder_lead_days").getInt(it) })
        assertEquals(true, body.getBoolean("push_enabled"))

        val defaults = JSONObject("{}").toNotificationPrefs()
        assertEquals("UTC", defaults.timezone)
        assertTrue(defaults.remindersEnabled)
        assertFalse(defaults.pushEnabled)
        assertEquals(listOf(1, 0), defaults.reminderLeadDays)
    }

    @Test
    fun parsesNotificationsAuditAndAttempts() {
        val notifications = JSONArray(
            """[{"id":"n1","notification_type":"commitment_due","title":"Due","body":"Send budget","status":"unread","created_at":"2026-11-30T03:00:00Z"}]"""
        ).toNotifications()
        assertEquals("Send budget", notifications.single().body)
        assertEquals("unread", notifications.single().status)

        val audit = JSONArray(
            """[{"id":"e1","event_type":"approval.granted","actor_type":"user","created_at":"t","details":{"reason":"ok"}},
                {"id":"e2","event_type":"action.execution_started","actor_type":"system","created_at":"t","details":{}}]"""
        ).toAuditEvents()
        assertEquals("ok", audit[0].detail)
        assertNull(audit[1].detail)

        val attempts = JSONArray(
            """[{"attempt_number":2,"status":"succeeded","started_at":"t2","completed_at":"t3"},
                {"attempt_number":1,"status":"retry_scheduled","error_code":"HTTP_503","started_at":"t0","completed_at":null}]"""
        ).toAttempts()
        assertEquals(listOf(1, 2), attempts.map { it.attemptNumber })
        assertEquals("HTTP_503", attempts[0].errorCode)
        assertNotNull(attempts[1].completedAt)
    }

    @Test
    fun statusLabelsCoverEveryServerStatus() {
        listOf(
            "proposed", "pending_approval", "approved", "executing", "succeeded",
            "failed", "cancelled", "rolled_back", "rejected"
        ).forEach { status ->
            assertFalse("$status has a raw label", Phase5Rules.statusLabel(status).contains('_'))
        }
    }
}
