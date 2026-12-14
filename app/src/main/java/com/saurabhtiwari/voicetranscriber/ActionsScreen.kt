package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionsContent(
    actions: List<WorkspaceActionItem>,
    meetings: List<RecordingItem>,
    loading: Boolean,
    mutationBusy: Boolean,
    error: String,
    onRefresh: () -> Unit,
    onCreate: (meetingId: String, text: String, assignee: String?, dueDate: String?) -> Unit,
    onStatusChange: (WorkspaceActionItem, String) -> Unit,
    onDelete: (WorkspaceActionItem) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    var showCreate by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("open") }
    val availableMeetings = remember(meetings) {
        meetings.filter { it.status == "succeeded" && !it.meetingId.isNullOrBlank() }
    }
    val filtered = remember(actions, filter) {
        if (filter == "all") actions else actions.filter { it.status == filter }
    }

    if (showCreate) {
        var text by remember { mutableStateOf("") }
        var assignee by remember { mutableStateOf("") }
        var dueDate by remember { mutableStateOf("") }
        var showDueDatePicker by remember { mutableStateOf(false) }
        val dueDatePickerState = rememberDatePickerState(
            initialSelectedDateMillis = dueDate.takeIf { it.isNotBlank() }?.let { value ->
                runCatching {
                    LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }.getOrNull()
            }
        )
        var selectedMeetingId by remember {
            mutableStateOf(availableMeetings.firstOrNull()?.meetingId.orEmpty())
        }
        var meetingMenu by remember { mutableStateOf(false) }
        val selectedMeeting = availableMeetings.firstOrNull { it.meetingId == selectedMeetingId }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Add an action") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Action") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = assignee,
                        onValueChange = { assignee = it },
                        label = { Text("Owner (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = dueDate,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Due date") },
                            placeholder = { Text("Optional") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        TextButton(onClick = { showDueDatePicker = true }) {
                            Text(if (dueDate.isBlank()) "Choose" else "Change")
                        }
                        if (dueDate.isNotBlank()) {
                            TextButton(onClick = { dueDate = "" }) { Text("Clear") }
                        }
                    }
                    if (showDueDatePicker) {
                        DatePickerDialog(
                            onDismissRequest = { showDueDatePicker = false },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        dueDatePickerState.selectedDateMillis?.let { millis ->
                                            dueDate = Instant.ofEpochMilli(millis)
                                                .atZone(ZoneOffset.UTC).toLocalDate().toString()
                                        }
                                        showDueDatePicker = false
                                    },
                                    enabled = dueDatePickerState.selectedDateMillis != null
                                ) { Text("Set date") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDueDatePicker = false }) { Text("Cancel") }
                            }
                        ) {
                            DatePicker(state = dueDatePickerState)
                        }
                    }
                    TextButton(
                        onClick = { meetingMenu = true },
                        enabled = !mutationBusy && availableMeetings.isNotEmpty()
                    ) {
                        Text(selectedMeeting?.title ?: "Select source meeting")
                    }
                    DropdownMenu(
                        expanded = meetingMenu,
                        onDismissRequest = { meetingMenu = false }
                    ) {
                        availableMeetings.forEach { meeting ->
                            DropdownMenuItem(
                                text = { Text(meeting.title) },
                                onClick = {
                                    selectedMeetingId = meeting.meetingId.orEmpty()
                                    meetingMenu = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreate(
                            selectedMeetingId,
                            text.trim(),
                            assignee.trim().ifBlank { null },
                            dueDate.trim().ifBlank { null }
                        )
                        showCreate = false
                    },
                    enabled = !mutationBusy && text.isNotBlank() && selectedMeetingId.isNotBlank()
                ) { Text("Save action") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = modifier.padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("My Actions", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Commitments and follow-ups from your meetings.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            IconButton(onClick = onRefresh, enabled = !loading) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh actions")
            }
            Button(
                onClick = { showCreate = true },
                enabled = availableMeetings.isNotEmpty()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Add")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("open", "done", "all").forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(option.replaceFirstChar { it.uppercase() }) }
                )
            }
        }
        if (error.isNotBlank()) {
            InfoMessage(error, AmberTint, Amber)
        }
        if (loading && actions.isEmpty()) {
            Text("Loading your actions…", color = Muted)
        } else if (filtered.isEmpty()) {
            WorkspaceCard {
                Text("No actions here yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Add a follow-up from a completed meeting. Due-date reminders are scheduled on this device.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { action ->
                    val source = meetings.firstOrNull { it.meetingId == action.meetingId }?.title
                        ?: "Meeting"
                    WorkspaceCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = action.status == "done",
                                onCheckedChange = {
                                    onStatusChange(action, if (it) "done" else "open")
                                },
                                enabled = !mutationBusy
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    action.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    listOfNotNull(
                                        action.assignee?.let { "Owner: $it" },
                                        action.dueDate?.let { "Due: $it" },
                                        source
                                    ).joinToString(" · "),
                                    color = Muted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            IconButton(onClick = { onDelete(action) }, enabled = !mutationBusy) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete action",
                                    tint = Muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
