package com.saurabhtiwari.voicetranscriber

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutiveMemoryModelsTest {
    @Test
    fun missingOptionalCollectionsProduceEmptyListsAndDefaultPeriod() {
        val result = JSONObject("{}").toExecutiveMemoryBriefing()

        assertEquals("week", result.period)
        assertEquals(0, result.summary.pendingDecisions)
        assertTrue(result.pendingDecisions.isEmpty())
        assertTrue(result.openCommitments.isEmpty())
        assertTrue(result.observationsToReview.isEmpty())
    }

    @Test
    fun parsesDecisionCommitmentAndObservationEvidence() {
        val json = JSONObject(
            """
            {
              "period":"day",
              "summary":{"pending_decisions":2,"open_commitments":3,"overdue_commitments":1},
              "pending_decisions":[
                {"id":"d-1","title":"Pricing","decision_text":"Hold price","status":"proposed","current_revision":2,"source_meeting_id":"m-1"}
              ],
              "open_commitments":[
                {"id":"c-1","text":"Send proposal","assignee":"Alex","due_date":"2026-12-01"}
              ],
              "observations_to_review":[
                {"id":"o-1","content":"Account relationship","entity_id":"e-1","source_meeting_id":"m-1","evidence_start_seconds":42.5}
              ]
            }
            """.trimIndent()
        ).toExecutiveMemoryBriefing()

        assertEquals("day", json.period)
        assertEquals(2, json.summary.pendingDecisions)
        assertEquals("proposed", json.pendingDecisions.single().status)
        assertEquals(2, json.pendingDecisions.single().currentRevision)
        assertEquals("m-1", json.pendingDecisions.single().sourceMeetingId)
        assertEquals("Alex", json.openCommitments.single().assignee)
        assertEquals(42.5, json.observationsToReview.single().evidenceStartSeconds!!, 0.0)
    }

    @Test
    fun nullOrBlankOptionalFieldsRemainNull() {
        val json = JSONObject(
            """
            {
              "pending_decisions":[{"id":"d-1","source_meeting_id":null}],
              "open_commitments":[{"id":"c-1","assignee":" ","due_date":null}],
              "observations_to_review":[{"id":"o-1","entity_id":null,"source_meeting_id":"","evidence_start_seconds":null}]
            }
            """.trimIndent()
        ).toExecutiveMemoryBriefing()

        assertNull(json.pendingDecisions.single().sourceMeetingId)
        assertNull(json.openCommitments.single().assignee)
        assertNull(json.openCommitments.single().dueDate)
        assertNull(json.observationsToReview.single().entityId)
        assertNull(json.observationsToReview.single().sourceMeetingId)
        assertNull(json.observationsToReview.single().evidenceStartSeconds)
    }

    @Test
    fun malformedRowsAreSkippedWithoutDroppingValidRows() {
        val json = JSONObject(
            """
            {
              "pending_decisions":[null,{"id":"d-1","title":"Valid"}],
              "open_commitments":[false,{"id":"c-1","text":"Valid"}],
              "observations_to_review":[null,{"id":"o-1","content":"Valid"}]
            }
            """.trimIndent()
        ).toExecutiveMemoryBriefing()

        assertEquals("d-1", json.pendingDecisions.single().id)
        assertEquals("c-1", json.openCommitments.single().id)
        assertEquals("o-1", json.observationsToReview.single().id)
    }
}