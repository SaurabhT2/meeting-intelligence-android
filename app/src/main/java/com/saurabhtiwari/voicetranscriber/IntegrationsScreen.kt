package com.saurabhtiwari.voicetranscriber

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch

@Composable
internal fun IntegrationsContent(vm: MeetingViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var webhookName by remember { mutableStateOf("Meeting Intelligence webhook") }
    var webhookUrl by remember { mutableStateOf("") }
    var eventTypes by remember { mutableStateOf("action.execution_succeeded,approval.granted") }
    var calendarExportText by remember { mutableStateOf<String?>(null) }
    var calendarExportError by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val createCalendarFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.write(calendarExportText.orEmpty())
                } ?: error("Could not open the selected file destination.")
            }.onSuccess { calendarExportError = "Calendar export saved." }
                .onFailure { calendarExportError = it.localizedMessage ?: "Calendar export could not be saved." }
        }
    }

    LaunchedEffect(Unit) {
        if (vm.integrationDirectory == null) vm.refreshIntegrations()
        if (vm.notificationPrefs == null) vm.refreshWorkflow()
    }

    // Web refreshes its provider directory when the browser regains focus after OAuth.
    // Refresh Android's API-owned connection state when returning from the external auth app.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshIntegrations()
                // Web refreshes both the provider directory and notification preferences on focus.
                // Refresh the API-owned My Actions snapshot as well so reminder settings and unread
                // notifications reflect changes made on another client while Android was backgrounded.
                vm.refreshWorkflow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val directory = vm.integrationDirectory
    val connectedGoogle = directory?.connections?.any {
        it.provider in setOf("gmail", "google_calendar") && it.status == "connected"
    } == true

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Integrations & Notifications", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Connect existing workflow systems. Provider status comes from the API; unsupported providers are shown as planned, not as connectable.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (vm.notificationPrefs != null) {
            ReminderSettingsCard(vm)
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Calendar export", style = MaterialTheme.typography.titleMedium)
                Text("Export meetings and open commitments as an ICS calendar file.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        scope.launch {
                            calendarExportError = ""
                            runCatching { vm.exportCalendarIcs() }
                                .onSuccess { calendarExportText = it; createCalendarFile.launch("meeting-intelligence.ics") }
                                .onFailure { calendarExportError = it.localizedMessage ?: "Calendar export failed." }
                        }
                    },
                    enabled = !vm.integrationsLoading
                ) { Text("Export ICS") }
                if (calendarExportError.isNotBlank()) Text(calendarExportError, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Google Workspace", style = MaterialTheme.typography.titleMedium)
                if (connectedGoogle) {
                    Text("Google Workspace connection is active.",
                        color = MaterialTheme.colorScheme.primary)
                    directory?.connections?.firstOrNull {
                        it.provider in setOf("gmail", "google_calendar") && it.status == "connected"
                    }?.externalAccountId?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                } else {
                    Text(
                        "Connect Gmail and Google Calendar for approval-bound follow-up delivery and event creation.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = {
                        vm.startGoogleWorkspaceOAuth { authorizationUrl ->
                            if (authorizationUrl.startsWith("https://")) {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authorizationUrl)))
                            }
                        }
                    },
                    enabled = !vm.integrationBusy
                ) {
                    if (vm.integrationBusy) CircularProgressIndicator()
                    else Text(if (connectedGoogle) "Reconnect Google Workspace" else "Connect Google Workspace")
                }
                Text(
                    "Requested permissions are limited to sending email and creating calendar events. Inbox reading and calendar listing are not enabled. External actions still require explicit approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text("Provider directory", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::refreshIntegrations, enabled = !vm.integrationsLoading) {
                        Text(if (vm.integrationsLoading) "Loading…" else "Refresh")
                    }
                }
                if (directory == null && vm.integrationsLoading) {
                    CircularProgressIndicator()
                } else {
                    directory?.providers?.forEach { provider ->
                        val connected = directory.connections.any {
                            it.provider == provider.provider && it.status == "connected"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row {
                                Text(provider.provider.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f))
                                Text(
                                    if (connected) "Connected" else if (provider.status.startsWith("available")) "Available" else "Planned",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (connected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("\${provider.category.replace('_', ' ')} · \${provider.mode}",
                                style = MaterialTheme.typography.labelSmall)
                            Text(provider.status, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Signed webhooks", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = webhookName,
                    onValueChange = { webhookName = it },
                    label = { Text("Webhook name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = { webhookUrl = it },
                    label = { Text("Public HTTPS endpoint") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = eventTypes,
                    onValueChange = { eventTypes = it },
                    label = { Text("Events (comma separated)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Button(
                    onClick = {
                        vm.createIntegrationWebhook(
                            webhookName,
                            webhookUrl,
                            eventTypes.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        )
                    },
                    enabled = !vm.integrationBusy &&
                        webhookName.isNotBlank() &&
                        webhookUrl.startsWith("https://", ignoreCase = true) &&
                        eventTypes.split(',').any { it.isNotBlank() }
                ) {
                    if (vm.integrationBusy) CircularProgressIndicator() else Text("Create signed webhook")
                }
                vm.oneTimeWebhookSecret?.let { secret ->
                    Text("Copy this signing secret now. It is shown only once.",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    Text(secret, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Webhook signing secret", secret))
                            vm.dismissWebhookSecret()
                        }) { Text("Copy secret") }
                        TextButton(onClick = vm::dismissWebhookSecret) { Text("Dismiss") }
                    }
                }
                directory?.webhooks?.forEach { webhook ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row {
                            Text(webhook.name, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f))
                            Text(if (webhook.enabled) "Enabled" else "Disabled",
                                style = MaterialTheme.typography.labelSmall)
                        }
                        Text(webhook.targetUrl, style = MaterialTheme.typography.bodySmall)
                        Text(webhook.eventTypes.joinToString(", "), style = MaterialTheme.typography.labelSmall)
                        TextButton(
                            onClick = { vm.deleteIntegrationWebhook(webhook.id) },
                            enabled = !vm.integrationBusy
                        ) { Text("Remove webhook") }
                    }
                }
                if (directory?.webhooks?.isEmpty() == true) {
                    Text("No webhooks configured.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (vm.integrationError.isNotBlank()) {
            Text(vm.integrationError, color = MaterialTheme.colorScheme.error)
        }
    }
}
