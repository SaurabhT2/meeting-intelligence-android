package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

// Phase 6 completion (P6-03 venues, P6-04 in-record map, P6-08 conference/offsite mode).
// Typed models and parsers for the API responses. Pure logic, no Android dependencies besides org.json.

/** Longest event the API accepts, in days between the first and last day. */
internal const val MAX_EVENT_SPAN_DAYS = 30L

data class LocationMapPoint(
    val boundary: String,
    val latitude: Double,
    val longitude: Double,
    val precision: String,
    val venueLabel: String?,
    /** Normalised plot position in [0, 1], north up, computed by the API. */
    val x: Float,
    val y: Float,
    /** Rounding uncertainty as a fraction of the plot width, or null for exact points. */
    val uncertaintyFraction: Float?
)

data class LocationMapPlot(
    val status: String,
    val points: List<LocationMapPoint>,
    /** Venue labels for snapshots that have no coordinates. */
    val labels: List<String>,
    val scaleBarMeters: Double?,
    val scaleBarFraction: Float?,
    val straightLineMeters: Double?,
    val handoffDisclosure: String
) {
    val hasPlot: Boolean get() = status == "ok" && points.isNotEmpty()
}

/** A snapshot with coordinates that can be named as a saved venue. */
internal data class SnapshotChoice(val id: String, val label: String)

data class LocationVenueSummary(val id: String, val name: String, val radiusMeters: Int)

data class LocationVenueSuggestion(val venueId: String, val name: String, val distanceMeters: Double)

data class LocationEventSummary(
    val id: String,
    val name: String,
    val kind: String,
    val startsOn: String,
    val endsOn: String,
    val timezone: String,
    val meetingCount: Int
)

data class LocationEventDay(val date: String, val outsideWindow: Boolean, val lines: List<String>)

data class LocationEventBriefing(
    val name: String,
    val timezone: String,
    val meetingCount: Int,
    val days: List<LocationEventDay>,
    val venues: List<String>,
    val linkedEntities: List<String>,
    val inferencePolicy: String
)

/**
 * Text value of [key], or null when it is missing, JSON null or blank.
 * Android's org.json returns the literal string "null" from optString for a JSON null, so use this instead.
 */
internal fun JSONObject.optTextOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun JSONObject.nullableString(key: String): String? = optTextOrNull(key)

