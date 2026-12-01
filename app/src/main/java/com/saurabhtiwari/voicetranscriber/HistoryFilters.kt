package com.saurabhtiwari.voicetranscriber

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** Per-meeting facets used for entity-level filtering (P2-02) — supplied from synced workspace data. */
data class MeetingFacets(
    val participants: Set<String> = emptySet(),
    val speakers: Set<String> = emptySet(),
    val customers: Set<String> = emptySet(),
    val projects: Set<String> = emptySet(),
    val topics: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val folderId: String? = null
)

/** Filter criteria for "My recordings" (P2-02, P2-03). Blank/null fields do not constrain. */
data class HistoryCriteria(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val speaker: String = "",
    val participant: String = "",
    val customer: String = "",
    val project: String = "",
    val topic: String = "",
    val tag: String = "",
    val folderId: String? = null,
    val onlyWithMeeting: Boolean = false
) {
    init {
        require(from == null || to == null || !from.isAfter(to)) { "Start date must not be after end date." }
    }

    val isActive: Boolean
        get() = from != null || to != null || speaker.isNotBlank() || participant.isNotBlank() ||
            customer.isNotBlank() || project.isNotBlank() || topic.isNotBlank() || tag.isNotBlank() ||
            folderId != null || onlyWithMeeting
}

object HistoryFilters {
    /** @param facets keyed by meeting id (or local event id for device-only items). */
    fun apply(
        items: List<RecordingItem>,
        criteria: HistoryCriteria,
        facets: Map<String, MeetingFacets>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<RecordingItem> =
        if (!criteria.isActive) items else items.filter { matches(it, criteria, facets, zone) }

    fun matches(
        item: RecordingItem,
        criteria: HistoryCriteria,
        facets: Map<String, MeetingFacets>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (criteria.onlyWithMeeting && item.meetingId == null) return false
        if (criteria.from != null || criteria.to != null) {
            val day = dayOf(item.createdAt, zone) ?: return false // unknown date cannot satisfy a date filter
            if (criteria.from != null && day.isBefore(criteria.from)) return false
            if (criteria.to != null && day.isAfter(criteria.to)) return false
        }
        val needsFacets = criteria.speaker.isNotBlank() || criteria.participant.isNotBlank() ||
            criteria.customer.isNotBlank() || criteria.project.isNotBlank() || criteria.topic.isNotBlank() ||
            criteria.tag.isNotBlank() || criteria.folderId != null
        if (!needsFacets) return true
        val f = facets[item.meetingId ?: ""] ?: facets[item.id] ?: return false
        return hasMatch(f.speakers, criteria.speaker) &&
            hasMatch(f.participants, criteria.participant) &&
            hasMatch(f.customers, criteria.customer) &&
            hasMatch(f.projects, criteria.project) &&
            hasMatch(f.topics, criteria.topic) &&
            hasMatch(f.tags, criteria.tag) &&
            (criteria.folderId == null || f.folderId == criteria.folderId)
    }

    /** Case-insensitive containment so "acme" finds "Acme Corp"; blank criteria always match. */
    private fun hasMatch(values: Set<String>, wanted: String): Boolean {
        val w = wanted.trim()
        return w.isEmpty() || values.any { it.contains(w, ignoreCase = true) }
    }

    internal fun dayOf(createdAt: String, zone: ZoneId): LocalDate? {
        val text = createdAt.trim()
        if (text.isEmpty()) return null
        return runCatching { OffsetDateTime.parse(text).atZoneSameInstant(zone).toLocalDate() }.getOrNull()
            ?: runCatching { Instant.parse(text).atZone(zone).toLocalDate() }.getOrNull()
            ?: runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
    }
}
