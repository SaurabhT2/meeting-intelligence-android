package com.saurabhtiwari.voicetranscriber

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun RecordingRow(
    item: RecordingItem,
    onClick: () -> Unit,
    snippet: String? = null,
    onCancel: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null
) {
    WorkspaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(BlueTint),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(Icons.Default.AudioFile, null, tint = Blue)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    sourceLabel(item) + " · " + formatDate(item.createdAt),
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall
                )
                if (snippet != null) {
                    Text(snippet, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (item.isLocalOnly) {
                    Text("On this device · waiting to sync", color = Amber, style = MaterialTheme.typography.labelSmall)
                }
                if (!item.progress.terminal && !item.isLocalOnly) {
                    Text(
                        item.progress.stage.replaceFirstChar { it.uppercase() } +
                            (item.progress.percent?.let { " · $it%" } ?: "") +
                            " · Updated " + item.progress.heartbeatAt,
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (!item.errorCode.isNullOrBlank()) {
                    Text(item.errorCode, color = Color(0xFFB33C46), style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                StatusPill(if (item.isLocalOnly) "local" else item.status)
                if (item.status == "succeeded" || item.isLocalOnly) {
                    OutlinedButton(onClick = onClick) {
                        Text("Open")
                    }
                }
                if (onCancel != null) OutlinedButton(onClick = onCancel) { Text("Cancel") }
                if (onRemove != null) OutlinedButton(onClick = onRemove) { Text("Remove") }
            }
        }
    }
}

@Composable
internal fun FollowUpDraftDialog(
    meetingTitle: String,
    notes: JSONObject,
    onDismiss: () -> Unit
) {
    var tone by remember { mutableStateOf("Professional") }
    var subject by remember(meetingTitle) { mutableStateOf("Follow-up: $meetingTitle") }
    var body by remember(notes) { mutableStateOf(buildFollowUpBody(meetingTitle, notes, tone)) }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review follow-up draft") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tone", color = Muted, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Professional", "Warm", "Concise").forEach { option ->
                        FilterChip(
                            selected = tone == option,
                            onClick = {
                                tone = option
                                body = buildFollowUpBody(meetingTitle, notes, option)
                            },
                            label = { Text(option) }
                        )
                    }
                }
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message") },
                    minLines = 8
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    context.startActivity(Intent.createChooser(share, "Share follow-up draft"))
                }
            ) { Text("Share draft") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun buildFollowUpBody(meetingTitle: String, notes: JSONObject, tone: String): String {
    val summary = notes.optString("executive_summary").trim()
    val actions = mutableListOf<String>()
    val decisions = mutableListOf<String>()
    val sections = notes.optJSONArray("sections")
    if (sections != null) {
        for (index in 0 until sections.length()) {
            val section = sections.optJSONObject(index) ?: continue
            val key = section.optString("key").lowercase()
            val heading = section.optString("heading").lowercase()
            val items = section.optJSONArray("items") ?: continue
            val target = when {
                key.contains("action") || key.contains("next") || key.contains("follow") ||
                    heading.contains("action") || heading.contains("next") || heading.contains("follow") -> actions
                key.contains("decision") || heading.contains("decision") -> decisions
                else -> null
            } ?: continue
            for (itemIndex in 0 until items.length()) {
                val item = items.optJSONObject(itemIndex) ?: continue
                val text = item.optString("text").trim()
                if (text.isNotEmpty()) {
                    val owner = item.optString("owner").takeIf { it.isNotBlank() }
                    val due = item.optString("due_date").takeIf { it.isNotBlank() }
                    target += buildString {
                        append(text)
                        owner?.let { append(" — Owner: ").append(it) }
                        due?.let { append(" — Due: ").append(it) }
                    }
                }
            }
        }
    }
    if (actions.isEmpty()) {
        val items = notes.optJSONArray("action_items")
        if (items != null) {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val text = item.optString("text").trim()
                if (text.isNotEmpty()) {
                    val owner = item.optString("owner").takeIf { it.isNotBlank() }
                    val due = item.optString("due_date").takeIf { it.isNotBlank() }
                    actions += buildString {
                        append(text)
                        owner?.let { append(" — Owner: ").append(it) }
                        due?.let { append(" — Due: ").append(it) }
                    }
                }
            }
        }
    }
    val greeting = when (tone) {
        "Warm" -> "Hi everyone,\n\nThanks for the thoughtful discussion."
        "Concise" -> "Hello,\n\nQuick recap from our meeting."
        else -> "Hello,\n\nThank you for the discussion."
    }
    return buildString {
        append(greeting)
        append("\n\nMeeting: ").append(meetingTitle)
        if (summary.isNotEmpty()) {
            append("\n\nSummary\n").append(summary)
        }
        if (decisions.isNotEmpty()) {
            append("\n\nDecisions\n")
            decisions.forEach { append("• ").append(it).append('\n') }
        }
        if (actions.isNotEmpty()) {
            append("\nActions and follow-ups\n")
            actions.forEach { append("• ").append(it).append('\n') }
        }
        append("\nPlease reply if anything needs correction or clarification.")
        append("\n\nRegards")
    }
}

