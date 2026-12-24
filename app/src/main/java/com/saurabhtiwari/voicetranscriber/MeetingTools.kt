package com.saurabhtiwari.voicetranscriber

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun MeetingOrganization(
    folders: List<WorkspaceFolder>,
    tags: List<WorkspaceTag>,
    selectedFolderId: String?,
    selectedTags: List<WorkspaceTag>,
    onFolderChange: (String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateTag: (String) -> Unit,
    onToggleTag: (WorkspaceTag) -> Unit
) {
    var folderMenu by remember { mutableStateOf(false) }
    var addingFolder by remember { mutableStateOf(false) }
    var addingTag by remember { mutableStateOf(false) }
    val selectedFolder = folders.firstOrNull { it.id == selectedFolderId }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Folder", color = Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { folderMenu = true }) {
                Text(selectedFolder?.name ?: "Unfiled")
            }
            TextButton(onClick = { addingFolder = true }) { Text("New folder") }
            DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                DropdownMenuItem(
                    text = { Text("Unfiled") },
                    onClick = { onFolderChange(null); folderMenu = false }
                )
                folders.forEach { folder ->
                    DropdownMenuItem(
                        text = { Text(folder.name) },
                        onClick = { onFolderChange(folder.id); folderMenu = false }
                    )
                }
            }
        }
        Text("Tags", color = Muted, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { tag ->
                FilterChip(
                    selected = selectedTags.any { it.id == tag.id },
                    onClick = { onToggleTag(tag) },
                    label = { Text(tag.name) }
                )
            }
            TextButton(onClick = { addingTag = true }) { Text("+ Tag") }
        }
    }
    if (addingFolder) {
        TextInputDialog(
            title = "Create folder",
            label = "Folder name",
            initial = "",
            confirmLabel = "Create",
            singleLine = true,
            allowBlank = false,
            maxLength = 120,
            onConfirm = { onCreateFolder(it); addingFolder = false },
            onDismiss = { addingFolder = false }
        )
    }
    if (addingTag) {
        TextInputDialog(
            title = "Create tag",
            label = "Tag name",
            initial = "",
            confirmLabel = "Create",
            singleLine = true,
            allowBlank = false,
            maxLength = 60,
            onConfirm = { onCreateTag(it); addingTag = false },
            onDismiss = { addingTag = false }
        )
    }
}

