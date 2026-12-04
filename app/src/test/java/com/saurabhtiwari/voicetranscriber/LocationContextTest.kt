package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsers for the Phase 6 completion endpoints (venues, map view, events).
 * The fixtures below are real responses produced by whisper-platform-api (LocationMapView, LocationVenue,
 * LocationEvent and the event briefing), so a field rename on either side fails these tests.
 */
class LocationContextTest {
    private val mapOk = """{"meeting_id":"3f2b8c1e-9d4a-4c55-8b0e-1a2b3c4d5e6f","status":"ok","basemap":"none","handoff_disclosure":"Opening a map app or website sends these coordinates to that service. Nothing is sent unless you choose to open it.","points":[{"boundary":"start","latitude":18.5,"longitude":73.8,"precision":"approximate","venue_label":"Pune HQ","captured_at":"2026-12-01T10:00:00Z","x":0.1154,"y":0.7704,"uncertainty_meters":80.0,"uncertainty_fraction":0.0195},{"boundary":"end","latitude":18.52,"longitude":73.83,"precision":"exact","venue_label":null,"captured_at":"2026-12-01T11:00:00Z","x":0.8846,"y":0.2296,"uncertainty_meters":null,"uncertainty_fraction":null}],"labels":[{"boundary":"start","venue_label":"Pune HQ"}],"extent_meters":4112.3,"scale_bar_meters":1000.0,"scale_bar_fraction":0.2432,"straight_line_distance_meters":3866.8}"""
    private val mapLabelOnly = """{"meeting_id":"3f2b8c1e-9d4a-4c55-8b0e-1a2b3c4d5e6f","status":"no_location","basemap":"none","handoff_disclosure":"Opening a map app or website sends these coordinates to that service. Nothing is sent unless you choose to open it.","points":[],"labels":[{"boundary":"start","venue_label":"Room 4"}],"extent_meters":null,"scale_bar_meters":null,"scale_bar_fraction":null,"straight_line_distance_meters":null}"""
    private val venues = """[{"id":"a3cd7f57-687e-4442-97a5-e7ad80f69d6f","owner_id":"d45a14b5-8643-49c0-8aba-d097739bb00e","name":"Pune HQ","latitude":18.52,"longitude":73.857,"radius_meters":250,"created_at":"2026-12-01T09:00:00Z"}]"""
    private val suggestions = """[{"venue_id":"a3cd7f57-687e-4442-97a5-e7ad80f69d6f","name":"Pune HQ","distance_meters":0.0,"within_radius":true}]"""
    private val events = """[{"id":"a7a6508b-ebb7-49e5-999a-241c3649d294","owner_id":"d45a14b5-8643-49c0-8aba-d097739bb00e","name":"PyCon India","kind":"conference","starts_on":"2026-12-01","ends_on":"2026-12-02","timezone":"Asia/Kolkata","venue_label":"Convention Centre","created_at":"2026-11-30T09:00:00Z","meeting_count":2}]"""
    private val briefing = """{"event":{"id":"a7a6508b-ebb7-49e5-999a-241c3649d294","owner_id":"d45a14b5-8643-49c0-8aba-d097739bb00e","name":"PyCon India","kind":"conference","starts_on":"2026-12-01","ends_on":"2026-12-02","timezone":"Asia/Kolkata","venue_label":"Convention Centre","created_at":"2026-11-30T09:00:00+00:00","meeting_count":2},"meeting_count":2,"days":[{"date":"2026-12-01","outside_event_window":false,"meetings":[{"meeting_id":"m1","title":"Keynote","started_at":"2026-12-01T04:30:00+00:00","ended_at":null,"snapshots":[{"boundary":"start","precision":"approximate","venue_label":"Hall A","captured_at":null}]}],"venues":["Hall A"]},{"date":"2026-12-02","outside_event_window":false,"meetings":[{"meeting_id":"m2","title":null,"started_at":"2026-12-02T08:00:00+00:00","ended_at":null,"snapshots":[]}],"venues":[]}],"undated_meetings":[],"venues":["Convention Centre","Hall A"],"linked_entities":[{"entity_id":"acct","name":"Acme","association_type":"account","meeting_count":1}],"inference_policy":"Grouping is explicit: only meetings you attached to this event are included. Nothing is inferred from proximity or dates."}"""