@Composable
internal fun NotesOverviewContent(notes: JSONObject, onSeek: ((Double) -> Unit)?) {
    val summary = notes.optString("executive_summary")
    if (summary.isNotBlank()) {
        Text("Meeting summary", fontWeight = FontWeight.SemiBold)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    NotesGroup("Key discussion points", notes.optJSONArray("key_points"), onSeek, limit = Int.MAX_VALUE)
    NotesGroup("Decisions", notes.optJSONArray("decisions"), onSeek, limit = Int.MAX_VALUE)
    val participants = notes.optJSONArray("participants")
    if (participants != null && participants.length() > 0) {
        Text("Participants", fontWeight = FontWeight.SemiBold)
        Text((0 until participants.length()).map { participants.optString(it) }
            .filter { it.isNotBlank() }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
internal fun NotesActionsContent(notes: JSONObject, onSeek: ((Double) -> Unit)?) {
    NotesGroup("Confirmed commitments", notes.optJSONArray("action_items"), onSeek, limit = Int.MAX_VALUE)
    NotesGroup("Suggested follow-ups — review before assigning", notes.optJSONArray("suggested_actions"), onSeek, limit = Int.MAX_VALUE)
}

@Composable
internal fun NotesContent(notes: JSONObject, onSeek: ((Double) -> Unit)?) {
    val summary = notes.optString("executive_summary")
    if (summary.isNotBlank()) {
        Text("Executive summary", fontWeight = FontWeight.SemiBold)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = Muted)
    }

    // Render the canonical fields and the optional analytical dimensions together.
    // Custom template sections supplement these fields; they must not hide them.
    val groups = listOf(
        "Key points" to notes.optJSONArray("key_points"),
        "Decisions" to notes.optJSONArray("decisions"),
        "Action items" to notes.optJSONArray("action_items"),
        "Open questions" to notes.optJSONArray("open_questions"),
        "Themes" to notes.optJSONArray("themes"),
        "Risks and blockers" to notes.optJSONArray("risks"),
        "Opportunities" to notes.optJSONArray("opportunities"),
        "Stakeholder positions" to notes.optJSONArray("stakeholder_positions"),
        "Explicit sentiment" to notes.optJSONArray("sentiment_observations"),
        "Recommendations" to notes.optJSONArray("recommendations"),
        "Suggested follow-ups" to notes.optJSONArray("suggested_actions")
    )
    groups.forEach { (title, values) -> NotesGroup(title, values, onSeek, limit = Int.MAX_VALUE) }

    val templateSections = notes.optJSONArray("sections")
    if (templateSections != null) {
        for (index in 0 until templateSections.length()) {
            val section = templateSections.optJSONObject(index) ?: continue
            val heading = section.optString("heading").ifBlank { section.optString("key") }
            NotesGroup(heading, section.optJSONArray("items"), onSeek, limit = Int.MAX_VALUE)
        }
    }
    val participants = notes.optJSONArray("participants")
    if (participants != null && participants.length() > 0) {
        Text("Participants", fontWeight = FontWeight.SemiBold)
        Text((0 until participants.length()).map { participants.optString(it) }
            .filter { it.isNotBlank() }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
private fun NotesGroup(
    title: String,
    values: org.json.JSONArray?,
    onSeek: ((Double) -> Unit)?,
    limit: Int
) {
    if (values == null || values.length() == 0) return
    Text(title, fontWeight = FontWeight.SemiBold)
    for (index in 0 until minOf(values.length(), limit)) {
        val item = NoteItems.at(values, index) ?: continue
        val text = NoteItems.text(item)
        if (text.isNotBlank()) {
            val start = NoteItems.startSeconds(item)
            val stamp = if (start == null) "" else "[" + SpeakerTranscripts.formatTimestamp(start) + "] "
            Text(
                "• " + stamp + text,
                color = Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = if (onSeek != null && start != null) Modifier.clickable { onSeek(start) } else Modifier
            )
        }
    }
}

@Composable
internal fun StatusPill(status: String) {
    val (label, color, background) = when (status) {
        "succeeded", "local" -> Triple(if (status == "local") "On device" else "Completed", Green, GreenTint)
        "processing", "queued" -> Triple(if (status == "queued") "Queued" else "Processing", Blue, BlueTint)
        "upload_pending", "local_saved" -> Triple(if (status == "local_saved") "Sync pending" else "Upload incomplete", Amber, AmberTint)
        "failed", "cancelled" -> Triple(status.replaceFirstChar { it.uppercase() }, Color(0xFFB33C46), Color(0xFFFFEEEE))
        else -> Triple(status.replace('_', ' ').replaceFirstChar { it.uppercase() }, Muted, Color(0xFFF2F4F7))
    }
    Surface(shape = RoundedCornerShape(50), color = background) {
        Text(label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

private fun sourceLabel(item: RecordingItem): String = when {
    item.isLocalOnly -> "Android · Local"
    item.source == "web_upload" || item.source == "web" -> "Web"
    item.source == "android_upload" || item.source == "android" -> "Android"
    item.source == "android_offline" -> "Android · Local"
    else -> "External device"
}

private fun formatDate(value: String): String = try {
    val parsed = Instant.parse(value)
    java.text.SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(java.util.Date.from(parsed))
} catch (_: Exception) {
    value.take(16).replace('T', ' ')
}
