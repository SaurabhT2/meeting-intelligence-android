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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Settings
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeetingWorkspaceScreen(
    session: UserSession,
    onSignOut: () -> Unit,
    onSessionExpired: () -> Unit
) {
    val context = LocalContext.current
    val vm: MeetingViewModel = viewModel(key = session.userId, factory = MeetingViewModel.factory(session.userId))
    val recording by RecordingController.state.collectAsStateWithLifecycle()
    val model by vm.modelState.collectAsStateWithLifecycle()
    val transcription by vm.transcriptionState.collectAsStateWithLifecycle()
    val live by vm.liveState.collectAsStateWithLifecycle()
    val player by vm.playerState.collectAsStateWithLifecycle()

    LaunchedEffect(session.userId) { vm.onScreenEntered() }
    LaunchedEffect(vm.requiresSignIn) {
        if (vm.requiresSignIn) {
            vm.acknowledgeSignInRequired()
            onSessionExpired()
        }
    }

    // The recording clock is derived from a monotonic timestamp, so it is correct after the
    // screen was away or recreated; this state only drives redraws.
    var nowMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(recording.active, recording.paused) {
        while (recording.active && !recording.paused) {
            nowMs = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val elapsedRecordingMs = recording.elapsedAt(nowMs)

    val completedCount = remember(vm.history) { vm.history.count { it.status == "succeeded" } }
    val processingCount = remember(vm.history) { vm.history.count { it.status == "queued" || it.status == "processing" } }
    val attentionCount = remember(vm.history) {
        vm.history.count { it.status == "failed" || it.status == "upload_pending" || it.isLocalOnly }
    }

    // Jobs keep running on the server; follow them while the history is on screen.
    val hasProcessing = processingCount > 0
    LaunchedEffect(vm.tab, hasProcessing) {
        while (vm.tab == WorkspaceTab.HISTORY && hasProcessing) {
            delay(8_000)
            vm.refreshHistory()
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.onAudioPicked(uri)
    }
    val recordingPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Notifications are optional (the foreground service runs without them); the microphone is not.
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (micGranted) vm.startRecording()
        else vm.reportRecordingError("Microphone access is required to record a meeting.")
    }

    fun requestRecording() {
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val needsNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (micGranted && !needsNotifications) {
            vm.startRecording()
        } else {
            val missing = buildList {
                if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
                if (needsNotifications) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            recordingPermissions.launch(missing.toTypedArray())
        }
    }

    val transcriptionStatus = transcription.status.ifBlank { vm.hint }
    var commandMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Canvas,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BrandMarkView()
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text("Meeting intelligence", fontWeight = FontWeight.Bold, color = Ink)
                            Text("YOUR WORKSPACE", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                    }
                },
                actions = {
                    androidx.compose.material3.IconButton(onClick = {
                        vm.tab = WorkspaceTab.INTEGRATIONS
                        vm.refreshIntegrations()
                    }) {
                        androidx.compose.material3.Icon(Icons.Default.Settings, contentDescription = "Integrations and notifications", tint = Ink)
                    }
                    Box {
                        androidx.compose.material3.IconButton(onClick = { commandMenuExpanded = true }) {
                            androidx.compose.material3.Icon(Icons.Default.Menu, contentDescription = "Open command center", tint = Ink)
                        }
                        DropdownMenu(
                            expanded = commandMenuExpanded,
                            onDismissRequest = { commandMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Transcribe") },
                                onClick = { commandMenuExpanded = false; vm.tab = WorkspaceTab.TRANSCRIBE; vm.loadCustomVocabulary() }
                            )
                            DropdownMenuItem(
                                text = { Text("Executive memory") },
                                onClick = { commandMenuExpanded = false; vm.tab = WorkspaceTab.MEMORY; vm.refreshMemory() }
                            )
                            DropdownMenuItem(
                                text = { Text("Location intelligence") },
                                onClick = { commandMenuExpanded = false; vm.tab = WorkspaceTab.LOCATION }
                            )
                            DropdownMenuItem(
                                text = { Text("Profile settings") },
                                onClick = { commandMenuExpanded = false; vm.tab = WorkspaceTab.PROFILE; vm.loadCustomVocabulary() }
                            )
                            DropdownMenuItem(
                                text = { Text("Privacy centre") },
                                onClick = { commandMenuExpanded = false; vm.tab = WorkspaceTab.PRIVACY; vm.refreshFeatureFlags() }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(end = 8.dp).clip(CircleShape)
                            .background(BlueTint).size(34.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            session.email.firstOrNull()?.uppercase() ?: "U",
                            color = Blue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    androidx.compose.material3.IconButton(onClick = onSignOut) {
                        androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = Muted)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Canvas)
            )
        },
        bottomBar = {
            WorkspaceNavigationBar(
                selectedTab = vm.tab,
                onTabSelected = { selected ->
                    when (selected) {
                        WorkspaceTab.OVERVIEW, WorkspaceTab.LOCATION -> vm.tab = selected
                        WorkspaceTab.TRANSCRIBE -> { vm.tab = selected; vm.loadCustomVocabulary() }
                        WorkspaceTab.HISTORY -> {
                            vm.tab = selected
                            vm.refreshHistory()
                        }
                        WorkspaceTab.ACTIONS -> {
                            vm.tab = selected
                            vm.refreshActions()
                        }
                        WorkspaceTab.MEMORY -> {
                            vm.tab = selected
                            vm.refreshMemory()
                        }
                        WorkspaceTab.ASK -> {
                            vm.tab = selected
                            vm.refreshHistory()
                        }
                        WorkspaceTab.AGENTS -> {
                            vm.tab = selected
                            vm.refreshSpecialistAgents()
                        }
                        WorkspaceTab.INTEGRATIONS -> {
                            vm.tab = selected
                            vm.refreshIntegrations()
                        }
                        WorkspaceTab.PROFILE -> {
                            vm.tab = selected
                            vm.loadCustomVocabulary()
                        }
                        WorkspaceTab.PRIVACY -> {
                            vm.tab = selected
                            vm.refreshFeatureFlags()
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            if (vm.errorMessage.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                InfoMessage(vm.errorMessage, Color(0xFFFFEEEE), Color(0xFFB33C46), onDismiss = { vm.dismissError() })
            }
            when (vm.tab) {
                WorkspaceTab.OVERVIEW -> ScrollingTab {
                    OverviewContent(
                        email = session.email,
                        recordingCount = vm.history.size,
                        completedCount = completedCount,
                        processingCount = processingCount,
                        attentionCount = attentionCount,
                        onRecord = { requestRecording() },
                        onUpload = {
                            vm.tab = WorkspaceTab.TRANSCRIBE
                            vm.loadCustomVocabulary()
                            audioPicker.launch(arrayOf("audio/*", "video/mp4"))
                        },
                        onTranscribe = { vm.tab = WorkspaceTab.TRANSCRIBE; vm.loadCustomVocabulary() },
                        onHistory = { vm.tab = WorkspaceTab.HISTORY; vm.refreshHistory() },
                        autoGenerateNotes = vm.autoGenerateNotes,
                        preferencesLoading = vm.preferencesLoading,
                        onAutoGenerateNotesChange = vm::updateAutoGenerateNotes
                    )
                }
                WorkspaceTab.TRANSCRIBE -> ScrollingTab {
                    TranscribeContent(
                        selectedName = vm.selectedName,
                        selectedContentType = vm.selectedContentType,
                        selectedMode = vm.selectedMode,
                        onModeChange = { mode ->
                            vm.selectedMode = mode
                            if (mode == TranscriptionMode.SHARED_GPU) vm.keepLocalOnly = false
                        },
                        keepLocalOnly = vm.keepLocalOnly,
                        onLocalOnlyChange = { enabled ->
                            vm.keepLocalOnly = enabled
                            if (enabled) vm.liveTranscript = false
                        },
                        isRecording = recording.active,
                        isPaused = recording.paused,
                        elapsedRecordingMs = elapsedRecordingMs,
                        recordingError = vm.recordingError,
                        recordingNotes = vm.recordingNotes,
                        recordingNoteDraft = vm.recordingNoteDraft,
                        onRecordingNoteDraftChange = { vm.recordingNoteDraft = it },
                        onAddRecordingNote = vm::addRecordingNote,
                        liveEnabled = vm.liveTranscript,
                        onLiveChange = { vm.liveTranscript = it },
                        liveLines = live.lines,
                        liveStatus = live.status,
                        onRecord = { requestRecording() },
                        onPauseResume = { vm.pauseOrResumeRecording() },
                        onStopRecording = { vm.stopRecording() },
                        onChooseFile = { audioPicker.launch(arrayOf("audio/*", "video/mp4")) },
                        onClearFile = { vm.clearSelectedRecording() },
                        language = vm.language,
                        languageExpanded = vm.languageExpanded,
                        onLanguageExpanded = { vm.languageExpanded = it },
                        onLanguageChange = { vm.language = it },
                        modelStatus = model.status,
                        modelLoading = model.loading,
                        modelProgress = model.progress,
                        modelReady = model.ready,
                        onPrepareModel = { vm.prepareModel() },
                        localTranscribing = transcription.running,
                        transcriptionStatus = transcriptionStatus,
                        transcriptionProgress = transcription.progress,
                        localTranscript = transcription.transcript,
                        cloudBusy = vm.cloudBusy,
                        cloudStatus = vm.cloudStatus,
                        cloudJob = vm.cloudJob,
                        customVocabulary = vm.customVocabulary,
                        onCustomVocabularyChange = vm::updateCustomVocabulary,
                        onLocalTranscribe = { localOnly -> vm.startLocalTranscription(localOnly) },
                        onCloudTranscribe = { model, prompt -> vm.startSharedGpuTranscription(model, prompt) },
                        onCancelLocal = { vm.cancelLocalTranscription() },
                        onCancelCloud = { vm.cancelSharedGpuTranscription() },
                        canTranscribe = vm.selectedUri != null && !recording.active
                    )
                }
                WorkspaceTab.MEMORY -> ExecutiveMemoryContent(
                    briefing = vm.executiveMemoryBriefing,
                    loading = vm.memoryLoading,
                    error = vm.memoryError,
                    onRefresh = vm::refreshMemory,
                    onReviewObservation = vm::reviewMemoryObservation,
                    onUpdateDecision = vm::updateMemoryDecision
                )
                WorkspaceTab.LOCATION -> ScrollingTab {
                    LocationIntelligenceCard(availableMeetings = vm.history)
                }
                WorkspaceTab.ASK -> ScrollingTab {
                    val assistantBackend = WorkspaceServices.from(context).backend
                    AssistantWorkspace(
                        backend = assistantBackend,
                        meetings = vm.history,
                        ask = { AskMeetingsContent(backend = assistantBackend) }
                    )
                }
                WorkspaceTab.AGENTS -> ScrollingTab {
                    SpecialistAgentsContent(vm)
                }
                WorkspaceTab.INTEGRATIONS -> ScrollingTab {
                    IntegrationsContent(vm)
                }
                WorkspaceTab.PROFILE -> ScrollingTab {
                    ProfileSettingsContent(vm)
                }
                WorkspaceTab.PRIVACY -> ScrollingTab {
                    PrivacyCentreContent(vm)
                }
                WorkspaceTab.ACTIONS -> Column(Modifier.weight(1f)) {
                    ActionsTabContent(vm)
                }
                WorkspaceTab.HISTORY -> Column(Modifier.weight(1f)) {
                    HistoryContent(
                    modifier = Modifier.weight(1f),
                    recordings = vm.history,
                    filter = vm.historyFilter,
                    onFilterChange = { vm.historyFilter = it },
                    loading = vm.historyLoading,
                    error = vm.historyError,
                    onRefresh = { vm.refreshHistory() },
                    onOpen = vm::openRecording,
                    currentMeeting = vm.currentMeeting,
                    currentLocalRecord = vm.currentLocalRecord,
                    meetingNotes = vm.meetingNotes,
                    notesBusy = vm.notesBusy,
                    notesStatus = vm.meetingNotesStatus,
                    onLoadNotes = { vm.loadNotes() },
                    onGenerateNotes = { vm.generateNotes() },
                    tools = HistoryTools(
                        query = vm.searchQuery,
                        onQueryChange = vm::updateSearch,
                        searching = vm.searching,
                        deviceText = vm.deviceText,
                        remoteMatchIds = vm.remoteMatchIds,
                        historyFacets = vm.historyFacets,
                        filterCriteria = vm.historyCriteria,
                        onFilterCriteriaChange = vm::updateHistoryCriteria,
                        onClearFilterCriteria = vm::clearHistoryCriteria,
                        filterFolders = vm.historyFolders,
                        filterTags = vm.historyTags,
                        filterSpeakers = vm.historySpeakers,
                        filterMetadataLoading = vm.historyEntitiesLoading,
                        player = player,
                        onTogglePlay = vm::togglePlayback,
                        onSeekMs = vm::seekPlayback,
                        onSpeedChange = vm::setPlaybackSpeed,
                        onSkipSilenceChange = vm::setSkipSilence,
                        onTrimChange = vm::setTrim,
                        onSaveClip = { uri, range -> vm.saveAudioClip(uri, range) },
                        audioClipStatus = vm.audioClipStatus,
                        savedAudioClips = vm.savedAudioClips,
                        shareableAudioClipIds = vm.shareableAudioClipIds,
                        onSaveNamedClip = vm::saveNamedAudioClip,
                        onDeleteNamedClip = vm::deleteNamedAudioClip,
                        onShareNamedClip = vm::shareNamedAudioClip,
                        onPlayFrom = vm::playFrom,
                        meetingMarks = vm.meetingMarks,
                        humanNotes = vm.humanNotes,
                        notesTemplates = vm.notesTemplates,
                        selectedNotesTemplateId = vm.selectedNotesTemplateId,
                        notesTone = vm.notesTone,
                        notesOutputLanguage = vm.notesOutputLanguage,
                        onNotesToneChange = vm::updateNotesTone,
                        onNotesOutputLanguageChange = vm::updateNotesOutputLanguage,
                        onSelectNotesTemplate = vm::selectNotesTemplate,
                        onCreateNotesTemplate = vm::createNotesTemplate,
                        meetingAudioDownloadUrl = vm.meetingAudioDownloadUrl,
                        onPrepareAudioDownload = vm::prepareMeetingAudioDownload,
                        meetingFolders = vm.meetingFolders,
                        availableTags = vm.availableTags,
                        meetingFolderId = vm.meetingFolderId,
                        meetingTags = vm.meetingTags,
                        onFolderChange = vm::assignCurrentFolder,
                        onCreateFolder = vm::createFolder,
                        onCreateTag = vm::createTag,
                        onToggleTag = vm::toggleMeetingTag,
                        onAddBookmark = vm::addCurrentBookmark,
                        onDeleteBookmark = vm::deleteMeetingBookmark,
                        onAddHumanNote = vm::addHumanNote,
                        speakerAliases = vm.speakerAliases,
                        onRenameSpeaker = vm::renameSpeaker,
                        onRenameTitle = vm::renameCurrent,
                        onEditLocalText = vm::editLocalTranscript,
                        onDeleteCurrent = vm::deleteCurrent,
                        onClose = vm::closeDetail,
                        exportDocument = vm::exportDocument,
                        onCancelJob = vm::cancelJob,
                        onRemoveItem = vm::deleteItem,
                        onLeave = vm::pausePlayback
                    )
                    )
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.ScrollingTab(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        content()
        Spacer(Modifier.height(8.dp))
        Footer()
    }
}
