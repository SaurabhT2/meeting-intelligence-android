package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

data class WorkspaceCommitment(
    val id: String,
    val meetingId: String,
    val text: String,
    val assignee: String?,
    val dueDate: String?,
    val status: String,
    val reviewState: String,
    val carriedFrom: String?,
    val carriedTo: String?,
    val closureEvidence: String?,
    val createdAt: String,
    val updatedAt: String
)

data class WorkspaceCommitmentEvent(
    val id: String,
    val eventType: String,
    val evidence: String?,
    val createdAt: String
)

internal fun JSONObject.toWorkspaceCommitment() = WorkspaceCommitment(
    id = optString("id"),
    meetingId = optString("meeting_id"),
    text = optString("text"),
    assignee = optString("assignee").takeIf { it.isNotBlank() && it != "null" },
    dueDate = optString("due_date").takeIf { it.isNotBlank() && it != "null" },
    status = optString("status", "open"),
    reviewState = optString("review_state", "suggested"),
    carriedFrom = optString("carried_from").takeIf { it.isNotBlank() && it != "null" },
    carriedTo = optString("carried_to").takeIf { it.isNotBlank() && it != "null" },
    closureEvidence = optString("closure_evidence").takeIf { it.isNotBlank() && it != "null" },
    createdAt = optString("created_at"),
    updatedAt = optString("updated_at")
)

internal fun JSONArray.toWorkspaceCommitments() =
    (0 until length()).mapNotNull { optJSONObject(it)?.toWorkspaceCommitment() }

internal fun JSONArray.toWorkspaceCommitmentEvents() =
    (0 until length()).mapNotNull { index ->
        optJSONObject(index)?.let { row ->
            WorkspaceCommitmentEvent(
                id = row.optString("id"),
                eventType = row.optString("event_type").replace('_', ' '),
                evidence = row.optString("evidence").takeIf { it.isNotBlank() && it != "null" },
                createdAt = row.optString("created_at")
            )
        }
    }

@Composable
internal fun CommitmentLedgerContent(vm: MeetingViewModel) {
    var filter by remember { mutableStateOf("all") }
    var selectedMeeting by remember { mutableStateOf("") }
    var meetingMenu by remember { mutableStateOf(false) }
    val meetings = remember(vm.history) {
        vm.history.filter { it.status == "succeeded" && !it.meetingId.isNullOrBlank() }
    }
    val visible = remember(vm.commitments, filter) {
        vm.commitments.filter { item ->
            when (filter) {
                "suggested" -> item.reviewState == "suggested"
                "confirmed" -> item.reviewState == "confirmed" && item.status == "open"
                "closed" -> item.reviewState == "rejected" || item.status != "open"
                else -> true
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Commitment Ledger", style = MaterialTheme.typography.titleLarge)
                Text("Review ownership, carry commitments forward and close with evidence.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = vm::refreshCommitments, enabled = !vm.commitmentsLoading) {
                Text(if (vm.commitmentsLoading) "Loading…" else "Refresh")
            }
        }
        if (vm.commitmentsError.isNotBlank()) Text(vm.commitmentsError, color = MaterialTheme.colorScheme.error)
        // Match the Web ledger's four headline counts without changing API-owned state.
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LedgerMetric("Total current", vm.commitments.size.toString())
                    LedgerMetric("Awaiting review", vm.commitments.count { it.reviewState == "suggested" }.toString())
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LedgerMetric("Confirmed and open", vm.commitments.count { it.reviewState == "confirmed" && it.status == "open" }.toString())
                    LedgerMetric("Closed", vm.commitments.count { it.status == "done" }.toString())
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "All", "suggested" to "Review", "confirmed" to "Open", "closed" to "Closed").forEach { (key, label) ->
                FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Carry-forward suggestions", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { meetingMenu = true }) {
                    Text(meetings.firstOrNull { it.meetingId == selectedMeeting }?.title ?: "Choose target meeting")
                }
                DropdownMenu(expanded = meetingMenu, onDismissRequest = { meetingMenu = false }) {
                    meetings.forEach { meeting ->
                        DropdownMenuItem(text = { Text(meeting.title) }, onClick = {
                            selectedMeeting = meeting.meetingId.orEmpty()
                            meetingMenu = false
                            vm.loadCarryForwardSuggestions(selectedMeeting)
                        })
                    }
                }
                if (selectedMeeting.isNotBlank()) {
                    if (vm.carrySuggestions.isEmpty()) Text("No eligible commitments found.", style = MaterialTheme.typography.bodySmall)
                    vm.carrySuggestions.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.text, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                listOfNotNull(
                                    item.assignee?.let { "Owner: $it" } ?: "Owner not assigned",
                                    item.dueDate?.let { "Due $it" } ?: "No due date"
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text("From meeting ${item.meetingId.take(8)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { vm.carryCommitment(item.id, selectedMeeting) }) { Text("Approve carry-forward") }
                        }
                    }
                } else Text("Choose a meeting to find confirmed, open commitments.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (vm.commitmentsLoading && vm.commitments.isEmpty()) {
            Text("Loading commitments…")
        } else if (visible.isEmpty()) {
            Text("No commitments in this view. Meeting action items appear here when available.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { item ->
                    var evidence by remember(item.id) { mutableStateOf("") }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(item.reviewState.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                                Text("· ${item.status}", style = MaterialTheme.typography.labelSmall)
                            }
                            Text(item.text, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(item.assignee?.let { "Owner: $it" }, item.dueDate?.let { "Due: $it" }).joinToString(" · ").ifBlank { "Owner and due date not assigned" }, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Meeting ${item.meetingId}" + if (item.carriedFrom != null) " · Carried forward" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.reviewState == "suggested") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { vm.reviewCommitment(item.id, "confirmed") }) { Text("Confirm") }
                                    TextButton(onClick = { vm.reviewCommitment(item.id, "rejected") }) { Text("Reject") }
                                }
                            }
                            if (item.reviewState == "confirmed" && item.status == "open") {
                                OutlinedTextField(value = evidence, onValueChange = { evidence = it }, label = { Text("Closure evidence") }, modifier = Modifier.fillMaxWidth())
                                Button(onClick = { vm.closeCommitment(item.id, evidence); evidence = "" }, enabled = evidence.isNotBlank()) { Text("Close commitment") }
                            }
                            item.closureEvidence?.let { Text("Closure evidence: $it", style = MaterialTheme.typography.bodySmall) }
                            TextButton(onClick = { vm.toggleCommitmentHistory(item.id) }) { Text(if (vm.expandedCommitmentId == item.id) "Hide lifecycle history" else "Show lifecycle history") }
                            if (vm.expandedCommitmentId == item.id) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Lifecycle history", style = MaterialTheme.typography.labelMedium)
                                    val events = vm.commitmentEvents[item.id]
                                    if (events == null) Text("Loading history…", style = MaterialTheme.typography.bodySmall)
                                    else if (events.isEmpty()) Text("No events recorded.", style = MaterialTheme.typography.bodySmall)
                                    else events.forEach { event ->
                                        Text("${event.eventType} · ${event.createdAt}", style = MaterialTheme.typography.labelSmall)
                                        event.evidence?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Updated ${item.updatedAt.take(10)}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("ID · ${item.id.take(8)}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun LedgerMetric(title: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
