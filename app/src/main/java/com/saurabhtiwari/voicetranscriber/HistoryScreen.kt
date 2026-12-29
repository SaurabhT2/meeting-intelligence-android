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
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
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

private const val HISTORY_DETAIL_INDEX = 4 // header, stats, search, filters, then the opened transcript

private val CANCELLABLE_STATUSES = setOf("queued", "processing", "upload_pending")
private val REMOVABLE_STATUSES = setOf("failed", "cancelled")

/**
 * Lazily composed list: only the rows on screen are built, so hundreds of recordings stay smooth.
 * An opened transcript sits above the list and is scrolled into view.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryContent(
    modifier: Modifier,
    recordings: List<RecordingItem>,
    filter: HistoryFilter,
    onFilterChange: (HistoryFilter) -> Unit,
    loading: Boolean,
    error: String,
    onRefresh: () -> Unit,
    onOpen: (RecordingItem) -> Unit,
    currentMeeting: MeetingDetail?,
    currentLocalRecord: LocalMeetingRecord?,
    meetingNotes: JSONObject?,
    notesBusy: Boolean,
    notesStatus: String,
    onLoadNotes: () -> Unit,
    onGenerateNotes: () -> Unit,
    tools: HistoryTools
) {
    val completed = recordings.count { it.status == "succeeded" }
    val processing = recordings.count { it.status == "queued" || it.status == "processing" }
    val attention = recordings.count { it.status == "failed" || it.status == "upload_pending" || it.isLocalOnly }
    val searched = remember(recordings, tools.query, tools.deviceText, tools.remoteMatchIds) {
        HistorySearch.filter(recordings, tools.query, tools.deviceText, tools.remoteMatchIds)
    }
    val statusFiltered = remember(searched, filter) {
        searched.filter { entry ->
            when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.PROCESSING -> entry.status == "queued" || entry.status == "processing"
                HistoryFilter.COMPLETED -> entry.status == "succeeded"
                HistoryFilter.ATTENTION -> entry.status == "failed" || entry.status == "upload_pending" || entry.isLocalOnly
            }
        }
    }
    val filtered = remember(statusFiltered, tools.filterCriteria, tools.historyFacets) {
        HistoryFilters.apply(statusFiltered, tools.filterCriteria, tools.historyFacets)
    }
    var pendingRemove by remember { mutableStateOf<RecordingItem?>(null) }
    var showFollowUpDraft by remember { mutableStateOf(false) }
    var selectedMeetingDetailTab by remember(currentMeeting?.meetingId) { mutableStateOf(0) }
    var pendingNoteSeekSeconds by remember(currentMeeting?.meetingId) { mutableStateOf<Double?>(null) }
    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) tools.onUploadPhoto(uri)
    }
    LaunchedEffect(tools.player.loaded, pendingNoteSeekSeconds) {
        val pending = pendingNoteSeekSeconds
        if (tools.player.loaded && pending != null) {
            tools.onPlayFrom(pending)
            pendingNoteSeekSeconds = null
        }
    }

    var showNotesConsent by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { tools.onLeave() } } // leaving the tab stops playback
    if (showNotesConsent) {
        ConfirmDialog(
            title = "Send transcript text for notes processing?",
            message = "Generating or regenerating notes sends this meeting's transcript text and selected template to your configured notes inference endpoint. Endpoint location and retention depend on your workspace configuration. This is separate from consent to upload original audio.",
            confirmLabel = "Generate notes",
            onConfirm = {
                showNotesConsent = false
                onGenerateNotes()
            },
            onDismiss = { showNotesConsent = false }
        )
    }
    pendingRemove?.let { entry ->
        ConfirmDialog(
            title = "Remove this job?",
            message = "\"" + entry.title + "\" will be removed from My recordings. The recording itself stays on this phone.",
            confirmLabel = "Remove",
            onConfirm = { tools.onRemoveItem(entry); pendingRemove = null },
            onDismiss = { pendingRemove = null }
        )
    }
    val listState = rememberLazyListState()
    LaunchedEffect(currentMeeting?.meetingId, currentLocalRecord?.eventId) {
        if (currentMeeting != null || currentLocalRecord != null) listState.animateScrollToItem(HISTORY_DETAIL_INDEX)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("My recordings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Your uploads and locally transcribed meetings.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onRefresh, enabled = !loading) {
                    androidx.compose.material3.Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Refresh")
                }
            }
        }
        item(key = "stats") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("All", recordings.size.toString(), Icons.Default.LibraryMusic, Modifier.weight(1f))
                    StatCard("Ready", completed.toString(), Icons.Default.CheckCircle, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("Processing", processing.toString(), Icons.Default.AccessTime, Modifier.weight(1f))
                    StatCard("Attention", attention.toString(), Icons.Default.Refresh, Modifier.weight(1f))
                }
            }
        }
        item(key = "search") { HistorySearchField(tools.query, tools.searching, tools.onQueryChange) }
        item(key = "filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HistoryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { onFilterChange(option) },
                        label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
        }
        item(key = "advanced-filters") {
            HistoryFilterControls(
                criteria = tools.filterCriteria,
                onChange = tools.onFilterCriteriaChange,
                onClear = tools.onClearFilterCriteria,
                folders = tools.filterFolders,
                tags = tools.filterTags,
                speakers = tools.filterSpeakers,
                metadataLoading = tools.filterMetadataLoading
            )
        }
        if (currentMeeting != null) {
            item(key = "meeting") {
                WorkspaceCard {
                    PanelHeading(Icons.Default.AudioFile, currentMeeting.title, "Transcript and meeting intelligence.", "MEETING DETAIL")
                    ScrollableTabRow(selectedTabIndex = selectedMeetingDetailTab, edgePadding = 0.dp) {
                        listOf("Overview", "Insights", "Actions", "Transcript", "Audio").forEachIndexed { index, label ->
                            Tab(
                                selected = selectedMeetingDetailTab == index,
                                onClick = { selectedMeetingDetailTab = index },
                                text = { Text(label) }
                            )
                        }
                    }
                    when (selectedMeetingDetailTab) {
                        0 -> {
                    meetingNotes?.let { notes ->
                        NotesOverviewContent(notes) { seconds ->
                            if (tools.player.loaded) {
                                tools.onPlayFrom(seconds)
                            } else {
                                pendingNoteSeekSeconds = seconds
                                tools.onPrepareAudioDownload()
                            }
                        }
                    }
                    MeetingActionBar(
                        currentMeeting.title,
                        tools,
                        editableText = currentMeeting.transcript,
                        isLocalOnly = false
                    )
                    MeetingAnnotations(
                        marks = emptyList(),
                        notes = tools.humanNotes,
                        onAddBookmark = {},
                        onDeleteBookmark = {},
                        onAddHumanNote = tools.onAddHumanNote,
                        onPlayFrom = { seconds ->
                            if (tools.player.loaded) tools.onPlayFrom(seconds) else {
                                pendingNoteSeekSeconds = seconds
                                tools.onPrepareAudioDownload()
                            }
                        },
                        showBookmarks = false,
                        showNotes = true
                    )
                    MeetingOrganization(
                        folders = tools.meetingFolders,
                        tags = tools.availableTags,
                        selectedFolderId = tools.meetingFolderId,
                        selectedTags = tools.meetingTags,
                        onFolderChange = tools.onFolderChange,
                        onCreateFolder = tools.onCreateFolder,
                        onCreateTag = tools.onCreateTag,
                        onToggleTag = tools.onToggleTag
                    )
                        }
                        1 -> {
                    val templateSuggestion = remember(
                        currentMeeting.meetingId,
                        currentMeeting.title,
                        currentMeeting.transcript,
                        tools.notesTemplates
                    ) {
                        NotesTemplateRecommender.recommend(
                            currentMeeting.title,
                            currentMeeting.transcript,
                            tools.notesTemplates
                        )
                    }
                    if (templateSuggestion != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Suggested template", color = Muted, style = MaterialTheme.typography.labelSmall)
                                Text(
                                    templateSuggestion.templateName,
                                    color = Ink,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(templateSuggestion.reason, color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            if (templateSuggestion.templateId != tools.selectedNotesTemplateId) {
                                TextButton(
                                    onClick = { tools.onSelectNotesTemplate(templateSuggestion.templateId) },
                                    enabled = !notesBusy
                                ) { Text("Use suggestion") }
                            } else {
                                Text("Selected", color = Green, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    var templateMenu by remember { mutableStateOf(false) }
                    var outputLanguageMenu by remember { mutableStateOf(false) }
                    var showNewTemplate by remember { mutableStateOf(false) }
                    var newTemplateName by remember { mutableStateOf("") }
                    var newTemplatePrompt by remember { mutableStateOf("") }
                    var newTemplateSections by remember { mutableStateOf("Key points, Decisions, Action items, Risks") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Summary template", color = Muted, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { templateMenu = true }, enabled = !notesBusy) {
                            Text(tools.notesTemplates.firstOrNull { it.id == tools.selectedNotesTemplateId }?.name ?: "General meeting")
                        }
                        TextButton(onClick = { showNewTemplate = true }, enabled = !notesBusy) { Text("Create") }
                        DropdownMenu(expanded = templateMenu, onDismissRequest = { templateMenu = false }) {
                            tools.notesTemplates.forEach { template ->
                                DropdownMenuItem(
                                    text = { Text(template.name) },
                                    onClick = {
                                        tools.onSelectNotesTemplate(template.id)
                                        templateMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Tone", color = Muted, style = MaterialTheme.typography.labelSmall)
                        listOf("professional", "concise", "warm", "executive").forEach { tone ->
                            FilterChip(
                                selected = tools.notesTone == tone,
                                onClick = { tools.onNotesToneChange(tone) },
                                enabled = !notesBusy,
                                label = { Text(tone.replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Output language", color = Muted, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        Box {
                            TextButton(
                                onClick = { outputLanguageMenu = true },
                                enabled = !notesBusy
                            ) { Text(notesOutputLanguageLabel(tools.notesOutputLanguage)) }
                            DropdownMenu(
                                expanded = outputLanguageMenu,
                                onDismissRequest = { outputLanguageMenu = false }
                            ) {
                                listOf("auto", "en", "hi", "zh", "ja", "ko").forEach { code ->
                                    DropdownMenuItem(
                                        text = { Text(notesOutputLanguageLabel(code)) },
                                        onClick = {
                                            tools.onNotesOutputLanguageChange(code)
                                            outputLanguageMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    if (showNewTemplate) {
                        AlertDialog(
                            onDismissRequest = { showNewTemplate = false },
                            title = { Text("Create summary template") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = newTemplateName,
                                        onValueChange = { newTemplateName = it },
                                        label = { Text("Template name") },
                                        singleLine = true
                                    )
                                    OutlinedTextField(
                                        value = newTemplatePrompt,
                                        onValueChange = { newTemplatePrompt = it },
                                        label = { Text("Instructions for the AI") },
                                        minLines = 3
                                    )
                                    OutlinedTextField(
                                        value = newTemplateSections,
                                        onValueChange = { newTemplateSections = it },
                                        label = { Text("Sections (comma separated)") },
                                        minLines = 2
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        val sections = newTemplateSections.split(",")
                                            .map { it.trim() }
                                            .filter { it.isNotBlank() }
                                        tools.onCreateNotesTemplate(
                                            newTemplateName.trim(),
                                            newTemplatePrompt.trim(),
                                            sections
                                        )
                                        newTemplateName = ""
                                        newTemplatePrompt = ""
                                        showNewTemplate = false
                                    },
                                    enabled = newTemplateName.isNotBlank() &&
                                        newTemplatePrompt.isNotBlank() &&
                                        newTemplateSections.isNotBlank()
                                ) { Text("Create template") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showNewTemplate = false }) { Text("Cancel") }
                            }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onLoadNotes, enabled = !notesBusy, modifier = Modifier.weight(1f)) {
                            Text("Load notes")
                        }
                        Button(onClick = { showNotesConsent = true }, enabled = !notesBusy, modifier = Modifier.weight(1f)) {
                            if (notesBusy) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            else Text(if (meetingNotes != null) "Regenerate notes" else "Generate notes")
                        }
                    }
                    if (notesStatus.isNotBlank()) {
                        Text(notesStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
                        if (notesBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Blue)
                    }
                    meetingNotes?.let { notes ->
                        NotesContent(notes) { seconds ->
                            if (tools.player.loaded) {
                                tools.onPlayFrom(seconds)
                            } else {
                                // Fetch the owner-scoped signed audio URL first, then seek once
                                // the playback engine reports that the source is loaded.
                                pendingNoteSeekSeconds = seconds
                                tools.onPrepareAudioDownload()
                            }
                        }
                        OutlinedButton(
                            onClick = { showFollowUpDraft = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Draft follow-up email or message")
                        }
                    }
                    if (showFollowUpDraft && currentMeeting != null && meetingNotes != null) {
                        FollowUpDraftDialog(
                            meetingTitle = currentMeeting.title,
                            notes = meetingNotes,
                            onDismiss = { showFollowUpDraft = false }
                        )
                    }
                        }
                        2 -> {
                    meetingNotes?.let { notes ->
                        NotesActionsContent(notes) { seconds ->
                            if (tools.player.loaded) {
                                tools.onPlayFrom(seconds)
                            } else {
                                pendingNoteSeekSeconds = seconds
                                tools.onPrepareAudioDownload()
                            }
                        }
                    }
                        }
                        3 -> {
                    MeetingTranscriptView(currentMeeting, tools)
                    TranscriptTranslationPanel(currentMeeting)
                    Text(
                        listOfNotNull(currentMeeting.source, currentMeeting.language, currentMeeting.model).joinToString(" · "),
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                        }
                        4 -> {
                    PlayerBar(
                        tools.player,
                        tools.onTogglePlay,
                        tools.onSeekMs,
                        tools.onSpeedChange,
                        tools.onSkipSilenceChange,
                        tools.onTrimChange,
                        tools.onSaveClip,
                        tools.audioClipStatus,
                        tools.savedAudioClips,
                        tools.shareableAudioClipIds,
                        tools.onSaveNamedClip,
                        tools.onDeleteNamedClip,
                        tools.onShareNamedClip
                    )
                    tools.player.quality?.let { report ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Recording quality · " + report.grade.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.titleSmall
                            )
                            report.feedback.forEach { note ->
                                Text(note, color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (currentMeeting != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Photos attached to this meeting", style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(
                            onClick = { photoPickerLauncher.launch("image/*") },
                            enabled = !tools.photoAttachmentBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (tools.photoAttachmentBusy) "Uploading photo…" else "Attach photo")
                        }
                        if (tools.photoAttachmentStatus.isNotBlank()) {
                            Text(tools.photoAttachmentStatus, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (tools.photoAttachments.isEmpty()) {
                            Text("No photos attached yet.", color = Muted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            val context = LocalContext.current
                            tools.photoAttachments.forEach { photo ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(photo.filename, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    photo.downloadUrl?.let { url ->
                                        TextButton(onClick = {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }) { Text("Open") }
                                    }
                                    TextButton(
                                        onClick = { tools.onDeletePhoto(photo.id) },
                                        enabled = !tools.photoAttachmentBusy
                                    ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                    }
                    MeetingAnnotations(
                        marks = tools.meetingMarks,
                        notes = emptyList(),
                        onAddBookmark = tools.onAddBookmark,
                        onDeleteBookmark = tools.onDeleteBookmark,
                        onAddHumanNote = {},
                        onPlayFrom = { seconds ->
                            if (tools.player.loaded) tools.onPlayFrom(seconds) else {
                                pendingNoteSeekSeconds = seconds
                                tools.onPrepareAudioDownload()
                            }
                        },
                        showBookmarks = true,
                        showNotes = false,
                        canAddBookmark = tools.player.loaded
                    )
                    if (currentMeeting != null) {
                        OutlinedButton(
                            onClick = tools.onPrepareAudioDownload,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load secure audio for playback")
                        }
                        tools.meetingAudioDownloadUrl?.let { downloadUrl ->
                            val context = LocalContext.current
                            TextButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open secure audio outside the app (expires in 15 minutes)")
                            }
                        }
                    }
                        }
                    }
                }
            }
        } else if (currentLocalRecord != null) {
            item(key = "local") {
                WorkspaceCard {
                    PanelHeading(Icons.Default.Lock, currentLocalRecord.title, "Saved privately on this device.", "LOCAL TRANSCRIPT")
                    MeetingActionBar(
                        currentLocalRecord.title, tools,
                        editableText = currentLocalRecord.transcript.takeIf { currentLocalRecord.meetingId == null },
                        isLocalOnly = true
                    )
                    PlayerBar(
                        tools.player,
                        tools.onTogglePlay,
                        tools.onSeekMs,
                        tools.onSpeedChange,
                        tools.onSkipSilenceChange,
                        tools.onTrimChange,
                        tools.onSaveClip,
                        tools.audioClipStatus,
                        tools.savedAudioClips,
                        tools.shareableAudioClipIds,
                        tools.onSaveNamedClip,
                        tools.onDeleteNamedClip,
                        tools.onShareNamedClip
                    )
                    PlainTranscriptView(currentLocalRecord.transcript, currentLocalRecord.eventId)
                    InfoMessage("This transcript has not synced to your online workspace yet. It will retry when connectivity is available.", AmberTint, Amber)
                }
            }
        }
        if (error.isNotBlank()) {
            item(key = "error") { InfoMessage(error, AmberTint, Amber) }
        }
        if (loading && recordings.isEmpty()) {
            item(key = "loading") {
                Row(Modifier.fillMaxWidth().padding(22.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = Blue)
                }
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty") {
                WorkspaceCard {
                    androidx.compose.material3.Icon(Icons.Default.AudioFile, null, tint = Muted, modifier = Modifier.size(25.dp))
                    Text(
                        when {
                            recordings.isEmpty() -> "No recordings yet"
                            tools.query.isNotBlank() -> "No matches"
                            else -> "No recordings in this view"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (recordings.isEmpty()) "Record or upload audio from the Transcribe tab. It will appear here with its status and transcript."
                        else if (tools.query.isNotBlank()) "Nothing matches \"" + tools.query.trim() + "\". Transcript search covers this device and, when you are online, your workspace."
                        else "Choose another filter to view your recordings.",
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val snippet = remember(entry, tools.query, tools.deviceText) {
                    HistorySearch.snippet(entry, tools.query, tools.deviceText)
                }
                RecordingRow(
                    item = entry,
                    onClick = { onOpen(entry) },
                    snippet = snippet,
                    onCancel = if (entry.status in CANCELLABLE_STATUSES) { { tools.onCancelJob(entry) } } else null,
                    onRemove = if (entry.status in REMOVABLE_STATUSES) { { pendingRemove = entry } } else null
                )
            }
        }
        item(key = "footer") { HistoryFooter() }
    }
}


@Composable
private fun HistoryFooter() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("MEETING INTELLIGENCE WORKSPACE", color = Muted, style = MaterialTheme.typography.labelSmall)
        Text("Private by design", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}


private fun notesOutputLanguageLabel(code: String): String = when (code) {
    "auto" -> "Same as transcript"
    "en" -> "English"
    "hi" -> "Hindi"
    "zh" -> "Chinese"
    "ja" -> "Japanese"
    "ko" -> "Korean"
    else -> code
}
