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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import androidx.core.content.ContextCompat
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

enum class LocationBoundary { START, END }
enum class LocationPrecision { APPROXIMATE, EXACT }

data class MeetingLocationSnapshot(
    val id: String,
    val meetingId: String,
    val boundary: LocationBoundary,
    val precision: LocationPrecision,
    val latitude: Double?,
    val longitude: Double?,
    val venueLabel: String?,
    val capturedAt: String,
    val source: String,
    val consentVersion: String
)

/** Local-only Phase 6 storage. No location data is uploaded by this repository. */
class LocationSnapshotRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("phase6_location", Context.MODE_PRIVATE)

    var globallyEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLOBAL, false)
        set(value) { prefs.edit().putBoolean(KEY_GLOBAL, value).apply() }

    var exactEnabled: Boolean
        get() = prefs.getBoolean(KEY_EXACT, false)
        set(value) { prefs.edit().putBoolean(KEY_EXACT, value).apply() }

    fun isMeetingEnabled(meetingId: String): Boolean =
        prefs.getStringSet(KEY_MEETINGS, emptySet()).orEmpty().contains(meetingId)

    fun setMeetingEnabled(meetingId: String, enabled: Boolean) {
        require(meetingId.isNotBlank())
        val values = prefs.getStringSet(KEY_MEETINGS, emptySet()).orEmpty().toMutableSet()
        if (enabled) values.add(meetingId) else values.remove(meetingId)
        prefs.edit().putStringSet(KEY_MEETINGS, values).apply()
    }

    fun save(snapshot: MeetingLocationSnapshot) {
        require(globallyEnabled && isMeetingEnabled(snapshot.meetingId)) {
            "Enable location tagging and consent for this meeting before saving a snapshot."
        }
        val rows = readJson()
        rows.put(snapshot.toJson())
        prefs.edit().putString(KEY_SNAPSHOTS, encrypt(rows.toString())).apply()
    }

    fun list(meetingId: String? = null): List<MeetingLocationSnapshot> {
        val rows = readJson()
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toSnapshot() }
            .filter { meetingId.isNullOrBlank() || it.meetingId.contains(meetingId, ignoreCase = true) }
            .sortedByDescending { it.capturedAt }
    }

    fun deleteMeeting(meetingId: String) {
        val rows = JSONArray()
        list().filterNot { it.meetingId == meetingId }.forEach { rows.put(it.toJson()) }
        prefs.edit().putString(KEY_SNAPSHOTS, rows.toString()).apply()
        setMeetingEnabled(meetingId, false)
    }

    fun deleteAll() {
        prefs.edit().remove(KEY_SNAPSHOTS).remove(KEY_MEETINGS).apply()
    }

    fun exportJson(): String = JSONObject()
        .put("schema_version", 1)
        .put("exported_at", Instant.now().toString())
        .put("snapshots", JSONArray().also { rows -> list().forEach { rows.put(it.toJson()) } })
        .toString(2)

    private fun readJson(): JSONArray {
        return try {
            val encrypted = prefs.getString(KEY_SNAPSHOTS, null) ?: return JSONArray()
            JSONArray(decrypt(encrypted))
        } catch (_: Exception) { JSONArray() }
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 12) { "Invalid encrypted location payload." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, combined.copyOfRange(0, 12)))
        return String(cipher.doFinal(combined.copyOfRange(12, combined.size)), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun MeetingLocationSnapshot.toJson() = JSONObject()
        .put("id", id).put("meeting_id", meetingId).put("boundary", boundary.name.lowercase())
        .put("precision", precision.name.lowercase())
        .put("latitude", latitude ?: JSONObject.NULL).put("longitude", longitude ?: JSONObject.NULL)
        .put("venue_label", venueLabel ?: JSONObject.NULL).put("captured_at", capturedAt)
        .put("source", source).put("consent_version", consentVersion)

    private fun JSONObject.toSnapshot() = MeetingLocationSnapshot(
        id = optString("id"), meetingId = optString("meeting_id"),
        boundary = if (optString("boundary") == "end") LocationBoundary.END else LocationBoundary.START,
        precision = if (optString("precision") == "exact") LocationPrecision.EXACT else LocationPrecision.APPROXIMATE,
        latitude = if (isNull("latitude")) null else optDouble("latitude"),
        longitude = if (isNull("longitude")) null else optDouble("longitude"),
        venueLabel = if (isNull("venue_label")) null else optString("venue_label"),
        capturedAt = optString("captured_at"), source = optString("source"),
        consentVersion = optString("consent_version")
    )

    companion object {
        private const val KEY_GLOBAL = "global_enabled"
        private const val KEY_EXACT = "exact_enabled"
        private const val KEY_MEETINGS = "meeting_consents"
        private const val KEY_SNAPSHOTS = "snapshots_encrypted"
        private const val KEY_ALIAS = "meeting_phase6_location_v1"
        const val CONSENT_VERSION = "phase6-v1"
    }
}

/** A one-shot foreground location request. No service, polling, geofence or background access. */
class OneShotMeetingLocationCapture(private val context: Context) {
    suspend fun capture(exactRequested: Boolean): Pair<Location, LocationPrecision>? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!coarse) return null
        val precision = if (exactRequested && fine) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = try {
            if (precision == LocationPrecision.EXACT && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER
            else if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else return null
        } catch (_: SecurityException) { return null }

        val result = try {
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
        } catch (_: Exception) { null }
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
            id = UUID.randomUUID().toString(), meetingId = meetingId,
            boundary = boundary,
            precision = if (exact) LocationPrecision.EXACT else LocationPrecision.APPROXIMATE,
            latitude = location?.latitude?.let { if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0 },
            longitude = location?.longitude?.let { if (exact) it else kotlin.math.round(it * 1000.0) / 1000.0 },
            venueLabel = venueLabel?.trim()?.takeIf { it.isNotEmpty() },
            capturedAt = Instant.now().toString(),
            source = if (location == null) "manual" else "device_location",
            consentVersion = LocationSnapshotRepository.CONSENT_VERSION
        )
    }
}
