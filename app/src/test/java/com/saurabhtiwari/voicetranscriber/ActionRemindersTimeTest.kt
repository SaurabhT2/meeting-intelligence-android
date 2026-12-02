package com.saurabhtiwari.voicetranscriber

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionRemindersTimeTest {
    @Test
    fun dateOnlyReminderUsesNineAmInNewYorkAcrossSpringDst() {
        val actual = reminderDueAtEpochMillis("2026-03-08", ZoneId.of("America/New_York"))
        assertEquals(Instant.parse("2026-03-08T13:00:00Z").toEpochMilli(), actual)
    }

    @Test
    fun dateOnlyReminderUsesNineAmInNewYorkAcrossAutumnDst() {
        val actual = reminderDueAtEpochMillis("2026-11-01", ZoneId.of("America/New_York"))
        assertEquals(Instant.parse("2026-11-01T14:00:00Z").toEpochMilli(), actual)
    }

    @Test
    fun dateOnlyReminderUsesNineAmInAsiaKolkata() {
        val actual = reminderDueAtEpochMillis("2026-11-30", ZoneId.of("Asia/Kolkata"))
        assertEquals(Instant.parse("2026-11-30T03:30:00Z").toEpochMilli(), actual)
    }

    @Test
    fun futureReminderDelayUsesAbsoluteInstant() {
        val due = Instant.parse("2026-11-30T03:30:00Z").toEpochMilli()
        assertEquals(60 * 60 * 1000L, reminderDelayMillis("2026-11-30", ZoneId.of("Asia/Kolkata"), due - 60 * 60 * 1000L))
    }

    @Test
    fun overdueReminderDelayIsClampedToZero() {
        val due = Instant.parse("2026-11-30T03:30:00Z").toEpochMilli()
        assertEquals(0L, reminderDelayMillis("2026-11-30", ZoneId.of("Asia/Kolkata"), due + 1L))
    }

    @Test
    fun invalidDueDateIsRejected() {
        assertNull(reminderDueAtEpochMillis("2026-02-30", ZoneId.of("Asia/Kolkata")))
        assertNull(reminderDelayMillis("not-a-date", ZoneId.of("UTC"), 0L))
    }
}