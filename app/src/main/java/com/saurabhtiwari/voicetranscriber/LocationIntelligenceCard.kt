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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

@Composable
internal fun LocationIntelligenceCard() {
    val context = LocalContext.current
    val repository = remember { LocationSnapshotRepository(context) }
    val capture = remember { OneShotMeetingLocationCapture(context) }
    val scope = rememberCoroutineScope()
    var globalEnabled by remember { mutableStateOf(repository.globallyEnabled) }
    var exactEnabled by remember { mutableStateOf(repository.exactEnabled) }
    var meetingId by remember { mutableStateOf("") }
    var meetingEnabled by remember { mutableStateOf(false) }
    var venue by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Off by default. No location permission is requested until you opt in for a meeting.") }
    var refresh by remember { mutableStateOf(0) }
    var pendingBoundary by remember { mutableStateOf<LocationBoundary?>(null) }

    fun saveSnapshot(boundary: LocationBoundary) {
        scope.launch {
            val found = try { capture.capture(exactEnabled) } catch (_: Exception) { null }
            try {
                repository.save(capture.snapshot(meetingId.trim(), boundary, found?.first, found?.second, venue))
                status = if (found == null) "Saved the boundary without coordinates; location was unavailable." else "Saved a ${found.second.name.lowercase()} location snapshot."
                refresh++
            } catch (failure: Exception) {
                status = failure.message ?: "Unable to save the location snapshot."
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val boundary = pendingBoundary
        pendingBoundary = null
        if (boundary != null && (coarseGranted || venue.isNotBlank())) saveSnapshot(boundary)
        else status = "Location permission was not granted. Recording and meetings are unaffected."
    }

    fun requestSnapshot(boundary: LocationBoundary) {
        if (!globalEnabled || !meetingEnabled || meetingId.isBlank()) {
            status = "Enable location tagging and consent for this meeting first."
            return
        }
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!coarse && venue.isNotBlank()) {
            saveSnapshot(boundary)
            return
        }
        if (!coarse || (exactEnabled && !fine)) {
            pendingBoundary = boundary
            val requested = if (exactEnabled) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
            permissionLauncher.launch(requested)
        } else saveSnapshot(boundary)
    }

    val snapshots = remember(refresh) { repository.list(meetingId.trim().takeIf { it.isNotBlank() }) }
    WorkspaceCard {
        PanelHeading(
            icon = androidx.compose.material.icons.Icons.Default.Lock,
            title = "Contextual location",
            subtitle = "Optional meeting context, stored on this device only.",
            tag = "PHASE 6"
        )
        Text(
            "Location is off by default. For each meeting, explicitly consent and tap a boundary action. This never runs in the background.",
            color = Muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Enable location tagging", fontWeight = FontWeight.SemiBold)
                Text("Global opt-in; each meeting still needs its own consent.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
            Switch(checked = globalEnabled, onCheckedChange = {
                globalEnabled = it
                repository.globallyEnabled = it
                if (!it) status = "Location tagging disabled. Existing snapshots are retained until independently deleted."
            })
        }
        if (globalEnabled) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Allow exact location", fontWeight = FontWeight.SemiBold)
                    Text("Off uses rounded approximate coordinates.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
                Switch(checked = exactEnabled, onCheckedChange = {
                    exactEnabled = it
                    repository.exactEnabled = it
                })
            }
            OutlinedTextField(
                value = meetingId,
                onValueChange = { meetingId = it; meetingEnabled = repository.isMeetingEnabled(it.trim()) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Meeting ID") },
                placeholder = { Text("Enter an existing meeting ID") }
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Consent for this meeting", fontWeight = FontWeight.SemiBold)
                    Text("Required separately for every meeting.", color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = meetingEnabled,
                    enabled = meetingId.isNotBlank(),
                    onCheckedChange = {
                        meetingEnabled = it
                        repository.setMeetingEnabled(meetingId.trim(), it)
                    }
                )
            }
            OutlinedTextField(
                value = venue, onValueChange = { venue = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Venue label (optional)") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { requestSnapshot(LocationBoundary.START) },
                    enabled = meetingEnabled && meetingId.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("Start snapshot") }
                Button(
                    onClick = { requestSnapshot(LocationBoundary.END) },
                    enabled = meetingEnabled && meetingId.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("End snapshot") }
            }
        }
        Text(status, color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        Text("${snapshots.size} saved location snapshots", style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
        snapshots.take(5).forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${item.boundary.name.lowercase()} · ${item.precision.name.lowercase()}", fontWeight = FontWeight.SemiBold)
                Text(item.venueLabel ?: item.capturedAt, color = Muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                if (item.latitude != null && item.longitude != null) {
                    TextButton(onClick = {
                        val uri = Uri.parse("geo:${item.latitude},${item.longitude}?q=${item.latitude},${item.longitude}")
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }) { Text("Open map") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("application/json")
                        .putExtra(Intent.EXTRA_TEXT, repository.exportJson())
                    context.startActivity(Intent.createChooser(send, "Export location data"))
                },
                enabled = snapshots.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { Text("Export") }
            OutlinedButton(
                onClick = {
                    if (meetingId.isNotBlank()) repository.deleteMeeting(meetingId.trim()) else repository.deleteAll()
                    refresh++
                    status = "Location metadata deleted independently. Meeting content and recordings were not changed."
                },
                enabled = snapshots.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) { Text(if (meetingId.isNotBlank()) "Delete meeting data" else "Delete all") }
        }
        Text(
            "Local-only first increment: cloud sync, account-wide search, customer/project association and cross-device deletion await the owner-scoped API and RLS contract.",
            color = Muted,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
        )
    }
}
