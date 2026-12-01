package com.saurabhtiwari.voicetranscriber

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun LocationIntelligenceCard(
    defaultMeetingId: String? = null,
    availableMeetings: List<RecordingItem> = emptyList()
) {
    val context = LocalContext.current
    val backend = remember { WorkspaceServices.from(context).backend }
    val capture = remember { OneShotMeetingLocationCapture(context) }
    val scope = rememberCoroutineScope()

    var globalEnabled by remember { mutableStateOf(false) }
    var globalExact by remember { mutableStateOf(false) }
    var meetingId by remember { mutableStateOf("") }
    var meetingPickerExpanded by remember { mutableStateOf(false) }
    var meetingEnabled by remember { mutableStateOf(false) }
    var meetingExact by remember { mutableStateOf(false) }
    var venue by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var entityId by remember { mutableStateOf("") }
    var entityOptions by remember { mutableStateOf(JSONArray()) }
    var entityPickerExpanded by remember { mutableStateOf(false) }
    var associationType by remember { mutableStateOf("account") }
    var status by remember { mutableStateOf("Location is off by default. No permission is requested until you capture a meeting boundary.") }
    var snapshots by remember { mutableStateOf(JSONArray()) }
    var mapPlot by remember { mutableStateOf<LocationMapPlot?>(null) }
    var venues by remember { mutableStateOf<List<LocationVenueSummary>>(emptyList()) }
    var venueSuggestions by remember { mutableStateOf<List<LocationVenueSuggestion>>(emptyList()) }
    var venueSuggestionsFor by remember { mutableStateOf<String?>(null) }
    var locationEvents by remember { mutableStateOf<List<LocationEventSummary>>(emptyList()) }
    var eventBriefing by remember { mutableStateOf<LocationEventBriefing?>(null) }
    var searchResults by remember { mutableStateOf(JSONArray()) }
    var travelTimeline by remember { mutableStateOf(JSONArray()) }
    var briefing by remember { mutableStateOf<JSONObject?>(null) }
    var pendingBoundary by remember { mutableStateOf<LocationBoundary?>(null) }
    var busy by remember { mutableStateOf(false) }

    /** Runs a backend action with the busy flag, keeping coroutine cancellation intact. */
    fun runGuarded(failure: String, block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                status = error.message ?: failure
            } finally {
                busy = false
            }
        }
    }

    fun refreshMap() {
        val requested = meetingId.trim()
        if (requested.isEmpty()) {
            mapPlot = null
            return
        }
        scope.launch {
            try {
                val plot = parseLocationMapPlot(backend.getMeetingLocationMap(requested))
                // Ignore a slow response for a meeting the user has already switched away from.
                if (requested == meetingId.trim()) mapPlot = plot
            } catch (error: Exception) {
                status = error.message ?: "Unable to load the location map."
            }
        }
    }

    fun openMapApp(latitude: Double, longitude: Double) {
        val uri = Uri.parse("geo:" + latitude + "," + longitude + "?q=" + latitude + "," + longitude)
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            status = "No map application is available on this device."
        }
    }

    fun refreshMeetingData() {
        if (meetingId.isBlank()) {
            snapshots = JSONArray()
            mapPlot = null
            meetingEnabled = false
            meetingExact = false
            return
        }
        snapshots = JSONArray()
        mapPlot = null
        meetingEnabled = false
        meetingExact = false
        refreshMap()
        scope.launch {
            try {
                val rows = backend.loadMeetingLocationSnapshots(meetingId.trim())
                val consent = backend.getMeetingLocationConsent(meetingId.trim())
                snapshots = rows
                meetingEnabled = consent?.optBoolean("enabled") ?: false
                meetingExact = consent?.optBoolean("allow_exact") ?: false
            } catch (error: Exception) {
                status = error.message ?: "Unable to load this meeting's location data."
            }
        }
    }

    LaunchedEffect(defaultMeetingId) {
        if (!defaultMeetingId.isNullOrBlank()) {
            meetingId = defaultMeetingId
            refreshMeetingData()
        }
    }

    LaunchedEffect(Unit) {
        try {
            val preferences = backend.getLocationPreferences()
            globalEnabled = preferences.optBoolean("enabled", false)
            globalExact = preferences.optBoolean("allow_exact", false)
            status = if (globalEnabled) "Global location tagging is enabled. Each meeting still requires separate consent."
                else "Location is off by default. No location permission has been requested."
        } catch (error: Exception) {
            status = error.message ?: "Unable to load location preferences."
        }
    }

    LaunchedEffect(associationType, globalEnabled) {
        if (!globalEnabled) {
            entityOptions = JSONArray()
            return@LaunchedEffect
        }
        try {
            entityOptions = backend.loadMemoryEntities(associationType)
        } catch (error: Exception) {
            status = error.message ?: "Unable to load accounts and projects."
        }
    }

    LaunchedEffect(globalEnabled) {
        if (!globalEnabled) {
            venues = emptyList()
            locationEvents = emptyList()
            eventBriefing = null
            return@LaunchedEffect
        }
        try {
            venues = parseLocationVenues(backend.loadLocationVenues())
            locationEvents = parseLocationEvents(backend.loadLocationEvents())
        } catch (error: Exception) {
            status = error.message ?: "Unable to load saved venues and events."
        }
    }

    val entityChoices = remember(entityOptions) {
        (0 until entityOptions.length()).mapNotNull { entityOptions.optJSONObject(it) }
    }
    val selectedEntityName = entityChoices.firstOrNull {
        it.optString("id") == entityId
    }?.optString("canonical_name")?.takeIf { it.isNotBlank() }

    fun saveSnapshot(boundary: LocationBoundary) {
        scope.launch {
            busy = true
            try {
                val exactRequested = globalExact && meetingExact
                val found = try { capture.capture(exactRequested) } catch (_: Exception) { null }
                val location = found?.first
                val precision = found?.second ?: LocationPrecision.APPROXIMATE
                if (location == null && venue.isBlank()) {
                    status = "Location is unavailable. Enter a venue label to save a venue-only snapshot."
                    return@launch
                }
                val snapshot = capture.snapshot(meetingId.trim(), boundary, location, precision, venue)
                val saved = backend.createMeetingLocationSnapshot(
                    meetingId = meetingId.trim(),
                    boundary = boundary.name.lowercase(),
                    precision = snapshot.precision.name.lowercase(),
                    latitude = snapshot.latitude,
                    longitude = snapshot.longitude,
                    venueLabel = snapshot.venueLabel,
                    source = snapshot.source,
                    idempotencyKey = snapshot.idempotencyKey,
                    capturedAt = snapshot.capturedAt
                )
                status = "Saved " + saved.optString("precision", "approximate") +
                    " " + boundary.name.lowercase() + " snapshot to your workspace."
                snapshots = backend.loadMeetingLocationSnapshots(meetingId.trim())
                refreshMap()
            } catch (error: Exception) {
                status = error.message ?: "Unable to save the location snapshot."
            } finally {
                busy = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val boundary = pendingBoundary
        pendingBoundary = null
        if (boundary != null && (coarseGranted || venue.isNotBlank())) {
            saveSnapshot(boundary)
        } else {
            status = "Location permission was not granted. Recording and meeting capture are unaffected."
        }
    }

    fun requestSnapshot(boundary: LocationBoundary) {
        if (!globalEnabled || !meetingEnabled || meetingId.isBlank()) {
            status = "Enable global location tagging and consent for this meeting first."
            return
        }
        val coarseGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fineGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val exactRequested = globalExact && meetingExact
        if (!coarseGranted && venue.isNotBlank()) {
            saveSnapshot(boundary)
            return
        }
        if (!coarseGranted || (exactRequested && !fineGranted)) {
            pendingBoundary = boundary
            permissionLauncher.launch(
                if (exactRequested) arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        } else {
            saveSnapshot(boundary)
        }
    }

    WorkspaceCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("📍", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Contextual location", fontWeight = FontWeight.Bold)
                Text(
                    "Meeting places, snapshots and travel context · PHASE 6",
                    color = Muted,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                )
            }
        }
        Text(
            "Location is off by default. After global and meeting consent, snapshots are saved to your authenticated private workspace. Captures are one-shot foreground actions; no background tracking or continuous collection.",
            color = Muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Enable location tagging", fontWeight = FontWeight.SemiBold)
                Text("Global opt-in. Existing meeting consents are revoked when this is switched off.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = globalEnabled,
                enabled = !busy,
                onCheckedChange = { enabled ->
                    scope.launch {
                        busy = true
                        try {
                            val result = backend.updateLocationPreferences(enabled, if (enabled) globalExact else false)
                            globalEnabled = result.optBoolean("enabled")
                            globalExact = result.optBoolean("allow_exact")
                            if (!enabled) {
                                meetingEnabled = false
                                meetingExact = false
                            }
                            status = if (enabled) "Location tagging enabled. Grant consent separately for each meeting."
                                else "Location tagging disabled. Meeting content and existing location records were not deleted."
                        } catch (error: Exception) {
                            status = error.message ?: "Unable to update location preferences."
                        } finally {
                            busy = false
                        }
                    }
                }
            )
        }
        if (globalEnabled) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Allow exact location", fontWeight = FontWeight.SemiBold)
                    Text("Off by default. Approximate is used unless both exact-consent switches are enabled.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = globalExact,
                    enabled = !busy,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            busy = true
                            try {
                                val result = backend.updateLocationPreferences(true, enabled)
                                globalExact = result.optBoolean("allow_exact")
                                if (!enabled) meetingExact = false
                                status = if (enabled) "Exact precision is enabled globally; each meeting still needs exact consent."
                                    else "Exact precision disabled globally."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to update exact-location preference."
                            } finally {
                                busy = false
                            }
                        }
                    }
                )
            }
            if (availableMeetings.any { !it.isLocalOnly && !it.meetingId.isNullOrBlank() }) {
                androidx.compose.foundation.layout.Box {
                    OutlinedButton(onClick = { meetingPickerExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            availableMeetings.firstOrNull { it.meetingId == meetingId }?.title
                                ?: "Choose a synced meeting"
                        )
                    }
                    DropdownMenu(
                        expanded = meetingPickerExpanded,
                        onDismissRequest = { meetingPickerExpanded = false }
                    ) {
                        availableMeetings.filter { !it.isLocalOnly && !it.meetingId.isNullOrBlank() }.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.title) },
                                onClick = {
                                    meetingId = item.meetingId.orEmpty()
                                    meetingEnabled = false
                                    meetingExact = false
                                    meetingPickerExpanded = false
                                    refreshMeetingData()
                                }
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = meetingId,
                onValueChange = { meetingId = it; meetingEnabled = false; meetingExact = false; snapshots = JSONArray(); mapPlot = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Meeting ID") },
                placeholder = { Text("Enter an existing meeting ID") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { refreshMeetingData() },
                    enabled = meetingId.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Load meeting") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val result = backend.deleteMeetingLocationData(meetingId.trim())
                                snapshots = JSONArray()
                                meetingEnabled = false
                                meetingExact = false
                                status = "Deleted " + result.optInt("snapshots_deleted") +
                                    " location snapshots. The meeting and recording were not changed."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to delete this meeting's location data."
                            }
                        }
                    },
                    enabled = meetingId.isNotBlank() && snapshots.length() > 0 && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Delete location data") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Consent for this meeting", fontWeight = FontWeight.SemiBold)
                    Text("Required for start/end snapshots and search.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = meetingEnabled,
                    enabled = meetingId.isNotBlank() && globalEnabled && !busy,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            busy = true
                            try {
                                backend.updateMeetingLocationConsent(meetingId.trim(), enabled, false)
                                meetingEnabled = enabled
                                meetingExact = false
                                status = if (enabled) "Meeting location consent saved."
                                    else "Meeting location consent revoked. Existing snapshots remain until deleted."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to update meeting consent."
                            } finally {
                                busy = false
                            }
                        }
                    }
                )
            }
            if (meetingEnabled && globalExact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow exact location for this meeting", fontWeight = FontWeight.SemiBold)
                        Text("Separate explicit consent required.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = meetingExact,
                        enabled = !busy,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                busy = true
                                try {
                                    backend.updateMeetingLocationConsent(meetingId.trim(), true, enabled)
                                    meetingExact = enabled
                                    status = if (enabled) "Exact location consent saved for this meeting."
                                        else "Exact location consent revoked for this meeting."
                                } catch (error: Exception) {
                                    status = error.message ?: "Unable to update exact-location consent."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    )
                }
            }
            OutlinedTextField(
                value = venue,
                onValueChange = { venue = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Venue label (optional)") },
                placeholder = { Text("Office, client site, conference room…") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { requestSnapshot(LocationBoundary.START) },
                    enabled = meetingEnabled && meetingId.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Start snapshot") }
                Button(
                    onClick = { requestSnapshot(LocationBoundary.END) },
                    enabled = meetingEnabled && meetingId.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("End snapshot") }
            }
        }
        Text(status, color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        Text(snapshots.length().toString() + " saved snapshots for this meeting", style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        for (index in 0 until snapshots.length()) {
            val item = snapshots.optJSONObject(index) ?: continue
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    item.optString("boundary").uppercase() + " · " + item.optString("precision"),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    item.optTextOrNull("venue_label") ?: item.optString("captured_at"),
                    color = Muted,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                backend.deleteLocationSnapshot(item.optString("id"))
                                refreshMeetingData()
                                status = "Location snapshot deleted. The meeting was retained."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to delete snapshot."
                            }
                        }
                    }) { Text("Delete") }
                }
                if (globalEnabled && meetingEnabled) {
                    androidx.compose.foundation.layout.Box {
                        OutlinedButton(
                            onClick = { entityPickerExpanded = true },
                            enabled = entityChoices.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(selectedEntityName ?: "Choose " + associationType)
                        }
                        DropdownMenu(
                            expanded = entityPickerExpanded,
                            onDismissRequest = { entityPickerExpanded = false }
                        ) {
                            entityChoices.forEach { entity ->
                                DropdownMenuItem(
                                    text = { Text(entity.optString("canonical_name", "Unnamed entity")) },
                                    onClick = {
                                        entityId = entity.optString("id")
                                        entityPickerExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = entityId,
                        onValueChange = { entityId = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Or paste an account / project UUID") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { associationType = "account"; entityId = "" },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (associationType == "account") "✓ Account" else "Account") }
                        OutlinedButton(
                            onClick = { associationType = "project"; entityId = "" },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (associationType == "project") "✓ Project" else "Project") }
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        backend.associateLocationWithEntity(
                                            item.optString("id"), entityId.trim(), associationType
                                        )
                                        status = "Location explicitly associated with " + associationType + "."
                                    } catch (error: Exception) {
                                        status = error.message ?: "Unable to associate this location."
                                    }
                                }
                            },
                            enabled = entityId.isNotBlank() && !busy
                        ) { Text("Link") }
                        TextButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        backend.removeLocationEntityAssociation(item.optString("id"), entityId.trim())
                                        status = "Location association removed."
                                    } catch (error: Exception) {
                                        status = error.message ?: "Unable to remove association."
                                    }
                                }
                            },
                            enabled = entityId.isNotBlank() && !busy
                        ) { Text("Unlink") }
                    }
                }
            }
        }
        mapPlot?.let { plot -> LocationMapPlotView(plot, onOpenMap = { latitude, longitude -> openMapApp(latitude, longitude) }) }
        if (globalEnabled) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search locations") },
                placeholder = { Text("Venue, meeting title, account or project") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                searchResults = backend.searchMeetingLocations(
                                    query = searchQuery,
                                    entityId = entityId.trim().takeIf { it.isNotEmpty() }
                                )
                                status = "Location search returned " + searchResults.length() + " results."
                            } catch (error: Exception) {
                                status = error.message ?: "Location search failed."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Search") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                travelTimeline = backend.getLocationTravelTimeline()
                                status = "Loaded " + travelTimeline.length() + " travel timeline events."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to load travel timeline."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Travel timeline") }
            }
            for (index in 0 until searchResults.length()) {
                val result = searchResults.optJSONObject(index) ?: continue
                Text(
                    result.optString("meeting_title", "Meeting") + " · " +
                        result.optString("venue_label", result.optString("boundary")),
                    fontWeight = FontWeight.SemiBold
                )
                Text(result.optString("captured_at"), color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
            for (index in 0 until travelTimeline.length()) {
                val event = travelTimeline.optJSONObject(index) ?: continue
                val distance = if (event.isNull("straight_line_distance_from_previous_meters")) null
                    else event.optDouble("straight_line_distance_from_previous_meters")
                Text(
                    event.optString("captured_at") + " · " +
                        (distance?.let { String.format("%.0f m straight-line", it) } ?: "First captured location"),
                    color = Muted,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                )
            }
            androidx.compose.foundation.layout.Box {
                OutlinedButton(
                    onClick = { entityPickerExpanded = true },
                    enabled = entityChoices.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(selectedEntityName ?: "Choose " + associationType + " for briefing")
                }
                DropdownMenu(
                    expanded = entityPickerExpanded,
                    onDismissRequest = { entityPickerExpanded = false }
                ) {
                    entityChoices.forEach { entity ->
                        DropdownMenuItem(
                            text = { Text(entity.optString("canonical_name", "Unnamed entity")) },
                            onClick = {
                                entityId = entity.optString("id")
                                entityPickerExpanded = false
                            }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = entityId,
                onValueChange = { entityId = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Or paste an account / project UUID") }
            )
            OutlinedButton(
                onClick = {
                    scope.launch {
                        try {
                            briefing = backend.getLocationAwareBriefing(entityId.trim())
                            status = "Loaded consented location context for the selected account/project."
                        } catch (error: Exception) {
                            status = error.message ?: "Unable to load location-aware briefing."
                        }
                    }
                },
                enabled = entityId.isNotBlank()
            ) { Text("Load location-aware briefing") }
            briefing?.let { result ->
                Text("Associated location records: " + result.optInt("location_context_count"))
                Text("Recent venues: " + result.optJSONArray("recent_venues").toString(), color = Muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val data = backend.exportLocationData()
                                val send = Intent(Intent.ACTION_SEND).setType("application/json")
                                    .putExtra(Intent.EXTRA_TEXT, data.toString(2))
                                context.startActivity(Intent.createChooser(send, "Export location data"))
                                status = "Location data export prepared."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to export location data."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Export all") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val result = backend.deleteAllLocationData()
                                snapshots = JSONArray()
                                mapPlot = null
                                venues = emptyList()
                                venueSuggestions = emptyList()
                                venueSuggestionsFor = null
                                locationEvents = emptyList()
                                eventBriefing = null
                                searchResults = JSONArray()
                                travelTimeline = JSONArray()
                                briefing = null
                                globalEnabled = false
                                globalExact = false
                                meetingEnabled = false
                                meetingExact = false
                                status = "Deleted " + result.optInt("snapshots_deleted") +
                                    " location snapshots. Meetings, transcripts and audio were retained."
                            } catch (error: Exception) {
                                status = error.message ?: "Unable to delete location data."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Delete all") }
            }
        }
        VenueLibraryCard(
            enabled = globalEnabled,
            snapshotChoices = parseSnapshotChoices(snapshots),
            venues = venues,
            suggestions = venueSuggestions,
            suggestionsFor = venueSuggestionsFor,
            busy = busy,
            onSave = { snapshotId, name ->
                runGuarded("Unable to save the venue.") {
                    backend.createLocationVenue(snapshotId, name)
                    venues = parseLocationVenues(backend.loadLocationVenues())
                    status = "Venue saved at approximate precision (about 110 m)."
                }
            },
            onSuggest = { snapshotId ->
                runGuarded("Unable to load venue suggestions.") {
                    venueSuggestions = parseLocationVenueSuggestions(backend.suggestLocationVenues(snapshotId))
                    venueSuggestionsFor = snapshotId
                    status = if (venueSuggestions.isEmpty()) "No saved venue is near this snapshot."
                        else "Nothing is applied until you tap Use."
                }
            },
            onApply = { snapshotId, venueId ->
                runGuarded("Unable to apply the venue.") {
                    backend.applyLocationVenue(snapshotId, venueId)
                    venueSuggestions = emptyList()
                    venueSuggestionsFor = null
                    snapshots = backend.loadMeetingLocationSnapshots(meetingId.trim())
                    refreshMap()
                    status = "Venue applied to this snapshot."
                }
            },
            onDelete = { venue ->
                runGuarded("Unable to delete the venue.") {
                    backend.deleteLocationVenue(venue.id)
                    venues = parseLocationVenues(backend.loadLocationVenues())
                    status = "Venue deleted."
                }
            }
        )
        LocationEventsCard(
            enabled = globalEnabled,
            loadedMeetingId = meetingId.trim(),
            events = locationEvents,
            briefing = eventBriefing,
            busy = busy,
            onCreate = { name, kind, startsOn, endsOn, timezone, venueText ->
                runGuarded("Unable to create the event.") {
                    backend.createLocationEvent(name, kind, startsOn, endsOn, timezone, venueText)
                    locationEvents = parseLocationEvents(backend.loadLocationEvents())
                    status = "Event created. Attach meetings to it to build the briefing."
                }
            },
            onAttach = { eventId ->
                runGuarded("Unable to attach the meeting.") {
                    backend.attachMeetingToLocationEvent(eventId, meetingId.trim())
                    locationEvents = parseLocationEvents(backend.loadLocationEvents())
                    eventBriefing = parseLocationEventBriefing(backend.getLocationEventBriefing(eventId))
                    status = "Meeting attached. A meeting belongs to one event, so this moved it if it was in another."
                }
            },
            onDetach = { eventId ->
                runGuarded("This meeting is not attached to the selected event.") {
                    backend.detachMeetingFromLocationEvent(eventId, meetingId.trim())
                    locationEvents = parseLocationEvents(backend.loadLocationEvents())
                    eventBriefing = parseLocationEventBriefing(backend.getLocationEventBriefing(eventId))
                    status = "Meeting removed from the event. The meeting itself was not changed."
                }
            },
            onShowBriefing = { eventId ->
                runGuarded("Unable to load the event briefing.") {
                    eventBriefing = parseLocationEventBriefing(backend.getLocationEventBriefing(eventId))
                    status = "Loaded the event briefing. Only meetings you attached are included."
                }
            },
            onDelete = { eventId ->
                runGuarded("Unable to delete the event.") {
                    backend.deleteLocationEvent(eventId)
                    eventBriefing = null
                    locationEvents = parseLocationEvents(backend.loadLocationEvents())
                    status = "Event deleted. Meetings were not affected."
                }
            }
        )
        Text(
            "Location records are separate from meeting content. Search, briefings and travel timeline use only consented snapshots and explicit account/project links. Travel distances are straight-line estimates, not routes.",
            color = Muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
        )
    }
}
