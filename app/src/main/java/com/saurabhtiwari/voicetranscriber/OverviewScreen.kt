package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun OverviewContent(
    email: String,
    recordingCount: Int,
    completedCount: Int,
    processingCount: Int,
    attentionCount: Int,
    onRecord: () -> Unit,
    onUpload: () -> Unit,
    onTranscribe: () -> Unit,
    onHistory: () -> Unit,
    autoGenerateNotes: Boolean,
    preferencesLoading: Boolean,
    onAutoGenerateNotesChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Good to see you.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                "Record a meeting or bring an existing audio file into your private workspace.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Text(email, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Recordings", recordingCount.toString(), Icons.Default.AudioFile, Modifier.weight(1f))
            StatCard("Transcripts", completedCount.toString(), Icons.Default.CheckCircle, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Processing", processingCount.toString(), Icons.Default.AccessTime, Modifier.weight(1f))
            StatCard("Needs attention", attentionCount.toString(), Icons.Default.Refresh, Modifier.weight(1f))
        }
        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.Mic,
                title = "Record a meeting",
                subtitle = "Capture audio directly on this device.",
                tag = "01 / RECORD"
            )
            Text(
                "Your recording is saved on this phone. Choose local transcription or explicitly send it to your shared GPU worker.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Button(
                onClick = onRecord,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(9.dp)
            ) {
                androidx.compose.material3.Icon(Icons.Default.Mic, null)
                Spacer(Modifier.width(8.dp))
                Text("Start recording")
            }
        }
        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.CloudUpload,
                title = "Transcribe a recording",
                subtitle = "Upload a file or choose where transcription runs.",
                tag = "02 / AUDIO"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onUpload, modifier = Modifier.weight(1f)) {
                    androidx.compose.material3.Icon(Icons.Default.FolderOpen, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Choose audio")
                }
                Button(onClick = onTranscribe, modifier = Modifier.weight(1f)) {
                    Text("Transcription options")
                }
            }
        }
        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.AutoAwesome,
                title = "Automatic meeting summaries",
                subtitle = "Choose whether summaries are generated after transcription.",
                tag = "OPTIONAL AUTOMATION"
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Generate a summary automatically", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Opt in to send transcript text to your configured notes inference endpoint for a General meeting summary after the transcript is saved. Endpoint location and retention are controlled by your workspace configuration.",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = autoGenerateNotes,
                    onCheckedChange = onAutoGenerateNotesChange,
                    enabled = !preferencesLoading
                )
            }
        }
        WorkspaceCard {
            PanelHeading(
                icon = Icons.Default.History,
                title = "My recordings",
                subtitle = "See uploads, processing status and transcripts across devices.",
                tag = "03 / REVIEW"
            )
            OutlinedButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
                androidx.compose.material3.Icon(Icons.Default.LibraryMusic, null)
                Spacer(Modifier.width(7.dp))
                Text("Open recording history")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            androidx.compose.material3.Icon(Icons.Default.Lock, null, tint = Green, modifier = Modifier.size(15.dp))
            Text("Private by design · Local audio stays on your device until you choose upload.", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
internal fun LivePanel(lines: List<LiveLine>, status: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BlueTint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("LIVE TRANSCRIPT", color = Blue, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            if (status.isNotBlank()) Text(status, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        if (lines.isEmpty()) {
            Text(
                "Text appears here about half a minute behind the conversation.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    SpeakerTranscripts.formatTimestamp(line.startSeconds),
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(line.text, color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
    }
}