    @Test
    fun mapPlotParsesStartAndEndWithNorthUpPositions() {
        val plot = parseLocationMapPlot(JSONObject(mapOk))
        assertTrue(plot.hasPlot)
        assertEquals(2, plot.points.size)
        val start = plot.points.first { it.boundary == "start" }
        val end = plot.points.first { it.boundary == "end" }
        assertTrue("end is north-east of start", end.y < start.y && end.x > start.x)
        assertTrue(plot.points.all { it.x in 0f..1f && it.y in 0f..1f })
        assertNotNull("approximate point carries uncertainty", start.uncertaintyFraction)
        assertNull("exact point has none", end.uncertaintyFraction)
        assertEquals("Pune HQ", start.venueLabel)
        assertNull(end.venueLabel)
        assertTrue(plot.straightLineMeters!! > 3000.0)
        assertTrue(plot.scaleBarMeters!! > 0.0 && plot.scaleBarFraction!! in 0f..0.4f)
        assertTrue(plot.handoffDisclosure.contains("sends these coordinates"))
    }

    @Test
    fun venueOnlyMapHasNoPlotButKeepsTheLabel() {
        val plot = parseLocationMapPlot(JSONObject(mapLabelOnly))
        assertFalse(plot.hasPlot)
        assertEquals("no_location", plot.status)
        assertEquals(listOf("START: Room 4"), plot.labels)
        assertNull(plot.straightLineMeters)
    }

    @Test
    fun consentRequiredMapShowsNothingAndFallsBackToTheDisclosure() {
        val plot = parseLocationMapPlot(JSONObject("""{"status":"consent_required","points":[],"labels":[]}"""))
        assertFalse(plot.hasPlot)
        assertTrue(plot.points.isEmpty())
        assertTrue(plot.handoffDisclosure.isNotBlank())
    }

    @Test
    fun pointsWithoutCoordinatesAreSkippedInsteadOfCrashing() {
        val plot = parseLocationMapPlot(
            JSONObject("""{"status":"ok","points":[{"boundary":"start","latitude":null,"longitude":null,"x":0.5,"y":0.5}]}""")
        )
        assertTrue(plot.points.isEmpty())
        assertFalse(plot.hasPlot)
    }

    @Test
    fun venuesAndSuggestionsParse() {
        val library = parseLocationVenues(JSONArray(venues))
        assertEquals(1, library.size)
        assertEquals("Pune HQ", library[0].name)
        assertEquals(250, library[0].radiusMeters)
        val nearby = parseLocationVenueSuggestions(JSONArray(suggestions))
        assertEquals(library[0].id, nearby[0].venueId)
        assertEquals(0.0, nearby[0].distanceMeters, 0.01)
    }

    @Test
    fun eventsParse() {
        val list = parseLocationEvents(JSONArray(events))
        assertEquals(1, list.size)
        assertEquals("PyCon India", list[0].name)
        assertEquals("conference", list[0].kind)
        assertEquals("Asia/Kolkata", list[0].timezone)
        assertEquals(2, list[0].meetingCount)
    }

    @Test
    fun eventBriefingGroupsDaysInTheEventTimeZone() {
        val result = parseLocationEventBriefing(JSONObject(briefing))
        assertEquals("PyCon India", result.name)
        assertEquals(2, result.meetingCount)
        assertEquals(listOf("2026-12-01", "2026-12-02"), result.days.map { it.date })
        // 04:30 UTC is 10:00 in Kolkata; 08:00 UTC is 13:30.
        assertEquals(listOf("10:00 · Keynote · Hall A"), result.days[0].lines)
        assertEquals(listOf("13:30 · Untitled meeting"), result.days[1].lines)
        assertEquals(listOf("Convention Centre", "Hall A"), result.venues)
        assertEquals(listOf("Acme (1)"), result.linkedEntities)
        assertTrue(result.days.none { it.outsideWindow })
        assertTrue(result.inferencePolicy.isNotBlank())
    }

    @Test
    fun metersAreFormattedForHumans() {
        assertEquals("0 m", formatMeters(0.4))
        assertEquals("999 m", formatMeters(999.4))
        assertEquals("1.0 km", formatMeters(1000.0))
        assertEquals("3.8 km", formatMeters(3800.0))
    }

