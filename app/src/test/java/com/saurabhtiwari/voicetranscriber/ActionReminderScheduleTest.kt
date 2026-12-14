package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ActionReminderScheduleTest {
    private fun action(
        status: String = "open",
        dueDate: String? = "2026-12-20"
    ) = WorkspaceActionItem(
        id = "action-1",
        meetingId = "meeting-1",
        text = "Send the proposal",
        assignee = null,
        dueDate = dueDate,
        status = status,
        evidenceStartSeconds = null,
        createdAt = "2026-12-01T00:00:00Z",
        completedAt = null
    )

    private fun prefs(
        timezone: String = "Asia/Kolkata",
        remindersEnabled: Boolean = true,
        pushEnabled: Boolean = false,
        leadDays: List<Int> = listOf(1, 0)
    ) = NotificationPrefs(timezone, remindersEnabled, pushEnabled, leadDays)

    @Test
    fun schedulesEverySelectedLeadTimeInConfiguredTimezone() {
        val now = Instant.parse("2026-12-17T00:00:00Z")

        val scheduled = ActionReminderSchedule.occurrences(action(), prefs(), now)

        assertEquals(listOf(1, 0), scheduled.map { it.leadDays })
        assertEquals(
            listOf(
                Instant.parse("2026-12-19T03:30:00Z"),
                Instant.parse("2026-12-20T03:30:00Z")
            ),
            scheduled.map { it.fireAt }
        )
    }

    @Test
    fun disabledRemindersDoNotScheduleLocalNotifications() {
        assertTrue(
            ActionReminderSchedule.occurrences(
                action(),
                prefs(remindersEnabled = false),
                Instant.parse("2026-12-17T00:00:00Z")
            ).isEmpty()
        )
    }

    @Test
    fun enabledPushUsesFcmInsteadOfDuplicatingLocalNotifications() {
        assertTrue(
            ActionReminderSchedule.occurrences(
                action(),
                prefs(pushEnabled = true),
                Instant.parse("2026-12-17T00:00:00Z")
            ).isEmpty()
        )
    }

    @Test
    fun completedActionsAndUnsupportedLeadTimesAreIgnored() {
        val now = Instant.parse("2026-12-17T00:00:00Z")
        assertTrue(ActionReminderSchedule.occurrences(action(status = "done"), prefs(), now).isEmpty())
        assertTrue(
            ActionReminderSchedule.occurrences(
                action(),
                prefs(leadDays = listOf(-1, 4, 30)),
                now
            ).isEmpty()
        )
    }

    @Test
    fun pastReminderTimesAreNotQueued() {
        val scheduled = ActionReminderSchedule.occurrences(
            action(),
            prefs(leadDays = listOf(7, 0)),
            Instant.parse("2026-12-19T05:00:00Z")
        )
        assertEquals(listOf(0), scheduled.map { it.leadDays })
    }

    @Test
    fun invalidTimezoneFallsBackToUtc() {
        val scheduled = ActionReminderSchedule.occurrences(
            action(),
            prefs(timezone = "not/a-zone", leadDays = listOf(0)),
            Instant.parse("2026-12-19T00:00:00Z")
        )
        assertEquals(listOf(Instant.parse("2026-12-20T09:00:00Z")), scheduled.map { it.fireAt })
    }
}
