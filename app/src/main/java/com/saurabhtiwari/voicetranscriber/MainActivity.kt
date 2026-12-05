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

private val Canvas = Color(0xFFF7F9FC)
internal val Ink = Color(0xFF18212F)
internal val Muted = Color(0xFF7B8798)
internal val Border = Color(0xFFE8EDF3)
internal val Blue = Color(0xFF3269E8)
internal val BlueTint = Color(0xFFEDF2FF)
private val Violet = Color(0xFF7458D8)
private val VioletTint = Color(0xFFF2EFFF)
internal val Green = Color(0xFF16845D)
internal val GreenTint = Color(0xFFEAF7F1)
internal val Amber = Color(0xFFAD761D)
internal val AmberTint = Color(0xFFFFF7E8)

private val WorkspaceColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    secondary = Violet,
    onSecondary = Color.White,
    background = Canvas,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF3F6FA),
    onSurfaceVariant = Muted,
    outline = Border,
    error = Color(0xFFB33C46)
)

class MainActivity : ComponentActivity() {
    private val auth: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WorkspaceTheme {
                val signedIn = auth.session
                when {
                    auth.restoring -> LoadingScreen("Opening your workspace…")
                    signedIn == null -> SignInScreenView(
                        busy = auth.busy,
                        message = auth.message,
                        error = auth.error,
                        onSendLink = auth::sendMagicLink
                    )
                    else -> MeetingWorkspaceScreen(
                        session = signedIn,
                        onSignOut = auth::signOut,
                        onSessionExpired = auth::onSessionExpired
                    )
                }
            }
        }
        // Only a fresh launch may consume a sign-in link. A recreated activity still carries the
        // original intent and must not replay a one-time code.
        val handled = savedInstanceState == null && handleAuthLink(intent)
        if (!handled) auth.restore()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthLink(intent)
    }

    private fun handleAuthLink(source: Intent?): Boolean {
        val link = source?.data ?: return false
        if (link.scheme != "meetingworkspace" || link.host != "auth") return false
        setIntent(Intent(source).setData(null)) // consume so it can never be replayed
        auth.completeSignIn(link)
        return true
    }
}

@Composable
private fun WorkspaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WorkspaceColors, content = content)
}

@Composable
private fun LoadingScreen(message: String) {
    Box(
        modifier = Modifier.fillMaxSize().background(Canvas),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = Blue)
            Text(message, color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}


@Composable


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeetingWorkspaceScreen(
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
                        WorkspaceTab.OVERVIEW, WorkspaceTab.TRANSCRIBE, WorkspaceTab.LOCATION -> vm.tab = selected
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
                            audioPicker.launch(arrayOf("audio/*", "video/mp4"))
                        },
                        onTranscribe = { vm.tab = WorkspaceTab.TRANSCRIBE },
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
                        onModeChange = { vm.selectedMode = it },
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
                        onLocalTranscribe = { vm.startLocalTranscription() },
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

/** Scrollable tab body that fills the remaining height; History uses a LazyColumn instead. */
@Composable
private fun ColumnScope.ScrollingTab(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        content()
        Spacer(Modifier.height(8.dp))
        Footer()
    }
}

internal val SpeakerPalette = listOf(Blue, Green, Violet, Amber, Color(0xFFC2410C), Color(0xFF0E7490))

internal fun speakerColor(index: Int): Color =
    if (index < 0) Muted else SpeakerPalette[index % SpeakerPalette.size]


@Composable
internal fun StatCard(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(11.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Border)
    ) {
        Row(
            Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(31.dp).clip(RoundedCornerShape(9.dp)).background(BlueTint), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(icon, null, tint = Blue, modifier = Modifier.size(16.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Ink)
                Text(label, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun WorkspaceCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            content = content
        )
    }
}

@Composable
internal fun PanelHeading(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tag: String
) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(35.dp).clip(RoundedCornerShape(9.dp)).background(BlueTint), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = Blue, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text(tag, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
    }
}

@Composable
internal fun InfoMessage(
    message: String,
    background: Color,
    foreground: Color,
    onDismiss: (() -> Unit)? = null
) {
    Surface(shape = RoundedCornerShape(9.dp), color = background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(message, modifier = Modifier.weight(1f), color = foreground, style = MaterialTheme.typography.bodySmall)
            if (onDismiss != null) {
                Text("Dismiss", modifier = Modifier.clickable(onClick = onDismiss), color = foreground, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Footer() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("MEETING INTELLIGENCE WORKSPACE", color = Muted, style = MaterialTheme.typography.labelSmall)
        Text("Private by design", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}


internal fun formatDuration(durationMs: Int): String {
    val totalSeconds = (durationMs / 1_000).coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

