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

/** Foreground-only, one-shot location capture. It never starts a service or background request. */
class OneShotMeetingLocationCapture(private val context: Context) {
    suspend fun capture(exactRequested: Boolean): Pair<Location, LocationPrecision>? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!coarse) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providerAndPrecision = try {
            val gpsEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
            val networkEnabled = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            when {
                exactRequested && fine && gpsEnabled ->
                    LocationManager.GPS_PROVIDER to LocationPrecision.EXACT
                networkEnabled ->
                    LocationManager.NETWORK_PROVIDER to LocationPrecision.APPROXIMATE
                gpsEnabled ->
                    LocationManager.GPS_PROVIDER to LocationPrecision.APPROXIMATE
                else -> return null
            }
        } catch (_: SecurityException) {
            return null
        }
        val provider = providerAndPrecision.first
        val precision = providerAndPrecision.second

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
        val exact = location != null && precision == LocationPrecision.EXACT
        return MeetingLocationSnapshot(
            idempotencyKey = UUID.randomUUID().toString(),
            meetingId = meetingId,
            boundary = boundary,
            precision = if (exact) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE,
            latitude = location?.latitude?.let {
                if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0
            },
            longitude = location?.longitude?.let {
                if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0
            },
            venueLabel = venueLabel?.trim()?.takeIf { it.isNotEmpty() },
            capturedAt = Instant.now().toString(),
            source = if (location == null) "manual" else "device_location"
        )
    }
}