@Composable
internal fun MeetingAnnotations(
    marks: List<WorkspaceMeetingMark>,
    notes: List<WorkspaceHumanNote>,
    onAddBookmark: () -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onAddHumanNote: (String) -> Unit,
    onPlayFrom: (Double) -> Unit,
    showBookmarks: Boolean = true,
    showNotes: Boolean = true,
    canAddBookmark: Boolean = true
) {
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showBookmarks || showNotes) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showBookmarks) TextButton(onClick = onAddBookmark, enabled = canAddBookmark) { Text("Bookmark this moment") }
                if (showNotes) TextButton(onClick = { showNoteDialog = true }) { Text("Add note") }
            }
        }
        if (showBookmarks) marks.forEach { mark ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onPlayFrom(mark.startSeconds) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("${clock((mark.startSeconds * 1000).toInt())} · ${mark.label ?: "Bookmark"}")
                }
                IconButton(onClick = { onDeleteBookmark(mark.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete bookmark", tint = Muted)
                }
            }
        }
        if (showNotes) notes.forEach { note ->
            val start = note.startSeconds
            Text(
                "${start?.let { clock((it * 1000).toInt()) }?.plus(" · ") ?: ""}${note.body}",
                color = Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = if (start == null) Modifier else Modifier.clickable { onPlayFrom(start) }
            )
        }
    }
    if (showNoteDialog && showNotes) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Add a meeting note") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Your note") },
                    minLines = 3
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddHumanNote(noteText)
                        noteText = ""
                        showNoteDialog = false
                    },
                    enabled = noteText.isNotBlank()
                ) { Text("Save note") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Everything the History screen needs for the Phase 2 features, bundled so `HistoryContent` keeps one
 * extra parameter instead of twenty. Built from [MeetingViewModel] in one place.
 */
internal class HistoryTools(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val searching: Boolean,
    val deviceText: Map<String, String>,
    val remoteMatchIds: Set<String>,
    val historyFacets: Map<String, MeetingFacets>,
    val filterCriteria: HistoryCriteria,
    val onFilterCriteriaChange: (HistoryCriteria) -> Unit,
    val onClearFilterCriteria: () -> Unit,
    val filterFolders: List<WorkspaceFolder>,
    val filterTags: List<WorkspaceTag>,
    val filterSpeakers: Set<String>,
    val filterMetadataLoading: Boolean,
    val player: PlayerState,
    val onTogglePlay: () -> Unit,
    val onSeekMs: (Int) -> Unit,
    val onSpeedChange: (Float) -> Unit,
    val onPlayFrom: (Double) -> Unit,
    val meetingMarks: List<WorkspaceMeetingMark>,
    val humanNotes: List<WorkspaceHumanNote>,
    val notesTemplates: List<WorkspaceNotesTemplate>,
    val selectedNotesTemplateId: String,
    val notesTone: String,
    val notesOutputLanguage: String,
    val onNotesToneChange: (String) -> Unit,
    val onNotesOutputLanguageChange: (String) -> Unit,
    val onSelectNotesTemplate: (String) -> Unit,
    val onCreateNotesTemplate: (String, String, List<String>) -> Unit,
    val meetingAudioDownloadUrl: String?,
    val onPrepareAudioDownload: () -> Unit,
    val meetingFolders: List<WorkspaceFolder>,
    val availableTags: List<WorkspaceTag>,
    val meetingFolderId: String?,
    val meetingTags: List<WorkspaceTag>,
    val onFolderChange: (String?) -> Unit,
    val onCreateFolder: (String) -> Unit,
    val onCreateTag: (String) -> Unit,
    val onToggleTag: (WorkspaceTag) -> Unit,
    val onAddBookmark: () -> Unit,
    val onDeleteBookmark: (String) -> Unit,
    val onAddHumanNote: (String) -> Unit,
    val speakerAliases: Map<String, String>,
    val onRenameSpeaker: (speakerId: String, name: String) -> Unit,
    val onRenameTitle: (String) -> Unit,
    val onEditLocalText: (String) -> Unit,
    val onDeleteCurrent: () -> Unit,
    val onClose: () -> Unit,
    val exportDocument: () -> ExportDocument?,
    val onCancelJob: (RecordingItem) -> Unit,
    val onRemoveItem: (RecordingItem) -> Unit,
    val onLeave: () -> Unit,
    val onSkipSilenceChange: (Boolean) -> Unit = {},
    val onTrimChange: (TrimSpec?) -> Unit = {},
    val onSaveClip: (Uri, TimeRangeMs?) -> Unit = { _, _ -> },
    val audioClipStatus: String = "",
    val savedAudioClips: List<AudioClip> = emptyList(),
    val shareableAudioClipIds: Set<String> = emptySet(),
    val onSaveNamedClip: (String) -> Unit = {},
    val onDeleteNamedClip: (String) -> Unit = {},
    val onShareNamedClip: (String) -> Unit = {},
    val photoAttachments: List<PhotoAttachment> = emptyList(),
    val photoAttachmentBusy: Boolean = false,
    val photoAttachmentStatus: String = "",
    val onUploadPhoto: (Uri) -> Unit = {},
    val onDeletePhoto: (String) -> Unit = {}
)

private val DangerRed = Color(0xFFB33C46)

/** The database limits meeting titles to 500 characters. */
private const val MAX_TITLE_CHARS = 500

// ---- history filters ---------------------------------------------------------------------------

@Composable
internal fun HistoryFilterControls(
    criteria: HistoryCriteria,
    onChange: (HistoryCriteria) -> Unit,
    onClear: () -> Unit,
    folders: List<WorkspaceFolder>,
    tags: List<WorkspaceTag>,
    speakers: Set<String>,
    metadataLoading: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    val dateFormatter = remember { java.time.format.DateTimeFormatter.ISO_LOCAL_DATE }
    val fromText = criteria.from?.format(dateFormatter).orEmpty()
    val toText = criteria.to?.format(dateFormatter).orEmpty()
    var fromDraft by remember(criteria.from) { mutableStateOf(fromText) }
    var toDraft by remember(criteria.to) { mutableStateOf(toText) }
    val activeCount = listOf(
        criteria.from != null || criteria.to != null,
        criteria.speaker.isNotBlank(),
        criteria.participant.isNotBlank(),
        criteria.customer.isNotBlank(),
        criteria.project.isNotBlank(),
        criteria.topic.isNotBlank(),
        criteria.tag.isNotBlank(),
        criteria.folderId != null,
        criteria.onlyWithMeeting
    ).count { it }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Refine recordings", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (metadataLoading) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.weight(1f))
            if (activeCount > 0) Text("$activeCount active", color = Blue, style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide" else "Show filters") }
            if (activeCount > 0) TextButton(onClick = onClear) { Text("Clear") }
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Date range (local time)", color = Muted, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromDraft,
                        onValueChange = { next ->
                            fromDraft = next.take(10)
                            val parsed = runCatching { fromDraft.takeIf(String::isNotBlank)?.let(LocalDate::parse) }.getOrNull()
                            val end = runCatching { toDraft.takeIf(String::isNotBlank)?.let(LocalDate::parse) }.getOrNull()
                            val fromValid = fromDraft.isBlank() || parsed != null
                            val toValid = toDraft.isBlank() || end != null
                            if (fromValid && toValid && (parsed == null || end == null || !parsed.isAfter(end))) {
                                onChange(criteria.copy(from = parsed))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("From · YYYY-MM-DD") }
                    )
                    OutlinedTextField(
                        value = toDraft,
                        onValueChange = { next ->
                            toDraft = next.take(10)
                            val start = runCatching { fromDraft.takeIf(String::isNotBlank)?.let(LocalDate::parse) }.getOrNull()
                            val parsed = runCatching { toDraft.takeIf(String::isNotBlank)?.let(LocalDate::parse) }.getOrNull()
                            val fromValid = fromDraft.isBlank() || start != null
                            val toValid = toDraft.isBlank() || parsed != null
                            if (fromValid && toValid && (parsed == null || start == null || !start.isAfter(parsed))) {
                                onChange(criteria.copy(to = parsed))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("To · YYYY-MM-DD") }
                    )
                }
                if (criteria.from != null && criteria.to != null && criteria.from.isAfter(criteria.to)) {
                    Text("Start date must be on or before end date.", color = Amber, style = MaterialTheme.typography.labelSmall)
                }
                if (speakers.isNotEmpty()) {
                    var speakerMenu by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { speakerMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(criteria.speaker.ifBlank { "Any speaker" })
                        }
                        DropdownMenu(expanded = speakerMenu, onDismissRequest = { speakerMenu = false }) {
                            DropdownMenuItem(text = { Text("Any speaker") }, onClick = { onChange(criteria.copy(speaker = "")); speakerMenu = false })
                            speakers.sorted().forEach { name ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { onChange(criteria.copy(speaker = name)); speakerMenu = false })
                            }
                        }
                    }
                } else {
                    Text("Speaker filters appear when synced transcript metadata is available.", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedTextField(
                    value = criteria.participant,
                    onValueChange = { onChange(criteria.copy(participant = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Participant") },
                    placeholder = { Text("Owner-confirmed participant name") }
                )
                OutlinedTextField(
                    value = criteria.customer,
                    onValueChange = { onChange(criteria.copy(customer = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Customer") },
                    placeholder = { Text("Owner-confirmed customer") }
                )
                OutlinedTextField(
                    value = criteria.project,
                    onValueChange = { onChange(criteria.copy(project = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Project") },
                    placeholder = { Text("Owner-confirmed project") }
                )
                OutlinedTextField(
                    value = criteria.topic,
                    onValueChange = { onChange(criteria.copy(topic = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Topic") },
                    placeholder = { Text("Owner-confirmed topic") }
                )
                var folderMenu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { folderMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(folders.firstOrNull { it.id == criteria.folderId }?.name ?: "Any folder")
                    }
                    DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                        DropdownMenuItem(text = { Text("Any folder") }, onClick = { onChange(criteria.copy(folderId = null)); folderMenu = false })
                        folders.forEach { folder ->
                            DropdownMenuItem(text = { Text(folder.name) }, onClick = { onChange(criteria.copy(folderId = folder.id)); folderMenu = false })
                        }
                    }
                }
                var tagMenu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { tagMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(criteria.tag.ifBlank { "Any tag" })
                    }
                    DropdownMenu(expanded = tagMenu, onDismissRequest = { tagMenu = false }) {
                        DropdownMenuItem(text = { Text("Any tag") }, onClick = { onChange(criteria.copy(tag = "")); tagMenu = false })
                        tags.forEach { tag ->
                            DropdownMenuItem(text = { Text(tag.name) }, onClick = { onChange(criteria.copy(tag = tag.name)); tagMenu = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = criteria.onlyWithMeeting,
                        onCheckedChange = { onChange(criteria.copy(onlyWithMeeting = it)) }
                    )
                    Text("Synced meetings only")
                }
            }
        }
    }
}

@Composable
internal fun HistorySearchField(query: String, searching: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Search titles and transcripts") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (searching) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                }
            }
        }
    )
}

// ---- playback ----------------------------------------------------------------------------------

/** Play/pause and a seek bar for the open recording's audio; nothing is drawn when there is no audio. */
/** Player with waveform, skip-silence, non-destructive trim and clip saving (P2-04/05/06/08). */
@Composable
internal fun PlayerBar(
    state: PlayerState,
    onToggle: () -> Unit,
    onSeekMs: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSkipSilenceChange: (Boolean) -> Unit = {},
    onTrimChange: (TrimSpec?) -> Unit = {},
    onSaveClip: ((Uri, TimeRangeMs?) -> Unit)? = null,
    clipStatus: String = "",
    savedClips: List<AudioClip> = emptyList(),
    shareableClipIds: Set<String> = emptySet(),
    onSaveNamedClip: (String) -> Unit = {},
    onDeleteNamedClip: (String) -> Unit = {},
    onShareNamedClip: (String) -> Unit = {}
) {
    if (state.error.isNotEmpty() || !state.loaded) {
        PlayerTransportRow(state, onToggle, onSeekMs, onSpeedChange)
        return
    }
    var showNamedClipDialog by remember { mutableStateOf(false) }
    var namedClipTitle by remember { mutableStateOf("") }
    var pendingClipRange by remember { mutableStateOf<TimeRangeMs?>(null) }
    val clipSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if (uri != null) onSaveClip?.invoke(uri, pendingClipRange)
        pendingClipRange = null
    }
    Column {
        if (state.waveform.isNotEmpty()) PlayerWaveform(state, onSeekMs)
        PlayerTransportRow(state, onToggle, onSeekMs, onSpeedChange)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.hasSilence) {
                FilterChip(
                    selected = state.skipSilence,
                    onClick = { onSkipSilenceChange(!state.skipSilence) },
                    label = { Text("Skip silence") }
                )
            }
            TextButton(onClick = {
                val end = state.trim?.endMs ?: state.durationMs
                if (end > state.positionMs) onTrimChange(TrimSpec(state.positionMs, end))
            }) { Text("Trim start") }
            TextButton(onClick = {
                val start = state.trim?.startMs ?: 0
                if (state.positionMs > start) onTrimChange(TrimSpec(start, state.positionMs))
            }) { Text("Trim end") }
        }
        if (state.trim != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Playing " + clock(state.trim.startMs) + " – " + clock(state.trim.endMs) + " (original audio is unchanged)",
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onTrimChange(null) }) { Text("Reset") }
                if (onSaveClip != null) {
                    TextButton(onClick = { pendingClipRange = null; clipSaver.launch("clip.wav") }) { Text("Save clip") }
                }
                TextButton(onClick = { namedClipTitle = ""; showNamedClipDialog = true }) { Text("Name highlight") }
            }
        }
        if (savedClips.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Saved highlights", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                savedClips.forEach { clip ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${clip.label} · ${clock(clip.startMs)}–${clock(clip.endMs)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        if (onSaveClip != null) {
                            TextButton(onClick = {
                                pendingClipRange = TimeRangeMs(clip.startMs, clip.endMs)
                                clipSaver.launch(clip.label.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".wav")
                            }) { Text("Export") }
                            if (clip.id in shareableClipIds) {
                                TextButton(onClick = { onShareNamedClip(clip.id) }) { Text("Share link") }
                            }
                        }
                        TextButton(onClick = { onDeleteNamedClip(clip.id) }) { Text("Remove") }
                    }
                }
            }
        }
        if (showNamedClipDialog) {
            AlertDialog(
                onDismissRequest = { showNamedClipDialog = false },
                title = { Text("Name this highlight") },
                text = {
                    OutlinedTextField(
                        value = namedClipTitle,
                        onValueChange = { namedClipTitle = it.take(160) },
                        label = { Text("Highlight name") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(enabled = namedClipTitle.isNotBlank(), onClick = {
                        onSaveNamedClip(namedClipTitle)
                        showNamedClipDialog = false
                    }) { Text("Save highlight") }
                },
                dismissButton = { TextButton(onClick = { showNamedClipDialog = false }) { Text("Cancel") } }
            )
        }
        if (clipStatus.isNotEmpty()) {
            Text(clipStatus, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Bars from the audio itself; the played part is highlighted, the trimmed-out part dimmed; tap to seek. */
@Composable
private fun PlayerWaveform(state: PlayerState, onSeekMs: (Int) -> Unit) {
    val duration = state.durationMs.coerceAtLeast(1)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .pointerInput(duration) {
                detectTapGestures { offset ->
                    onSeekMs((offset.x / size.width.coerceAtLeast(1) * duration).toInt())
                }
            }
    ) {
        val bars = state.waveform
        val slot = size.width / bars.size
        val stroke = (slot * 0.6f).coerceAtLeast(1f)
        val progress = state.positionMs.toFloat() / duration
        bars.forEachIndexed { index, peak ->
            val fraction = (index + 0.5f) / bars.size
            val ms = (fraction * duration).toInt()
            val outside = state.trim?.let { ms < it.startMs || ms >= it.endMs } ?: false
            val color = when {
                outside -> Muted.copy(alpha = 0.25f)
                fraction <= progress -> Blue
                else -> Muted
            }
            val x = slot * (index + 0.5f)
            val half = (size.height * 0.5f * peak).coerceAtLeast(1f)
            drawLine(color, Offset(x, size.height / 2 - half), Offset(x, size.height / 2 + half), strokeWidth = stroke)
        }
    }
}

@Composable
private fun PlayerTransportRow(
    state: PlayerState,
    onToggle: () -> Unit,
    onSeekMs: (Int) -> Unit,
    onSpeedChange: (Float) -> Unit
) {
    if (state.error.isNotEmpty()) {
        Text(state.error, color = Amber, style = MaterialTheme.typography.labelSmall)
        return
    }
    if (!state.loaded) return
    var dragging by remember { mutableStateOf<Float?>(null) }
    val position = dragging?.toInt() ?: state.positionMs
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggle) {
            Icon(
                if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (state.playing) "Pause audio" else "Play audio",
                tint = Blue
            )
        }
        Slider(
            value = (dragging ?: state.positionMs.toFloat()).coerceIn(0f, state.durationMs.coerceAtLeast(1).toFloat()),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeekMs(it.toInt()) }
                dragging = null
            },
            valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
            modifier = Modifier.weight(1f)
        )
        Text(
            clock(position) + " / " + clock(state.durationMs),
            color = Muted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 6.dp)
        )
        var speedMenu by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { speedMenu = true }) {
                Text(
                    if (state.speed == state.speed.toInt().toFloat()) "${state.speed.toInt()}x"
                    else "${state.speed}x"
                )
            }
            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                    DropdownMenuItem(
                        text = { Text("${speed}x") },
                        onClick = {
                            onSpeedChange(speed)
                            speedMenu = false
                        }
                    )
                }
            }
        }
    }
}

