package com.saurabhtiwari.voicetranscriber

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HistoryFiltersTest {
    private val utc = ZoneOffset.UTC

    private fun item(id: String, createdAt: String, meetingId: String? = "m-$id") =
        RecordingItem(id, "Title $id", "succeeded", "cloud", createdAt, meetingId, null)

    private val items = listOf(
        item("1", "2026-03-01T10:00:00Z"),
        item("2", "2026-03-15T23:30:00Z"),
        item("3", "2026-04-02T08:00:00+00:00"),
        item("4", "not a date"),
        item("5", "2026-03-20T00:00:00Z", meetingId = null)
    )
    private val facets = mapOf(
        "m-1" to MeetingFacets(customers = setOf("Acme Corp"), projects = setOf("Atlas"), speakers = setOf("Priya", "Sam"), tags = setOf("sales")),
        "m-2" to MeetingFacets(participants = setOf("Rahul Verma"), projects = setOf("Atlas"), folderId = "f1"),
        "m-3" to MeetingFacets(topics = setOf("Pricing")),
        "5" to MeetingFacets(customers = setOf("Acme Corp"))
    )

    private fun ids(c: HistoryCriteria) = HistoryFilters.apply(items, c, facets, utc).map { it.id }

    @Test
    fun noCriteriaReturnsEverything() = assertEquals(listOf("1", "2", "3", "4", "5"), ids(HistoryCriteria()))

    @Test
    fun dateRangeIsInclusiveAndExcludesUnparseableDates() {
        assertEquals(listOf("1", "2", "5"), ids(HistoryCriteria(from = LocalDate.of(2026, 3, 1), to = LocalDate.of(2026, 3, 31))))
        assertEquals(listOf("3"), ids(HistoryCriteria(from = LocalDate.of(2026, 4, 1))))
    }

    @Test
    fun dateBoundariesUseTheViewersTimeZone() {
        val ist = ZoneOffset.ofHoursMinutes(5, 30)
        val result = HistoryFilters.apply(items, HistoryCriteria(from = LocalDate.of(2026, 3, 16), to = LocalDate.of(2026, 3, 16)), facets, ist)
        assertEquals(listOf("2"), result.map { it.id }) // 23:30Z on the 15th is the 16th in IST
    }

    @Test
    fun reversedDateRangeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            HistoryCriteria(from = LocalDate.of(2026, 5, 1), to = LocalDate.of(2026, 4, 1))
        }
    }

    @Test
    fun entityFiltersMatchPartiallyAndIgnoreCase() {
        assertEquals(listOf("1", "5"), ids(HistoryCriteria(customer = "acme")))
        assertEquals(listOf("1", "2"), ids(HistoryCriteria(project = "ATLAS")))
        assertEquals(listOf("2"), ids(HistoryCriteria(participant = "rahul")))
        assertEquals(listOf("3"), ids(HistoryCriteria(topic = "pric")))
        assertEquals(listOf("1"), ids(HistoryCriteria(speaker = "priya")))
        assertEquals(listOf("1"), ids(HistoryCriteria(tag = "sales")))
    }

    @Test
    fun criteriaCombineWithAnd() {
        assertEquals(listOf("1"), ids(HistoryCriteria(customer = "acme", project = "atlas")))
        assertTrue(ids(HistoryCriteria(customer = "acme", topic = "pricing")).isEmpty())
    }

    @Test
    fun folderAndMeetingOnlyFilters() {
        assertEquals(listOf("2"), ids(HistoryCriteria(folderId = "f1")))
        assertFalse("5" in ids(HistoryCriteria(onlyWithMeeting = true)))
    }

    @Test
    fun itemsWithoutFacetsNeverMatchAnEntityFilter() {
        assertFalse("4" in ids(HistoryCriteria(project = "atlas")))
    }

    @Test
    fun speakerFolderAndTagCriteriaCombineWithDateAndMeetingConstraints() {
        val criteria = HistoryCriteria(
            from = LocalDate.of(2026, 3, 1),
            to = LocalDate.of(2026, 3, 31),
            speaker = "sam",
            tag = "sales",
            folderId = "f1",
            onlyWithMeeting = true
        )
        // No fixture satisfies every selected criterion; filters combine with AND.
        assertTrue(ids(criteria).isEmpty())
        assertEquals(
            listOf("1"),
            ids(HistoryCriteria(
                from = LocalDate.of(2026, 3, 1),
                to = LocalDate.of(2026, 3, 31),
                speaker = "sam",
                tag = "sales",
                onlyWithMeeting = true
            ))
        )
    }

    @Test
    fun blankDateBoundsDoNotConstrainResults() {
        assertEquals(listOf("1", "2", "3", "4", "5"), ids(HistoryCriteria(from = null, to = null)))
    }
}
