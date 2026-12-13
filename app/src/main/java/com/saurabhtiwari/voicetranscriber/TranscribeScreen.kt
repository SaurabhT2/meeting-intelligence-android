package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun TranscribeContent(
    selectedName: String,
    selectedContentType: String,
    selectedMode: TranscriptionMode,
    onModeChange: (TranscriptionMode) -> Unit,
    keepLocalOnly: Boolean,
    onLocalOnlyChange: (Boolean) -> Unit,
    isRecording: Boolean,
    isPaused: Boolean,
    elapsedRecordingMs: Long,
    recordingError: String,
    recordingNotes: List<PendingRecordingNote>,
    recordingNoteDraft: String,
    onRecordingNoteDraftChange: (String) -> Unit,
    onAddRecordingNote: () -> Unit,
    liveEnabled: Boolean,
    onLiveChange: (Boolean) -> Unit,
    liveLines: List<LiveLine>,
    liveStatus: String,
    onRecord: () -> Unit,
    onPauseResume: () -> Unit,
    onStopRecording: () -> Unit,
    onChooseFile: () -> Unit,
    onClearFile: () -> Unit,
    language: String,
    languageExpanded: Boolean,
    onLanguageExpanded: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    modelStatus: String,
    modelLoading: Boolean,
    modelProgress: Float,
    modelReady: Boolean,
    onPrepareModel: () -> Unit,
    localTranscribing: Boolean,
    transcriptionStatus: String,
    transcriptionProgress: Float,
    localTranscript: String,
    cloudBusy: Boolean,
    cloudStatus: String,
    cloudJob: CloudJob?,
    customVocabulary: String,
    onCustomVocabularyChange: (String) -> Unit,
    onLocalTranscribe: (Boolean) -> Unit,
    onCloudTranscribe: (String, String) -> Unit,
    onCancelLocal: () -> Unit,
    onCancelCloud: () -> Unit,
    canTranscribe: Boolean
) {
    var showCloudConsent by remember { mutableStateOf(false) }
    var selectedCloudModel by remember { mutableStateOf("medium") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.Mic,
                title = "Record a meeting",
                subtitle = "Use the phone microphone to capture a conversation.",
                tag = "01 / RECORD"
            )
            if (isRecording) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFF3F3))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFD94848)))
                            Text(if (isPaused) "Recording paused" else "Recording in progress", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            Text(formatDuration(elapsedRecordingMs.toInt()), color = Ink, fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = recordingNoteDraft,
                            onValueChange = onRecordingNoteDraftChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Quick note during recording") },
                            placeholder = { Text("Decision, question, follow-up…") },
                            minLines = 2,
                            maxLines = 4
                        )
                        Button(
                            onClick = onAddRecordingNote,
                            enabled = recordingNoteDraft.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Add timestamped note") }
                        recordingNotes.forEach { note ->
                            Text(
                                "${formatDuration((note.startSeconds * 1000).toInt())} · ${note.body}",
                                color = Muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onPauseResume, modifier = Modifier.weight(1f)) {
                                androidx.compose.material3.Icon(
                                    if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    null
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(if (isPaused) "Resume" else "Pause")
                            }
                            Button(
                                onClick = onStopRecording,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB33C46))
                            ) {
                                androidx.compose.material3.Icon(Icons.Default.Stop, null)
                                Spacer(Modifier.width(5.dp))
                                Text("Stop")
                            }
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Live transcript (beta)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (keepLocalOnly) "Live streaming is disabled while local-only mode is selected." else "Sends 30-second pieces to your PC while you record. The full transcript still follows.",
                            color = Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(checked = liveEnabled && !keepLocalOnly, onCheckedChange = onLiveChange, enabled = !keepLocalOnly)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRecord, modifier = Modifier.weight(1f)) {
                        androidx.compose.material3.Icon(Icons.Default.Mic, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Record")
                    }
                    OutlinedButton(onClick = onChooseFile, modifier = Modifier.weight(1f)) {
                        androidx.compose.material3.Icon(Icons.Default.FolderOpen, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Choose file")
                    }
                }
            }
            if (liveLines.isNotEmpty() || liveStatus.isNotBlank()) LivePanel(liveLines, liveStatus)
            if (recordingError.isNotBlank()) InfoMessage(recordingError, Color(0xFFFFEEEE), Color(0xFFB33C46))
        }

        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.UploadFile,
                title = "Selected recording",
                subtitle = "Choose an audio file or use the recording you just made.",
                tag = "02 / SOURCE"
            )
            if (selectedName.isBlank()) {
                Text("No recording selected yet.", color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onChooseFile, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Icon(Icons.Default.FolderOpen, null)
                    Spacer(Modifier.width(7.dp))
                    Text("Browse audio files")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(BlueTint),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(Icons.Default.AudioFile, null, tint = Blue)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(selectedName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(selectedContentType, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    androidx.compose.material3.IconButton(onClick = onClearFile) {
                        Text("×", color = Muted, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }

        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.AutoAwesome,
                title = "Transcription",
                subtitle = "Choose explicitly where your audio is processed.",
                tag = "03 / PROCESS"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedMode == TranscriptionMode.LOCAL,
                    onClick = { onModeChange(TranscriptionMode.LOCAL) },
                    label = { Text("Local on device") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = selectedMode == TranscriptionMode.SHARED_GPU,
                    onClick = { onModeChange(TranscriptionMode.SHARED_GPU) },
                    label = { Text("Shared GPU") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                if (selectedMode == TranscriptionMode.LOCAL)
                    "Local mode: original audio is processed on this phone. Choose below whether the transcript is kept here or synced to your workspace."
                else
                    "Shared GPU mode: audio is uploaded to your private workspace and processed by your configured GPU worker.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Language", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Text(languageLabel(language), fontWeight = FontWeight.Medium)
                }
                Box {
                    OutlinedButton(onClick = { onLanguageExpanded(true) }) { Text("Change") }
                    DropdownMenu(expanded = languageExpanded, onDismissRequest = { onLanguageExpanded(false) }) {
                        listOf("auto", "en", "hi", "zh", "ja", "ko").forEach { code ->
                            DropdownMenuItem(
                                text = { Text(languageLabel(code)) },
                                onClick = { onLanguageChange(code); onLanguageExpanded(false) }
                            )
                        }
                    }
                }
            }
            if (selectedMode == TranscriptionMode.SHARED_GPU) {
                var modelMenu by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Shared GPU model", style = MaterialTheme.typography.labelMedium, color = Muted)
                        Text(selectedCloudModel, fontWeight = FontWeight.Medium)
                    }
                    Box {
                        OutlinedButton(onClick = { modelMenu = true }) { Text("Change") }
                        DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                            listOf("small", "medium", "large-v3-turbo", "large-v3").forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model) },
                                    onClick = { selectedCloudModel = model; modelMenu = false }
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = customVocabulary,
                    onValueChange = { onCustomVocabularyChange(it.take(2000)) },
                    label = { Text("Custom vocabulary (optional)") },
                    placeholder = { Text("Names, acronyms, products, technical terms…") },
                    supportingText = { Text("Up to 2,000 characters. Passed as a transcription prompt to the GPU worker.") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
            }
            if (selectedMode == TranscriptionMode.LOCAL) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Keep transcript on this device", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (keepLocalOnly) "Local-only is active: audio and transcript stay on this phone. Live chunk streaming and automatic workspace sync are disabled."
                            else "When off, the transcript can sync to your private workspace after on-device transcription.",
                            color = Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = keepLocalOnly,
                        onCheckedChange = onLocalOnlyChange,
                        enabled = !isRecording && !localTranscribing
                    )
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFF8FAFD)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Offline model", fontWeight = FontWeight.SemiBold)
                    Text(modelStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
                    if (modelLoading) LinearProgressIndicator(progress = { modelProgress }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(
                        onClick = onPrepareModel,
                        enabled = !modelLoading && !modelReady,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (modelLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text(if (modelReady) "Model ready" else if (modelStatus.startsWith("Offline model downloaded")) "Load local model" else "Download local model")
                    }
                }
                Button(
                    onClick = { if (localTranscribing) onCancelLocal() else onLocalTranscribe(keepLocalOnly) },
                    enabled = canTranscribe && (modelReady || localTranscribing),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Text(if (localTranscribing) "Cancel transcription" else "Transcribe on this device")
                }
            } else {
                Button(
                    onClick = { showCloudConsent = true },
                    enabled = canTranscribe && !cloudBusy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    if (cloudBusy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else androidx.compose.material3.Icon(Icons.Default.CloudUpload, null)
                    Spacer(Modifier.width(7.dp))
                    Text(if (cloudBusy) "Uploading and processing…" else "Upload and transcribe")
                }
                Text("Selecting Shared GPU does not upload anything. You will review the data transfer before each upload.", color = Muted, style = MaterialTheme.typography.labelSmall)
                if (cloudBusy) {
                    OutlinedButton(onClick = onCancelCloud, modifier = Modifier.fillMaxWidth()) { Text("Cancel upload") }
                }
            }
            if (localTranscribing) LinearProgressIndicator(progress = { transcriptionProgress }, modifier = Modifier.fillMaxWidth())
            if (transcriptionStatus.isNotBlank()) Text(transcriptionStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
            if (cloudStatus.isNotBlank()) Text(cloudStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
            cloudJob?.let { job ->
                StatusPill(job.status)
                if (!job.errorCode.isNullOrBlank()) Text(job.errorCode, color = Color(0xFFB33C46), style = MaterialTheme.typography.labelSmall)
            }
        }

        if (localTranscript.isNotBlank()) {
            WorkspaceCard {
                PanelHeading(Icons.Default.AudioFile, "Transcript", "Text created with on-device processing.", "LOCAL OUTPUT")
                Text(localTranscript, style = MaterialTheme.typography.bodyMedium, color = Ink)
            }
        }
    }

    if (showCloudConsent) {
        AlertDialog(
            onDismissRequest = { showCloudConsent = false },
            title = { Text("Upload audio to Shared GPU?") },
            text = {
                Text(
                    "To continue, the selected audio recording will be uploaded to your private Meeting Intelligence workspace " +
                        "and processed by your configured GPU worker. This sends the original audio off this phone; it is not local-only processing. " +
                        "Your transcript and meeting metadata will also be stored in your workspace. Choose Upload only if you agree to this transfer."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCloudConsent = false
                    onCloudTranscribe(selectedCloudModel, customVocabulary)
                }) { Text("Upload audio") }
            },
            dismissButton = {
                TextButton(onClick = { showCloudConsent = false }) { Text("Keep on device") }
            }
        )
    }
}

private fun languageLabel(code: String): String = when (code) {
    "auto" -> "Auto detect"
    "en" -> "English"
    "hi" -> "Hindi"
    "zh" -> "Chinese"
    "ja" -> "Japanese"
    "ko" -> "Korean"
    else -> code
}
