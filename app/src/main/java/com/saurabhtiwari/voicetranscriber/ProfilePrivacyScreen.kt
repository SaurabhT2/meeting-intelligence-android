package com.saurabhtiwari.voicetranscriber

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
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ProfileSettingsContent(vm: MeetingViewModel) {
    LaunchedEffect(Unit) {
        if (!vm.profileLoading) vm.loadCustomVocabulary()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Profile settings", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Automatic meeting summaries", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Generate a general meeting summary after transcription using your configured notes inference endpoint.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = vm.autoGenerateNotes,
                        onCheckedChange = vm::updateAutoGenerateNotes,
                        enabled = !vm.preferencesLoading
                    )
                }
                if (vm.preferencesLoading) {
                    Text("Loading meeting preferences…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Custom vocabulary", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Names, acronyms, product terms and technical vocabulary that help improve transcription accuracy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vm.profileLoading) {
                    CircularProgressIndicator()
                } else {
                    OutlinedTextField(
                        value = vm.customVocabulary,
                        onValueChange = vm::updateCustomVocabulary,
                        label = { Text("Vocabulary and terms") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 5,
                        supportingText = { Text("\${vm.customVocabulary.length} / 2,000 characters") }
                    )
                    Button(
                        onClick = vm::saveCustomVocabulary,
                        enabled = !vm.profileSaving && vm.customVocabulary.length <= 2000,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (vm.profileSaving) CircularProgressIndicator() else Text("Save profile preferences")
                    }
                }
                if (vm.profileNotice.isNotBlank()) {
                    Text(vm.profileNotice, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (vm.profileError.isNotBlank()) {
                    Text(vm.profileError, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = vm::loadCustomVocabulary) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
internal fun PrivacyCentreContent(vm: MeetingViewModel) {
    LaunchedEffect(Unit) {
        if (vm.featureFlags == null) vm.refreshFeatureFlags()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Privacy centre", style = MaterialTheme.typography.headlineSmall)
        Text(
            "How meeting data moves through the system, which safeguards are in place, and which controls are still incomplete.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row {
                    Text("Current processing configuration", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::refreshFeatureFlags, enabled = !vm.featureFlagsLoading) {
                        Text(if (vm.featureFlagsLoading) "Loading…" else "Refresh")
                    }
                }
                vm.featureFlags?.let { flags ->
                    PrivacyFlag("Cloud inference", flags.cloudInference,
                        "Keep disabled until provider, data scope, region, retention and per-workflow consent are approved.")
                    PrivacyFlag("Shared GPU transcription", flags.sharedGpuTranscription,
                        "Local workstation processing; availability also depends on worker heartbeat.")
                    PrivacyFlag("Live transcription", flags.liveTranscription,
                        "Client and server support does not replace device-level acceptance.")
                    PrivacyFlag("Meeting assistant", flags.meetingAssistant,
                        "Responses are grounded in owner-scoped meeting data and configured model availability.")
                } ?: Text("Feature flags have not loaded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Feature flags are configuration indicators, not proof of how a specific meeting was processed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vm.integrationError.isNotBlank()) {
                    Text(vm.integrationError, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        PrivacySection("Data flow", listOf(
            "1. Capture and upload — audio is uploaded to the private meeting-audio bucket using a short-lived signed URL.",
            "2. Transcription — the Local Agent can run Faster-Whisper or whisper.cpp on the configured workstation. It receives jobs through the API and does not hold database credentials.",
            "3. Meeting intelligence — meeting metadata, transcripts, notes, commitments and retrieval indexes are stored in owner-scoped Supabase data stores with row-level security.",
            "4. Actions and notifications — workflow actions require an approval decision and create audit history. Notifications are owner-scoped; Android push depends on configured Firebase credentials."
        ))
        PrivacySection("Implemented safeguards", listOf(
            "Owner isolation and private audio storage: owner-scoped API access, row-level security and signed-URL-only audio access.",
            "Approval and audit trail: workflow actions require approval; execution attempts and rollback events are retained in audit history."
        ))
        PrivacySection("Controls not yet available", listOf(
            "Retention policy is not user-configurable. Some retention jobs and a 365-day Executive Memory policy exist, but independent audio, transcript and embedding retention controls still need an owner-approved policy and acceptance.",
            "Participant consent kit is incomplete. Use the approved participant-consent process for recordings; the in-product consent kit and legal review are not complete.",
            "Account-wide export and deletion are unavailable. Meeting-level deletion exists, but account-wide export-all and delete-all workflows are not implemented.",
            "External provider execution remains constrained. Calendar, email, task and CRM provider OAuth and end-to-end execution are not complete. Do not infer that an integration is active from its presence in the interface."
        ))
    }
}

@Composable
private fun PrivacyFlag(title: String, enabled: Boolean, note: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (enabled) "Enabled" else "Disabled", style = MaterialTheme.typography.labelSmall)
        }
        Text(note, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PrivacySection(title: String, items: List<String>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            items.forEach { item ->
                Text(item, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