private fun clock(milliseconds: Int): String = SpeakerTranscripts.formatTimestamp(milliseconds / 1000.0)

// ---- transcript --------------------------------------------------------------------------------

/**
 * Timestamped transcript. Lines are tappable when [canSeek] (the audio is on this phone); the line
 * being played is highlighted. With speaker labels, a speaker summary is shown and each speaker can be renamed.
 */
@Composable
internal fun TimedTranscript(
    transcript: DisplayTranscript,
    activeIndex: Int,
    canSeek: Boolean,
    onPlayFrom: (Double) -> Unit,
    onSpeakerClick: (SpeakerStat) -> Unit,
    query: String = "",
    matchesOnly: Boolean = false
) {
    val filtering = matchesOnly && query.isNotBlank()
    val hasWordDetails = remember(transcript) { transcript.turns.any { it.words.isNotEmpty() } }
    var showWordDetails by remember(transcript) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        transcript.speakersUnavailableNotice?.let {
            Text(it, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        if (hasWordDetails) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("WORD-LEVEL DETAIL", color = Muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text("Word timestamps and optional ASR confidence", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { showWordDetails = !showWordDetails }) {
                    Text(if (showWordDetails) "Hide" else "Show")
                }
            }
        }
        if (transcript.hasSpeakers) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("SPEAKERS", color = Muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                transcript.speakers.forEach { speaker ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSpeakerClick(speaker) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(speakerColor(speaker.colorIndex)))
                        Text(speaker.label, color = Ink, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("${(speaker.share * 100).toInt()}%", color = Muted, style = MaterialTheme.typography.labelSmall)
                        Icon(Icons.Default.Edit, contentDescription = "Rename ${speaker.label}", tint = Muted, modifier = Modifier.size(14.dp))
                    }
                    LinearProgressIndicator(
                        progress = { speaker.share.toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = speakerColor(speaker.colorIndex),
                        trackColor = Border
                    )
                }
            }
        }
        transcript.turns.forEachIndexed { index, turn ->
            if (filtering && !TranscriptFind.contains(turn.text, query)) return@forEachIndexed
            val rowModifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (index == activeIndex) BlueTint else Color.Transparent)
                .let { if (canSeek) it.clickable { onPlayFrom(turn.startSeconds) } else it }
                .padding(horizontal = 6.dp, vertical = 4.dp)
            Column(rowModifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (transcript.hasSpeakers) {
                        Text(
                            turn.label ?: "Unlabeled",
                            color = speakerColor(turn.colorIndex),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        SpeakerTranscripts.formatTimestamp(turn.startSeconds),
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                HighlightedText(turn.text, query, Ink, MaterialTheme.typography.bodyMedium)
                if (showWordDetails && turn.words.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        turn.words.forEach { word ->
                            Row(
                                modifier = Modifier.fillMaxWidth().let { row ->
                                    if (canSeek) row.clickable { onPlayFrom(word.startSeconds) } else row
                                },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    SpeakerTranscripts.formatWordTimestamp(word.startSeconds) + "–" +
                                        SpeakerTranscripts.formatWordTimestamp(word.endSeconds),
                                    color = Muted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    word.word,
                                    color = Ink,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                word.probability?.let { probability ->
                                    Text(
                                        "ASR " + (probability * 100).toInt() + "%",
                                        color = Muted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [text] with every match of [query] highlighted; plain text when the query is blank. */
@Composable
internal fun HighlightedText(text: String, query: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val annotated = remember(text, query) { highlight(text, query) }
    Text(annotated, color = color, style = style, modifier = modifier)
}

private fun highlight(text: String, query: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (range in TranscriptFind.ranges(text, query)) {
        append(text.substring(cursor, range.first))
        withStyle(SpanStyle(background = AmberTint, color = Ink, fontWeight = FontWeight.SemiBold)) {
            append(text.substring(range.first, range.last + 1))
        }
        cursor = range.last + 1
    }
    append(text.substring(cursor))
}

/** Find box with a match count and a switch between highlighting matches and showing only them. */
@Composable
internal fun FindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    matchesOnly: Boolean,
    onToggleMatchesOnly: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Find in this transcript") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear find")
                    }
                }
            }
        )
        if (query.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    when (matchCount) {
                        0 -> "No matches"
                        1 -> "1 match"
                        else -> "$matchCount matches"
                    },
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall
                )
                if (matchCount > 0) {
                    TextButton(onClick = onToggleMatchesOnly) {
                        Text(if (matchesOnly) "Show full transcript" else "Show only matches")
                    }
                }
            }
        }
    }
}

