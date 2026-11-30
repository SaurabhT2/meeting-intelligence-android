package com.saurabhtiwari.voicetranscriber

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class LocationBoundary { START, END }
enum class LocationPrecision { APPROXIMATE, EXACT }

internal data class LocationProviderChoice(
    val provider: String,
    val precision: LocationPrecision
)

internal fun chooseLocationProvider(
    coarsePermissionGranted: Boolean,
    finePermissionGranted: Boolean,
    exactRequested: Boolean,
    gpsEnabled: Boolean,
    networkEnabled: Boolean
): LocationProviderChoice? {
    if (!coarsePermissionGranted) return null
    return when {
        exactRequested && finePermissionGranted && gpsEnabled ->
            LocationProviderChoice(LocationManager.GPS_PROVIDER, LocationPrecision.EXACT)
        networkEnabled ->
            LocationProviderChoice(LocationManager.NETWORK_PROVIDER, LocationPrecision.APPROXIMATE)
        gpsEnabled ->
            LocationProviderChoice(LocationManager.GPS_PROVIDER, LocationPrecision.APPROXIMATE)
        else -> null
    }
}

data class MeetingLocationSnapshot(
    val idempotencyKey: String,
    val meetingId: String,
    val boundary: LocationBoundary,
    val precision: LocationPrecision,
    val latitude: Double?,
    val longitude: Double?,
    val venueLabel: String?,
    val capturedAt: String,
    val source: String
)

internal fun buildMeetingLocationSnapshot(
    meetingId: String,
    boundary: LocationBoundary,
    latitude: Double?,
    longitude: Double?,
    precision: LocationPrecision?,
    venueLabel: String?,
    capturedAt: Instant,
    idempotencyKey: String
): MeetingLocationSnapshot {
    val hasLocation = latitude != null && longitude != null
    val exact = hasLocation && precision == LocationPrecision.EXACT
    return MeetingLocationSnapshot(
        idempotencyKey = idempotencyKey,
        meetingId = meetingId,
        boundary = boundary,
        precision = if (exact) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE,
        latitude = latitude?.let { if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0 },
        longitude = longitude?.let { if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0 },
        venueLabel = venueLabel?.trim()?.takeIf { it.isNotEmpty() },
        capturedAt = capturedAt.toString(),
        source = if (hasLocation) "device_location" else "manual"
    )
}

/** Foreground-only, one-shot location capture. It never starts a service or background request. */
class OneShotMeetingLocationCapture(private val context: Context) {
    suspend fun capture(exactRequested: Boolean): Pair<Location, LocationPrecision>? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!coarse) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providerChoice = try {
            chooseLocationProvider(
                coarsePermissionGranted = coarse,
                finePermissionGranted = fine,
                exactRequested = exactRequested,
                gpsEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER),
                networkEnabled = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            )
        } catch (_: SecurityException) {
            return null
        } ?: return null
        val provider = providerChoice.provider
        val precision = providerChoice.precision

        val result = try {
            withTimeoutOrNull(15_000L) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                suspendCancellableCoroutine<Location?> { continuation ->
                    val signal = CancellationSignal()
                    continuation.invokeOnCancellation { signal.cancel() }
                    try {
                        manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                            if (continuation.isActive) continuation.resume(location)
                        }
                    } catch (_: SecurityException) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                suspendCancellableCoroutine<Location?> { continuation ->
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            if (continuation.isActive) continuation.resume(location)
                        }

                        @Deprecated("Deprecated by Android")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                        override fun onProviderEnabled(provider: String) = Unit
                        override fun onProviderDisabled(provider: String) = Unit
                    }
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                    try {
                        manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    } catch (_: SecurityException) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        return result?.let { it to precision }
    }

    fun snapshot(
        meetingId: String,
        boundary: LocationBoundary,
        location: Location?,
        precision: LocationPrecision?,
        venueLabel: String?
    ): MeetingLocationSnapshot {
        return buildMeetingLocationSnapshot(
            meetingId = meetingId,
            boundary = boundary,
            latitude = location?.latitude,
            longitude = location?.longitude,
            precision = precision,
            venueLabel = venueLabel,
            capturedAt = Instant.now(),
            idempotencyKey = UUID.randomUUID().toString()
        )
    }
}
