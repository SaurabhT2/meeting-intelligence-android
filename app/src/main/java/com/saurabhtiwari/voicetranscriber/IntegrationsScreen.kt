package com.saurabhtiwari.voicetranscriber

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun IntegrationsContent(vm: MeetingViewModel) {
    val context = LocalContext.current
    var webhookName by remember { mutableStateOf("Meeting Intelligence webhook") }
    var webhookUrl by remember { mutableStateOf("") }
    var eventTypes by remember { mutableStateOf("action.execution_succeeded,approval.granted") }
    var customVocabularyDraft by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (vm.integrationDirectory == null) vm.refreshIntegrations()
        if (vm.privacyFeatureFlags == null) vm.refreshPrivacyConfiguration()
        if (vm.customVocabulary.isEmpty()) vm.loadProfilePreferences()
    }
    LaunchedEffect(vm.customVocabulary) {
        if (customVocabularyDraft == null) customVocabularyDraft = vm.customVocabulary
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

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Profile settings", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Add names, acronyms, product terms and technical vocabulary to improve future transcription accuracy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vm.profileLoading && customVocabularyDraft == null) {
                    CircularProgressIndicator()
                } else {
                    OutlinedTextField(
                        value = customVocabularyDraft ?: vm.customVocabulary,
                        onValueChange = { customVocabularyDraft = it.take(2_000) },
                        label = { Text("Custom vocabulary") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        supportingText = { Text("${(customVocabularyDraft ?: vm.customVocabulary).length} / 2,000 characters") }
                    )
                    Button(
                        onClick = { vm.saveProfilePreferences(customVocabularyDraft ?: vm.customVocabulary) },
                        enabled = !vm.profileSaving && (customVocabularyDraft ?: vm.customVocabulary) != vm.customVocabulary
                    ) {
                        if (vm.profileSaving) CircularProgressIndicator() else Text("Save profile preferences")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text("Privacy centre", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::refreshPrivacyConfiguration, enabled = !vm.privacyLoading) {
                        Text(if (vm.privacyLoading) "Refreshing…" else "Refresh")
                    }
                }
                val flags = vm.privacyFeatureFlags
                if (flags == null && vm.privacyLoading) {
                    CircularProgressIndicator()
                } else if (flags == null) {
                    Text("Processing configuration is unavailable. Refresh to retry.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    PrivacyFlagRow("Cloud inference", flags.cloudInference,
                        "Keep disabled until provider, data scope, region, retention and workflow consent are approved.")
                    PrivacyFlagRow("Shared GPU transcription", flags.sharedGpuTranscription,
                        "Actual availability also depends on the worker heartbeat.")
                    PrivacyFlagRow("Live transcription", flags.liveTranscription,
                        "Client and server support do not replace device-level acceptance.")
                    PrivacyFlagRow("Meeting assistant", flags.meetingAssistant,
                        "Responses are grounded in owner-scoped meeting data and configured model availability.")
                    PrivacyFlagRow("Meeting notes", flags.meetingNotes,
                        "Release configuration and inference-provider readiness both apply.")
                }
                Text("Feature flags describe current configuration; they do not prove how an individual meeting was processed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Data flow and safeguards", style = MaterialTheme.typography.titleSmall)
                Text("Audio is captured by the client and uploaded to private storage using short-lived signed URLs. The Local Agent performs only configured local inference; the API owns job orchestration, meeting intelligence and persistence. Owner-scoped access controls protect meeting records. Workflow actions require explicit approval and retain audit history.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Controls still incomplete", style = MaterialTheme.typography.titleSmall)
                Text("User-configurable retention policies, a complete participant-consent kit, and account-wide export/delete workflows are not yet available. Meeting-level deletion does not imply account-wide deletion.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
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


@Composable
private fun PrivacyFlagRow(title: String, enabled: Boolean, note: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (enabled) "Enabled" else "Disabled",
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(note, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