/** A transcript without timestamps (an on-device transcript): find, highlight and filter by sentence. */
@Composable
internal fun PlainTranscriptView(text: String, resetKey: Any) {
    var query by remember(resetKey) { mutableStateOf("") }
    var matchesOnly by remember(resetKey) { mutableStateOf(false) }
    val matchCount = remember(text, query) { TranscriptFind.ranges(text, query).size }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FindBar(query, { query = it }, matchCount, matchesOnly) { matchesOnly = !matchesOnly }
        val shown = if (matchesOnly && query.isNotBlank()) {
            TranscriptFind.matchingSentences(text, query).joinToString("\n\n")
        } else {
            text
        }
        HighlightedText(shown, query, Ink, MaterialTheme.typography.bodyMedium)
    }
}

/** The open meeting's transcript: timestamped (tap to play), speaker names editable, current line highlighted. */
@Composable
internal fun MeetingTranscriptView(meeting: MeetingDetail, tools: HistoryTools) {
    val display = remember(meeting.meetingId, meeting.segments, meeting.speakers, tools.speakerAliases) {
        DisplayTranscripts.build(meeting.segments, meeting.speakers, tools.speakerAliases)
    }
    if (display.isEmpty) {
        PlainTranscriptView(meeting.transcript.ifBlank { "Transcript unavailable." }, meeting.meetingId)
        return
    }
    var query by remember(meeting.meetingId) { mutableStateOf("") }
    var matchesOnly by remember(meeting.meetingId) { mutableStateOf(false) }
    val matchCount = remember(display, query) { TranscriptFind.count(display.turns, query) }
    FindBar(query, { query = it }, matchCount, matchesOnly) { matchesOnly = !matchesOnly }
    val speakerStarts = remember(display) {
        val firstTurns = LinkedHashMap<String, TranscriptTurn>()
        display.turns.forEach { turn ->
            val id = turn.speakerId ?: return@forEach
            if (!firstTurns.containsKey(id)) firstTurns[id] = turn
        }
        firstTurns.values.map { (it.label ?: it.speakerId.orEmpty()) to it.startSeconds }
    }
    if (speakerStarts.isNotEmpty()) {
        Text("Jump to speaker", color = Muted, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            speakerStarts.forEach { (label, startSeconds) ->
                TextButton(onClick = { tools.onPlayFrom(startSeconds) }) {
                    Text(label)
                }
            }
        }
    }
    val starts = remember(display) { display.turns.map { it.startSeconds } }
    val player = tools.player
    val active = if (player.loaded && (player.playing || player.positionMs > 0)) Playback.activeIndex(starts, player.positionMs) else -1
    var renaming by remember { mutableStateOf<SpeakerStat?>(null) }
    TimedTranscript(
        transcript = display,
        activeIndex = active,
        canSeek = player.loaded,
        onPlayFrom = tools.onPlayFrom,
        onSpeakerClick = { renaming = it },
        query = query,
        matchesOnly = matchesOnly
    )
    renaming?.let { speaker ->
        TextInputDialog(
            title = "Rename speaker", label = "Name (leave empty to reset)", initial = speaker.label,
            confirmLabel = "Save", singleLine = true, allowBlank = true,
            onConfirm = { tools.onRenameSpeaker(speaker.speakerId, it); renaming = null },
            onDismiss = { renaming = null }
        )
    }
}