private fun JSONObject.nullableDouble(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

internal fun parseLocationMapPlot(json: JSONObject): LocationMapPlot {
    val points = (json.optJSONArray("points") ?: JSONArray()).objects().mapNotNull { point ->
        val latitude = point.nullableDouble("latitude") ?: return@mapNotNull null
        val longitude = point.nullableDouble("longitude") ?: return@mapNotNull null
        LocationMapPoint(
            boundary = point.optString("boundary"),
            latitude = latitude,
            longitude = longitude,
            precision = point.optString("precision", "approximate"),
            venueLabel = point.nullableString("venue_label"),
            x = point.optDouble("x", 0.5).toFloat(),
            y = point.optDouble("y", 0.5).toFloat(),
            uncertaintyFraction = point.nullableDouble("uncertainty_fraction")?.toFloat()
        )
    }
    val labels = (json.optJSONArray("labels") ?: JSONArray()).objects().mapNotNull { label ->
        label.nullableString("venue_label")?.let { text ->
            (label.nullableString("boundary")?.uppercase(Locale.US) ?: "VENUE") + ": " + text
        }
    }
    return LocationMapPlot(
        status = json.optString("status", "no_location"),
        points = points,
        labels = labels,
        scaleBarMeters = json.nullableDouble("scale_bar_meters"),
        scaleBarFraction = json.nullableDouble("scale_bar_fraction")?.toFloat(),
        straightLineMeters = json.nullableDouble("straight_line_distance_meters"),
        handoffDisclosure = json.optString("handoff_disclosure").ifBlank {
            "Opening a map app or website sends these coordinates to that service. Nothing is sent unless you choose to open it."
        }
    )
}

/** Snapshots that have coordinates, labelled for a picker. Venue-only snapshots cannot become saved venues. */
internal fun parseSnapshotChoices(array: JSONArray): List<SnapshotChoice> =
    array.objects().mapNotNull { snapshot ->
        val id = snapshot.optTextOrNull("id") ?: return@mapNotNull null
        if (snapshot.nullableDouble("latitude") == null || snapshot.nullableDouble("longitude") == null) return@mapNotNull null
        SnapshotChoice(
            id = id,
            label = snapshot.optString("boundary").uppercase(Locale.US) + " · " + snapshot.optString("precision") +
                (snapshot.optTextOrNull("venue_label")?.let { " · $it" } ?: "")
        )
    }

internal fun parseLocationVenues(array: JSONArray): List<LocationVenueSummary> =
    array.objects().mapNotNull { venue ->
        val id = venue.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        LocationVenueSummary(id, venue.optString("name"), venue.optInt("radius_meters", 250))
    }

internal fun parseLocationVenueSuggestions(array: JSONArray): List<LocationVenueSuggestion> =
    array.objects().mapNotNull { item ->
        val id = item.optString("venue_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        LocationVenueSuggestion(id, item.optString("name"), item.optDouble("distance_meters", 0.0))
    }

internal fun parseLocationEvents(array: JSONArray): List<LocationEventSummary> =
    array.objects().mapNotNull { event ->
        val id = event.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        LocationEventSummary(
            id = id,
            name = event.optString("name"),
            kind = event.optString("kind"),
            startsOn = event.optString("starts_on"),
            endsOn = event.optString("ends_on"),
            timezone = event.optString("timezone", "UTC"),
            meetingCount = event.optInt("meeting_count", 0)
        )
    }

internal fun parseLocationEventBriefing(json: JSONObject): LocationEventBriefing {
    val event = json.optJSONObject("event") ?: JSONObject()
    val timezone = event.optString("timezone", "UTC")
    val days = (json.optJSONArray("days") ?: JSONArray()).objects().map { day ->
        val lines = (day.optJSONArray("meetings") ?: JSONArray()).objects().map { meeting ->
            val venues = (meeting.optJSONArray("snapshots") ?: JSONArray()).objects()
                .mapNotNull { it.nullableString("venue_label") }
                .distinct()
            val title = meeting.nullableString("title") ?: "Untitled meeting"
            formatLocalTime(meeting.nullableString("started_at"), timezone) + " · " + title +
                if (venues.isEmpty()) "" else " · " + venues.joinToString(", ")
        }
        LocationEventDay(day.optString("date"), day.optBoolean("outside_event_window", false), lines)
    }
    val venues = (json.optJSONArray("venues") ?: JSONArray()).let { array ->
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { text -> text.isNotBlank() } }
    }
    val entities = (json.optJSONArray("linked_entities") ?: JSONArray()).objects().map { entity ->
        (entity.nullableString("name") ?: "Unnamed") + " (" + entity.optInt("meeting_count", 0) + ")"
    }
    return LocationEventBriefing(
        name = event.optString("name"),
        timezone = timezone,
        meetingCount = json.optInt("meeting_count", 0),
        days = days,
        venues = venues,
        linkedEntities = entities,
        inferencePolicy = json.optString("inference_policy")
    )
}

internal fun formatMeters(meters: Double, locale: Locale = Locale.US): String =
    if (meters < 1000.0) "${meters.roundToInt()} m" else String.format(locale, "%.1f km", meters / 1000.0)

/** Local wall-clock time (HH:mm) of an ISO-8601 instant in the event's time zone; falls back to the raw text. */
internal fun formatLocalTime(iso: String?, zoneId: String): String {
    if (iso.isNullOrBlank()) return "time unknown"
    return try {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.of(zoneId)).toLocalTime()
            .withSecond(0).withNano(0).toString()
    } catch (_: Exception) {
        iso
    }
}

/** True when both dates parse as ISO yyyy-MM-dd, the end is not before the start, and the span fits the API limit. */
internal fun isValidEventWindow(startsOn: String, endsOn: String): Boolean = try {
    val start = LocalDate.parse(startsOn.trim())
    val end = LocalDate.parse(endsOn.trim())
    !end.isBefore(start) && ChronoUnit.DAYS.between(start, end) <= MAX_EVENT_SPAN_DAYS
} catch (_: DateTimeParseException) {
    false
}

/** True when the given IANA zone id is known to the JVM. */
internal fun isKnownTimeZone(zoneId: String): Boolean = try {
    ZoneId.of(zoneId.trim())
    true
} catch (_: Exception) {
    false
}
