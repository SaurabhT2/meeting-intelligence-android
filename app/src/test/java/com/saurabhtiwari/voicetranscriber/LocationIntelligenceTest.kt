package com.saurabhtiwari.voicetranscriber

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationIntelligenceTest {
    @Test
    fun approximatePermissionSelectsNetworkProviderWhenAvailable() {
        assertEquals(
            LocationProviderChoice("network", LocationPrecision.APPROXIMATE),
            chooseLocationProvider(true, false, false, true, true)
        )
    }

    @Test
    fun exactPrecisionRequiresFinePermissionAndGps() {
        assertEquals(
            LocationProviderChoice("gps", LocationPrecision.EXACT),
            chooseLocationProvider(true, true, true, true, true)
        )
        assertEquals(
            LocationProviderChoice("network", LocationPrecision.APPROXIMATE),
            chooseLocationProvider(true, false, true, true, true)
        )
    }

    @Test
    fun gpsIsAnApproximateFallbackWhenNetworkProviderIsUnavailable() {
        assertEquals(
            LocationProviderChoice("gps", LocationPrecision.APPROXIMATE),
            chooseLocationProvider(true, false, false, true, false)
        )
    }

    @Test
    fun captureIsUnavailableWithoutCoarsePermissionOrEnabledProviders() {
        assertNull(chooseLocationProvider(false, true, true, true, true))
        assertNull(chooseLocationProvider(true, false, false, false, false))
    }

    @Test
    fun approximateSnapshotRoundsCoordinatesAndRetainsProvenance() {
        val instant = Instant.parse("2026-11-30T04:05:06Z")
        val snapshot = buildMeetingLocationSnapshot(
            meetingId = "meeting-123",
            boundary = LocationBoundary.START,
            latitude = 37.774912,
            longitude = -122.419416,
            precision = LocationPrecision.APPROXIMATE,
            venueLabel = "  HQ  ",
            capturedAt = instant,
            idempotencyKey = "idem-1"
        )
        assertEquals(37.775, snapshot.latitude!!, 0.0000001)
        assertEquals(-122.419, snapshot.longitude!!, 0.0000001)
        assertEquals(LocationPrecision.APPROXIMATE, snapshot.precision)
        assertEquals("device_location", snapshot.source)
        assertEquals("HQ", snapshot.venueLabel)
        assertEquals(instant.toString(), snapshot.capturedAt)
        assertEquals("idem-1", snapshot.idempotencyKey)
    }

    @Test
    fun exactSnapshotPreservesCoordinatesWithoutRounding() {
        val snapshot = buildMeetingLocationSnapshot(
            meetingId = "meeting-123",
            boundary = LocationBoundary.END,
            latitude = 37.774912,
            longitude = -122.419416,
            precision = LocationPrecision.EXACT,
            venueLabel = null,
            capturedAt = Instant.EPOCH,
            idempotencyKey = "idem-2"
        )
        assertEquals(37.774912, snapshot.latitude!!, 0.0)
        assertEquals(-122.419416, snapshot.longitude!!, 0.0)
        assertEquals(LocationPrecision.EXACT, snapshot.precision)
        assertEquals("device_location", snapshot.source)
    }

    @Test
    fun venueOnlySnapshotHasNoCoordinatesAndUsesManualSource() {
        val snapshot = buildMeetingLocationSnapshot(
            meetingId = "meeting-123",
            boundary = LocationBoundary.START,
            latitude = null,
            longitude = null,
            precision = LocationPrecision.EXACT,
            venueLabel = "  Client office  ",
            capturedAt = Instant.EPOCH,
            idempotencyKey = "idem-3"
        )
        assertNull(snapshot.latitude)
        assertNull(snapshot.longitude)
        assertEquals(LocationPrecision.APPROXIMATE, snapshot.precision)
        assertEquals("manual", snapshot.source)
        assertEquals("Client office", snapshot.venueLabel)
    }

    @Test
    fun blankVenueLabelIsStoredAsNull() {
        val snapshot = buildMeetingLocationSnapshot(
            meetingId = "meeting-123",
            boundary = LocationBoundary.END,
            latitude = null,
            longitude = null,
            precision = null,
            venueLabel = "  ",
            capturedAt = Instant.EPOCH,
            idempotencyKey = "idem-4"
        )
        assertNull(snapshot.venueLabel)
    }
}