// ---- dialogs -----------------------------------------------------------------------------------

@Composable
internal fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    singleLine: Boolean,
    allowBlank: Boolean,
    maxLength: Int = Int.MAX_VALUE,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(maxLength) },
                label = { Text(label) },
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 12,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = allowBlank || text.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = DangerRed)) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ---- actions on the open recording -------------------------------------------------------------

private enum class ToolDialog { RENAME, EDIT_TEXT, DELETE }

/**
 * Share, copy, save, rename, edit and delete for the open recording, with the dialogs they need.
 * Sharing always sends plain text (JSON included) so every app offers itself as a target; copying and saving
 * use Markdown or JSON. Very long transcripts are not pushed through the share sheet (the system limits how
 * much data an intent can carry); they can be saved instead.
 */
@Composable
internal fun MeetingActionBar(
    title: String,
    tools: HistoryTools,
    editableText: String?,
    isLocalOnly: Boolean
) {
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<ToolDialog?>(null) }
    var pendingSave by remember { mutableStateOf<String?>(null) }
    var pendingPdf by remember { mutableStateOf<ExportDocument?>(null) }
    val saveSaved: (Uri?) -> Unit = { uri ->
        val text = pendingSave
        pendingSave = null
        if (uri != null && text != null) writeExport(context, uri, text)
    }
    val pdfSaved: (Uri?) -> Unit = { uri ->
        val document = pendingPdf
        pendingPdf = null
        if (uri != null && document != null) {
            try {
                TranscriptPdfExport.write(context, uri, document)
                toast(context, "PDF saved")
            } catch (_: Exception) {
                toast(context, "Could not create the PDF.")
            }
        }
    }
    val markdownSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown"), saveSaved)
    val jsonSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), saveSaved)
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), pdfSaved)
    var menuOpen by remember { mutableStateOf(false) }

    // Closes the menu, then runs [block] with the open recording's export document (nothing if it vanished).
    fun export(block: (ExportDocument) -> Unit) {
        menuOpen = false
        tools.exportDocument()?.let(block)
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            ActionIcon(Icons.Default.Share, "Share or export") { menuOpen = true }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Share as text") },
                    onClick = { export { shareText(context, it.title, TranscriptExport.plainText(it)) } }
                )
                DropdownMenuItem(
                    text = { Text("Copy as Markdown") },
                    onClick = { export { copyText(context, it.title, TranscriptExport.markdown(it)) } }
                )
                DropdownMenuItem(
                    text = { Text("Save Markdown file") },
                    onClick = {
                        export {
                            pendingSave = TranscriptExport.markdown(it)
                            markdownSaver.launch(TranscriptExport.fileName(it.title, "md"))
                        }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Share as JSON") },
                    onClick = { export { shareText(context, it.title + " (JSON)", TranscriptExport.json(it)) } }
                )
                DropdownMenuItem(
                    text = { Text("Save JSON file") },
                    onClick = {
                        export {
                            pendingSave = TranscriptExport.json(it)
                            jsonSaver.launch(TranscriptExport.fileName(it.title, "json"))
                        }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Save PDF file") },
                    onClick = {
                        export {
                            pendingPdf = it
                            pdfSaver.launch(TranscriptExport.fileName(it.title, "pdf"))
                        }
                    }
                )
            }
        }
        ActionIcon(Icons.Default.Edit, "Rename") { dialog = ToolDialog.RENAME }
        if (editableText != null) ActionIcon(Icons.Default.EditNote, "Edit transcript text") { dialog = ToolDialog.EDIT_TEXT }
        ActionIcon(Icons.Default.Delete, "Delete", tint = DangerRed) { dialog = ToolDialog.DELETE }
        Box(Modifier.weight(1f))
        ActionIcon(Icons.Default.Close, "Close", onClick = tools.onClose)
    }

    when (dialog) {
        ToolDialog.RENAME -> TextInputDialog(
            title = "Rename recording", label = "Title", initial = title, confirmLabel = "Rename",
            singleLine = true, allowBlank = false, maxLength = MAX_TITLE_CHARS,
            onConfirm = { tools.onRenameTitle(it); dialog = null },
            onDismiss = { dialog = null }
        )
        ToolDialog.EDIT_TEXT -> TextInputDialog(
            title = "Edit transcript", label = "Transcript", initial = editableText.orEmpty(), confirmLabel = "Save",
            singleLine = false, allowBlank = false,
            onConfirm = { tools.onEditLocalText(it); dialog = null },
            onDismiss = { dialog = null }
        )
        ToolDialog.DELETE -> ConfirmDialog(
            title = "Delete this recording?",
            message = if (isLocalOnly) {
                "The transcript on this phone and its audio will be deleted. This cannot be undone."
            } else {
                "The transcript and notes in your workspace will be deleted, along with any audio saved on this phone. " +
                    "This cannot be undone."
            },
            confirmLabel = "Delete",
            onConfirm = { tools.onDeleteCurrent(); dialog = null },
            onDismiss = { dialog = null }
        )
        null -> Unit
    }
}

@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Muted,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = description, tint = tint)
    }
}

// ---- export plumbing ---------------------------------------------------------------------------

private const val SHARE_TEXT_LIMIT = 150_000
private const val CLIPBOARD_TEXT_LIMIT = 400_000

private fun shareText(context: Context, subject: String, text: String) {
    if (text.length > SHARE_TEXT_LIMIT) {
        toast(context, "Too long to share as text. Use one of the Save file options instead.")
        return
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share transcript"))
    } catch (_: Exception) {
        toast(context, "No app available to share with.")
    }
}

private fun copyText(context: Context, label: String, text: String) {
    if (text.length > CLIPBOARD_TEXT_LIMIT) {
        toast(context, "Too long to copy. Use one of the Save file options instead.")
        return
    }
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        toast(context, "Copied as Markdown")
    } catch (_: Exception) {
        toast(context, "Could not copy this transcript.")
    }
}

private fun writeExport(context: Context, uri: Uri, text: String) {
    try {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: throw java.io.IOException("No output stream")
        toast(context, "Saved")
    } catch (_: Exception) {
        toast(context, "Could not save the file.")
    }
}

private fun toast(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