    @Test
    fun localTimeUsesTheGivenZoneAndFailsSoftly() {
        assertEquals("time unknown", formatLocalTime(null, "UTC"))
        assertEquals("time unknown", formatLocalTime("  ", "UTC"))
        assertEquals("10:00", formatLocalTime("2026-12-01T04:30:00+00:00", "Asia/Kolkata"))
        assertEquals("20:30", formatLocalTime("2026-12-02T04:30:00Z", "America/Los_Angeles"))
        assertEquals("not-a-time", formatLocalTime("not-a-time", "UTC"))
        assertEquals("2026-12-01T04:30:00+00:00", formatLocalTime("2026-12-01T04:30:00+00:00", "Mars/Olympus"))
    }

    @Test
    fun localTimeHandlesSpringForwardAndFallBackTransitions() {
        // New York skips 02:00 on 8 March 2026.
        assertEquals("01:30", formatLocalTime("2026-03-08T06:30:00Z", "America/New_York"))
        assertEquals("03:30", formatLocalTime("2026-03-08T07:30:00Z", "America/New_York"))

        // The 01:30 wall-clock hour occurs twice when DST ends; both instants stay on the same local time.
        assertEquals("01:30", formatLocalTime("2026-11-01T05:30:00Z", "America/New_York"))
        assertEquals("01:30", formatLocalTime("2026-11-01T06:30:00Z", "America/New_York"))
    }

    @Test
    fun eventWindowMatchesTheApiRules() {
        assertTrue(isValidEventWindow("2026-12-01", "2026-12-03"))
        assertTrue("same day", isValidEventWindow("2026-12-01", "2026-12-01"))
        assertTrue("exactly 30 days apart", isValidEventWindow("2026-12-01", "2026-12-31"))
        assertFalse("31 days apart", isValidEventWindow("2026-12-01", "2027-01-01"))
        assertFalse("ends before it starts", isValidEventWindow("2026-12-05", "2026-12-01"))
        assertFalse("bad format", isValidEventWindow("01/12/2026", "2026-12-02"))
        assertFalse("blank", isValidEventWindow("", ""))
        assertTrue("whitespace is trimmed", isValidEventWindow(" 2026-12-01 ", " 2026-12-02 "))
    }

    @Test
    fun jsonNullTextIsNullNotTheStringNull() {
        val snapshot = JSONObject("""{"venue_label":null,"captured_at":"2026-12-01T10:00:00Z","blank":"  "}""")
        // Verify the JSON null is present without assuming optString's platform-specific fallback.
        assertTrue(snapshot.has("venue_label"))
        assertTrue(snapshot.isNull("venue_label"))
        assertNull(snapshot.optTextOrNull("venue_label"))
        assertNull(snapshot.optTextOrNull("missing"))
        assertNull(snapshot.optTextOrNull("blank"))
        assertEquals("2026-12-01T10:00:00Z", snapshot.optTextOrNull("captured_at"))
    }

    @Test
    fun snapshotChoicesIncludeOnlySnapshotsWithCoordinates() {
        val choices = parseSnapshotChoices(
            JSONArray(
                """[
                {"id":"a","boundary":"start","precision":"approximate","latitude":18.52,"longitude":73.857,"venue_label":"Pune HQ"},
                {"id":"b","boundary":"end","precision":"exact","latitude":18.5,"longitude":73.8,"venue_label":null},
                {"id":"c","boundary":"end","precision":"approximate","latitude":null,"longitude":null,"venue_label":"Room 4"},
                {"boundary":"start","latitude":1.0,"longitude":1.0}
                ]"""
            )
        )
        assertEquals(listOf("a", "b"), choices.map { it.id })
        assertEquals("START · approximate · Pune HQ", choices[0].label)
        assertEquals("END · exact", choices[1].label)
    }

    @Test
    fun timeZonesAreValidated() {
        assertTrue(isKnownTimeZone("Asia/Kolkata"))
        assertTrue(isKnownTimeZone("UTC"))
        assertFalse(isKnownTimeZone("Mars/Olympus"))
        assertFalse(isKnownTimeZone(""))
    }
}
