package com.saurabhtiwari.voicetranscriber

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class WorkspaceTab { OVERVIEW, TRANSCRIBE, HISTORY, ACTIONS, MEMORY, LOCATION, ASK, AGENTS, INTEGRATIONS, PROFILE, PRIVACY }
enum class TranscriptionMode { LOCAL, SHARED_GPU }
enum class HistoryFilter { ALL, PROCESSING, COMPLETED, ATTENTION }

/** Sign-in state. Survives rotation; the saved session itself lives in the encrypted store. */
class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val backend = WorkspaceServices.from(app).backend

    var session by mutableStateOf<UserSession?>(null)
        private set
    var restoring by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var error by mutableStateOf("")
        private set

    private var started = false

    /** Idempotent: recreating the activity does not restore twice. */
    fun restore() {
        if (started) return
        started = true
        viewModelScope.launch {
            session = try {
                backend.restoreSession()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            restoring = false
        }
    }

    fun sendMagicLink(email: String) {
        viewModelScope.launch {
            busy = true
            error = ""
            message = ""
            try {
                backend.sendMagicLink(email)
                message = "A secure sign-in link has been sent. Open it on this phone to continue."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to send the sign-in link."
            } finally {
                busy = false
            }
        }
    }

    fun completeSignIn(callback: Uri) {
        started = true
        restoring = true
        error = ""
        viewModelScope.launch {
            try {
                session = backend.completeMagicLink(callback)
                message = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "The sign-in link could not be verified."
            } finally {
                restoring = false
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            backend.signOut()
            session = null
            message = ""
            error = ""
        }
    }

    fun onSessionExpired() {
        session = null
        error = "Your session expired. Please sign in again."
    }
}

/**
 * All workspace state and operations for one signed-in user. It outlives configuration
 * changes; long-running work that must survive the screen (recording, local transcription,
 * sync) lives in application-scoped components it merely observes.
 */
class MeetingViewModel(app: Application, private val ownerId: String) : AndroidViewModel(app) {
    private val appContext = app
    private val services = WorkspaceServices.from(app)
    private val backend = services.backend
    private val store = services.store
    private val transcriber = services.transcriber

    val modelState: StateFlow<ModelState> = transcriber.model
    val transcriptionState: StateFlow<TranscriptionState> = transcriber.state
    val liveState: StateFlow<LiveState> = services.live.state

    private val audioLinks = services.audioLinks
    private val speakerAliasStore = services.speakerAliases
    private val player = AudioPlayerController(viewModelScope)
    val playerState: StateFlow<PlayerState> = player.state

    var tab by mutableStateOf(WorkspaceTab.OVERVIEW)
    var actionsPanel by mutableStateOf("tasks")

    /** Stream the recording to the worker for live text (beta). Chosen before recording starts. */
    var liveTranscript by mutableStateOf(false)

    var history by mutableStateOf(emptyList<RecordingItem>())
        private set
    var historyLoading by mutableStateOf(false)
        private set
    var historyError by mutableStateOf("")
        private set
    var historyFilter by mutableStateOf(HistoryFilter.ALL)
    var historyCriteria by mutableStateOf(HistoryCriteria())
        private set
    var historyFacets by mutableStateOf<Map<String, MeetingFacets>>(emptyMap())
        private set
    var historyFolders by mutableStateOf(emptyList<WorkspaceFolder>())
        private set
    var historyTags by mutableStateOf(emptyList<WorkspaceTag>())
        private set
    var historySpeakers by mutableStateOf(emptySet<String>())
        private set
    var historyEntitiesLoading by mutableStateOf(false)
        private set

    var actionItems by mutableStateOf(emptyList<WorkspaceActionItem>())
        private set
    var actionsLoading by mutableStateOf(false)
        private set
    var actionsError by mutableStateOf("")
        private set
    var myActionsMutationBusy by mutableStateOf(false)
        private set

    var commitments by mutableStateOf(emptyList<WorkspaceCommitment>())
        private set
    var commitmentsLoading by mutableStateOf(false)
        private set
    var commitmentsError by mutableStateOf("")
        private set
    var carrySuggestions by mutableStateOf(emptyList<WorkspaceCommitment>())
        private set
    var expandedCommitmentId by mutableStateOf<String?>(null)
        private set
    var commitmentEvents by mutableStateOf(emptyMap<String, List<WorkspaceCommitmentEvent>>())
        private set

    var promiseDeliveryReport by mutableStateOf<PromiseDeliveryReport?>(null)
        private set
    var promiseDeliveryLoading by mutableStateOf(false)
        private set
    var promiseDeliveryError by mutableStateOf("")
        private set

    var workflowSnapshot by mutableStateOf<MyActionsSnapshot?>(null)
        private set
    var workflowLoading by mutableStateOf(false)
        private set
    var workflowError by mutableStateOf("")
        private set
    var workflowNotice by mutableStateOf("")
        private set
    var workflowHistory by mutableStateOf<WorkflowHistory?>(null)
        private set
    var notifications by mutableStateOf(emptyList<AppNotification>())
        private set
    var notificationPrefs by mutableStateOf<NotificationPrefs?>(null)
        private set
    var reminderPreferencesSaving by mutableStateOf(false)
        private set
    var reminderPreferencesError by mutableStateOf("")
        private set
    var reminderPreferencesNotice by mutableStateOf("")
        private set
    var specialistAgents by mutableStateOf(emptyList<SpecialistAgentDescriptor>())
        private set
    var specialistAgentsLoading by mutableStateOf(false)
        private set
    var specialistAgentResult by mutableStateOf<SpecialistAgentResult?>(null)
        private set
    var specialistAgentBusy by mutableStateOf(false)
        private set
    var specialistAgentError by mutableStateOf("")
        private set
    var integrationDirectory by mutableStateOf<IntegrationDirectory?>(null)
        private set
    var integrationsLoading by mutableStateOf(false)
        private set
    var integrationBusy by mutableStateOf(false)
        private set
    var integrationError by mutableStateOf("")
        private set
    var featureFlags by mutableStateOf<WorkspaceFeatureFlags?>(null)
        private set
    var featureFlagsLoading by mutableStateOf(false)
        private set
    var privacyRetention by mutableStateOf(PrivacyRetentionPreferences())
        private set
    var privacyRetentionLoading by mutableStateOf(false)
        private set
    var privacyRetentionSaving by mutableStateOf(false)
        private set
    var privacyRetentionError by mutableStateOf("")
        private set
    var privacyRetentionNotice by mutableStateOf("")
        private set
    var accountPrivacyBusy by mutableStateOf(false)
        private set
    var accountPrivacyError by mutableStateOf("")
        private set
    var accountPrivacyNotice by mutableStateOf("")
        private set
    var customVocabulary by mutableStateOf("")
        private set
    var profileLoading by mutableStateOf(false)
        private set
    var profileSaving by mutableStateOf(false)
        private set
    var profileError by mutableStateOf("")
        private set
    var profileNotice by mutableStateOf("")
        private set
    var oneTimeWebhookSecret by mutableStateOf<String?>(null)
        private set
    val pushAvailable: Boolean get() = PushRegistrar.isAvailable(appContext)

    var executiveMemoryBriefing by mutableStateOf<ExecutiveMemoryBriefing?>(null)
        private set
    var memoryLoading by mutableStateOf(false)
        private set
    var memoryError by mutableStateOf("")
        private set

    fun refreshFeatureFlags() {
        if (featureFlagsLoading) return
        viewModelScope.launch {
            featureFlagsLoading = true
            try {
                featureFlags = backend.loadFeatureFlags()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                integrationError = describe(error, "Privacy configuration could not be loaded.")
            } finally {
                featureFlagsLoading = false
            }
        }
    }

    fun loadPrivacyRetention() {
        if (privacyRetentionLoading) return
        viewModelScope.launch {
            privacyRetentionLoading = true
            privacyRetentionError = ""
            try {
                privacyRetention = backend.loadPrivacyRetention()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                privacyRetentionError = describe(error, "Retention preferences could not be loaded.")
            } finally {
                privacyRetentionLoading = false
            }
        }
    }

    fun updatePrivacyRetention(
        audioDays: Int? = null,
        transcriptDays: Int? = null,
        embeddingDays: Int? = null
    ) {
        privacyRetention = privacyRetention.copy(
            audioRetentionDays = audioDays ?: privacyRetention.audioRetentionDays,
            transcriptRetentionDays = transcriptDays ?: privacyRetention.transcriptRetentionDays,
            embeddingRetentionDays = embeddingDays ?: privacyRetention.embeddingRetentionDays
        )
        privacyRetentionNotice = ""
    }

    fun savePrivacyRetention() {
        if (privacyRetentionSaving) return
        viewModelScope.launch {
            privacyRetentionSaving = true
            privacyRetentionError = ""
            privacyRetentionNotice = ""
            try {
                privacyRetention = backend.savePrivacyRetention(privacyRetention)
                privacyRetentionNotice = "Retention preferences saved. Expiry enforcement is separately controlled by the service."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                privacyRetentionError = describe(error, "Retention preferences could not be saved.")
            } finally {
                privacyRetentionSaving = false
            }
        }
    }

    fun exportAccountData(onExport: (String) -> Unit) {
        if (accountPrivacyBusy) return
        viewModelScope.launch {
            accountPrivacyBusy = true
            accountPrivacyError = ""
            accountPrivacyNotice = ""
            try {
                val export = backend.exportAccountData()
                if (export.isBlank()) error("Account export returned no data.")
                onExport(export)
                accountPrivacyNotice = "Export prepared. Download linked private files before their one-hour links expire."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                accountPrivacyError = describe(error, "Account export could not be prepared.")
            } finally {
                accountPrivacyBusy = false
            }
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        if (accountPrivacyBusy) return
        viewModelScope.launch {
            accountPrivacyBusy = true
            accountPrivacyError = ""
            accountPrivacyNotice = ""
            try {
                backend.deleteAccount()
                backend.signOut()
                accountPrivacyNotice = "Account deletion completed."
                onDeleted()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                accountPrivacyError = describe(error, "Account deletion could not be completed.")
            } finally {
                accountPrivacyBusy = false
            }
        }
    }
    fun loadCustomVocabulary() {
        if (profileLoading) return
        viewModelScope.launch {
            profileLoading = true
            profileError = ""
            try {
                customVocabulary = backend.loadCustomVocabulary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                profileError = describe(error, "Profile preferences could not be loaded.")
            } finally {
                profileLoading = false
            }
        }
    }

    fun updateCustomVocabulary(value: String) {
        customVocabulary = value.take(2000)
    }

    fun saveCustomVocabulary() {
        if (profileSaving || customVocabulary.length > 2000) return
        viewModelScope.launch {
            profileSaving = true
            profileError = ""
            profileNotice = ""
            try {
                backend.saveCustomVocabulary(customVocabulary)
                profileNotice = "Profile preferences saved. This vocabulary will be used for future transcription requests."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                profileError = describe(error, "Profile preferences could not be saved.")
            } finally {
                profileSaving = false
            }
        }
    }

    suspend fun exportCalendarIcs(): String = backend.exportCalendarIcs()

    fun refreshIntegrations() {
        if (integrationsLoading) return
        viewModelScope.launch {
            integrationsLoading = true
            integrationError = ""
            try {
                integrationDirectory = backend.loadIntegrationDirectory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                integrationError = describe(error, "Unable to load integrations.")
            } finally {
                integrationsLoading = false
            }
        }
    }

    fun startGoogleWorkspaceOAuth(onAuthorizationUrl: (String) -> Unit) {
        if (integrationBusy) return
        viewModelScope.launch {
            integrationBusy = true
            integrationError = ""
            try {
                val response = backend.startGoogleWorkspaceOAuth()
                onAuthorizationUrl(response.optString("authorization_url"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                integrationError = describe(error, "Unable to start Google Workspace authorization.")
            } finally {
                integrationBusy = false
            }
        }
    }

    fun createIntegrationWebhook(name: String, targetUrl: String, eventTypes: List<String>) {
        if (integrationBusy) return
        viewModelScope.launch {
            integrationBusy = true
            integrationError = ""
            try {
                val created = backend.createIntegrationWebhook(name, targetUrl, eventTypes)
                oneTimeWebhookSecret = created.optString("secret").takeIf { it.isNotBlank() }
                integrationDirectory = backend.loadIntegrationDirectory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                integrationError = describe(error, "Unable to create the webhook.")
            } finally {
                integrationBusy = false
            }
        }
    }

    fun deleteIntegrationWebhook(id: String) {
        if (integrationBusy) return
        viewModelScope.launch {
            integrationBusy = true
            integrationError = ""
            try {
                backend.deleteIntegrationWebhook(id)
                integrationDirectory = backend.loadIntegrationDirectory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                integrationError = describe(error, "Unable to remove the webhook.")
            } finally {
                integrationBusy = false
            }
        }
    }

    fun dismissWebhookSecret() {
        oneTimeWebhookSecret = null
    }

    fun refreshSpecialistAgents() {
        if (specialistAgentsLoading) return
        viewModelScope.launch {
            specialistAgentsLoading = true
            specialistAgentError = ""
            try {
                specialistAgents = backend.loadSpecialistAgents()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                specialistAgentError = describe(error, "Unable to load specialist agents.")
            } finally {
                specialistAgentsLoading = false
            }
        }
    }

    fun runSpecialistAgent(
        name: String,
        question: String,
        meetingId: String?,
        entityId: String?,
        createProposal: Boolean
    ) {
        if (specialistAgentBusy) return
        viewModelScope.launch {
            specialistAgentBusy = true
            specialistAgentError = ""
            specialistAgentResult = null
            try {
                specialistAgentResult = backend.runSpecialistAgent(
                    name = name,
                    question = question,
                    meetingId = meetingId,
                    entityId = entityId,
                    createProposal = createProposal,
                    idempotencyKey = if (createProposal) java.util.UUID.randomUUID().toString() else null
                )
                if (createProposal) workflowSnapshot = backend.loadMyActions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                specialistAgentError = describe(error, "The specialist agent could not complete this request.")
            } finally {
                specialistAgentBusy = false
            }
        }
    }

    fun refreshMemory(period: String = "week") {
        if (memoryLoading) return
        viewModelScope.launch {
            memoryLoading = true
            memoryError = ""
            try {
                executiveMemoryBriefing = backend.loadExecutiveMemoryBriefing(period)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                memoryError = describe(error, "Executive Memory could not be loaded.")
            } finally {
                memoryLoading = false
            }
        }
    }

    fun reviewMemoryObservation(observationId: String, reviewState: String) {
        viewModelScope.launch {
            memoryError = ""
            try {
                backend.reviewMemoryObservation(observationId, reviewState)
                refreshMemory(executiveMemoryBriefing?.period ?: "week")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                memoryError = describe(error, "Memory review could not be saved.")
            }
        }
    }

    fun updateMemoryDecision(decision: ExecutiveMemoryDecision, status: String) {
        viewModelScope.launch {
            memoryError = ""
            try {
                backend.updateMemoryDecision(
                    decisionId = decision.id,
                    expectedRevision = decision.currentRevision,
                    status = status,
                    changeNote = "Reviewed in the Android workspace."
                )
                refreshMemory(executiveMemoryBriefing?.period ?: "week")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                memoryError = describe(error, "Decision review could not be saved.")
            }
        }
    }

    var searchQuery by mutableStateOf("")
        private set
    var searching by mutableStateOf(false)
        private set

    /** Meeting ids whose transcripts matched the current query on the server. */
    var remoteMatchIds by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Transcript text stored on this device, keyed by local event id and by meeting id. */
    var deviceText by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var selectedUri by mutableStateOf<Uri?>(null)
        private set
    var selectedFile by mutableStateOf<File?>(null)
        private set
    var selectedName by mutableStateOf("")
        private set
    var selectedContentType by mutableStateOf("audio/mp4")
        private set
    private var selectedStartedAt = Instant.now().toString()

    var recordingError by mutableStateOf("")
        private set
    var recordingNotes by mutableStateOf(emptyList<PendingRecordingNote>())
        private set
    var recordingNoteDraft by mutableStateOf("")
    var selectedMode by mutableStateOf(TranscriptionMode.LOCAL)
    var keepLocalOnly by mutableStateOf(false)
    var language by mutableStateOf("auto")
    var languageExpanded by mutableStateOf(false)
    var hint by mutableStateOf("Select a recording and choose where to transcribe it.")
        private set

    var cloudBusy by mutableStateOf(false)
        private set
    var cloudStatus by mutableStateOf("")
        private set
    var cloudJob by mutableStateOf<CloudJob?>(null)
        private set
    private var cloudRun: Job? = null
    private var activeCloudJobId: String? = null
    private var pendingLocalAudio: File? = null

    private fun pendingCloudUploadKey(fingerprint: String): String {
        val preferences = appContext.getSharedPreferences("meeting_workspace_upload_retry", 0)
        val savedFingerprint = preferences.getString("fingerprint", null)
        val savedKey = preferences.getString("idempotency_key", null)
        if (savedFingerprint == fingerprint && !savedKey.isNullOrBlank()) return savedKey
        val key = UUID.randomUUID().toString()
        preferences.edit()
            .putString("fingerprint", fingerprint)
            .putString("idempotency_key", key)
            .apply()
        return key
    }

    private fun clearPendingCloudUploadKey() {
        appContext.getSharedPreferences("meeting_workspace_upload_retry", 0)
            .edit().clear().apply()
    }

    var currentMeeting by mutableStateOf<MeetingDetail?>(null)
        private set
    var currentLocalRecord by mutableStateOf<LocalMeetingRecord?>(null)
        private set
    var meetingNotes by mutableStateOf<JSONObject?>(null)
        private set
    var notesTemplates by mutableStateOf(emptyList<WorkspaceNotesTemplate>())
        private set
    var autoGenerateNotes by mutableStateOf(false)
        private set
    var preferencesLoading by mutableStateOf(false)
        private set
    var meetingAudioDownloadUrl by mutableStateOf<String?>(null)
        private set
    var selectedNotesTemplateId by mutableStateOf("00000000-0000-0000-0000-000000000001")
        private set
    var notesTone by mutableStateOf("professional")
        private set
    var notesOutputLanguage by mutableStateOf("auto")
        private set
    var meetingMarks by mutableStateOf(emptyList<WorkspaceMeetingMark>())
        private set
    var humanNotes by mutableStateOf(emptyList<WorkspaceHumanNote>())
        private set
    var meetingFolders by mutableStateOf(emptyList<WorkspaceFolder>())
        private set
    var meetingTags by mutableStateOf(emptyList<WorkspaceTag>())
        private set
    var meetingFolderId by mutableStateOf<String?>(null)
        private set
    var availableTags by mutableStateOf(emptyList<WorkspaceTag>())
        private set

    /** Speaker names chosen on this device for the open meeting (server labels are never changed). */
    var speakerAliases by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var notesBusy by mutableStateOf(false)
        private set
    var meetingNotesStatus by mutableStateOf("")

    /** Outcome of the last audio clip save (P2-08); empty when idle. */
    var audioClipStatus by mutableStateOf("")
        private set
    var savedAudioClips by mutableStateOf<List<AudioClip>>(emptyList())
        private set
    var photoAttachments by mutableStateOf<List<PhotoAttachment>>(emptyList())
        private set
    var photoAttachmentBusy by mutableStateOf(false)
        private set
    var photoAttachmentStatus by mutableStateOf("")
        private set
    private var remoteAudioClips: List<AudioClip> = emptyList()
    val shareableAudioClipIds: Set<String> get() = remoteAudioClips.map { it.id }.toSet()
    private var currentAudio: File? = null
    private var audioEdits = AudioEdits()
        private set
    var errorMessage by mutableStateOf("")
        private set

    /** Set when the session can no longer be refreshed; the screen reacts by signing out. */
    var requiresSignIn by mutableStateOf(false)
        private set

    private var remoteItems: List<RecordingItem> = emptyList()
    private var historyJob: Job? = null
    private var syncJob: Job? = null
    private var searchJob: Job? = null
    private var detailRequest = 0

    init {
        RecordingRecoveryStore(File(app.filesDir, "active_recording.marker")).takeInterrupted()?.let { interrupted ->
            selectRecording(
                interrupted.audioFile,
                "Interrupted recording recovered locally. Review the file before transcription.",
            )
            recordingError = "A previous recording was interrupted. The local file ${interrupted.audioFile.name} was preserved but may be incomplete; it has not been uploaded."
        }
        viewModelScope.launch { RecordingController.state.collect { onRecordingState(it) } }
        viewModelScope.launch { transcriber.saved.collect { onLocalTranscriptSaved(it) } }
    }

    // ---- lifecycle -------------------------------------------------------------------------

    fun prepareMeetingAudioDownload() {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                val url = backend.getMeetingAudioDownload(meetingId).optString("url")
                    .takeIf { it.startsWith("https://") }
                meetingAudioDownloadUrl = url
                if (url == null) {
                    errorMessage = "Original audio is not available for playback."
                    return@launch
                }
                player.loadUrl(url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Original audio could not be prepared for playback.")
            }
        }
    }

    fun loadMeetingIntelligencePreferences() {
        if (preferencesLoading) return
        viewModelScope.launch {
            preferencesLoading = true
            try {
                autoGenerateNotes = backend.getMeetingIntelligencePreferences()
                    .optBoolean("auto_generate_notes", false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Workspace preferences could not be loaded.")
            } finally {
                preferencesLoading = false
            }
        }
    }

    fun updateAutoGenerateNotes(enabled: Boolean) {
        viewModelScope.launch {
            val previous = autoGenerateNotes
            autoGenerateNotes = enabled
            try {
                backend.updateAutoGenerateNotes(enabled)
            } catch (cancelled: CancellationException) {
                autoGenerateNotes = previous
                throw cancelled
            } catch (error: Exception) {
                autoGenerateNotes = previous
                errorMessage = describe(error, "Automatic notes preference could not be saved.")
            }
        }
    }

    fun onScreenEntered() {
        loadMeetingIntelligencePreferences()
        refreshHistory()
        refreshActions()
        refreshWorkflow()
        triggerSync()
    }

    fun acknowledgeSignInRequired() {
        requiresSignIn = false
    }

    fun dismissError() {
        errorMessage = ""
    }

    override fun onCleared() {
        player.release()
        transcriber.releaseModelIfIdle()
        super.onCleared()
    }

    // ---- recording -------------------------------------------------------------------------

    fun startRecording() {
        recordingError = ""
        tab = WorkspaceTab.TRANSCRIBE
        try {
            RecordingService.start(appContext, liveTranscript, if (language == "auto") null else language)
        } catch (error: Exception) {
            recordingError = error.message ?: "Unable to start recording. Check microphone access."
        }
    }

    fun stopRecording() = RecordingService.stop(appContext)

    fun pauseOrResumeRecording() {
        if (RecordingController.state.value.paused) RecordingController.resume() else RecordingController.pause()
    }

    fun reportRecordingError(message: String) {
        recordingError = message
    }

    fun addRecordingNote() {
        val clean = recordingNoteDraft.trim()
        val state = RecordingController.state.value
        val file = state.file
        if (clean.isEmpty() || file == null || !state.active) return
        val seconds = state.elapsedAt(SystemClock.elapsedRealtime()).coerceAtLeast(0L) / 1000.0
        val note = PendingRecordingNote(UUID.randomUUID().toString(), seconds, clean)
        val updated = recordingNotes + note
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { persistRecordingNotes(file, updated) }
                recordingNotes = updated
                recordingNoteDraft = ""
            } catch (error: Exception) {
                errorMessage = describe(error, "The note could not be saved on this device.")
            }
        }
    }

    private fun recordingNotesFile(audio: File): File = File(audio.parentFile, audio.name + ".notes.json")

    private fun loadRecordingNotes(audio: File): List<PendingRecordingNote> {
        val rows = runCatching { JSONArray(recordingNotesFile(audio).readText()) }.getOrNull() ?: return emptyList()
        return (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                val body = row.optString("body").trim()
                val seconds = row.optDouble("start_seconds", Double.NaN)
                if (body.isBlank() || !seconds.isFinite() || seconds < 0) null
                else PendingRecordingNote(row.optString("id", UUID.randomUUID().toString()), seconds, body)
            }
        }
    }

    private fun persistRecordingNotes(audio: File, notes: List<PendingRecordingNote>) {
        val json = JSONArray()
        notes.forEach { note ->
            json.put(JSONObject()
                .put("id", note.id)
                .put("start_seconds", note.startSeconds)
                .put("body", note.body))
        }
        writeTextAtomically(recordingNotesFile(audio), json.toString())
    }

    private fun pendingJobNotesFile(jobId: String): File =
        File(services.recordingsDir, "pending-$jobId.notes.json")

    private suspend fun syncRecordingNotes(audio: File, meetingId: String) =
        syncRecordingNotesFile(recordingNotesFile(audio), meetingId)

    private suspend fun syncRecordingNotesFile(file: File, meetingId: String) {
        var notes = withContext(Dispatchers.IO) {
            val rows = runCatching { JSONArray(file.readText()) }.getOrNull() ?: JSONArray()
            (0 until rows.length()).mapNotNull { index ->
                rows.optJSONObject(index)?.let { row ->
                    val body = row.optString("body").trim()
                    val seconds = row.optDouble("start_seconds", Double.NaN)
                    if (body.isBlank() || !seconds.isFinite() || seconds < 0) null
                    else PendingRecordingNote(row.optString("id", UUID.randomUUID().toString()), seconds, body)
                }
            }
        }
        while (notes.isNotEmpty()) {
            val note = notes.first()
            backend.createHumanNote(meetingId, note.body, note.startSeconds)
            notes = notes.drop(1)
            withContext(Dispatchers.IO) {
                if (notes.isEmpty()) file.delete()
                else persistRecordingNotesTo(file, notes)
            }
        }
        recordingNotes = emptyList()
    }

    private fun persistRecordingNotesTo(file: File, notes: List<PendingRecordingNote>) {
        val json = JSONArray()
        notes.forEach { note ->
            json.put(JSONObject().put("id", note.id).put("start_seconds", note.startSeconds).put("body", note.body))
        }
        writeTextAtomically(file, json.toString())
    }

    private fun onRecordingState(state: RecordingState) {
        if (state.error.isNotBlank()) {
            recordingError = state.error
            RecordingController.clearError()
        }
        if (state.active) player.pause()
        val active = state.file
        if (state.active && active != null && selectedFile != active) {
            selectRecording(active, "Recording in progress.")
            recordingNotes = loadRecordingNotes(active)
        }
        RecordingController.takeCompleted()?.let { finished ->
            selectRecording(finished, "Recording saved on this device. Choose Local or Shared GPU.")
        }
    }

    private fun selectRecording(file: File, message: String) {
        selectedFile = file
        selectedUri = Uri.fromFile(file)
        selectedName = file.name
        selectedContentType = "audio/mp4"
        selectedStartedAt = file.name.removePrefix("meeting_").removeSuffix(".m4a").toLongOrNull()
            ?.let { Instant.ofEpochMilli(it).toString() } ?: Instant.now().toString()
        resetResults()
        hint = message
    }

    // ---- selecting a file ------------------------------------------------------------------

    fun onAudioPicked(uri: Uri) {
        try {
            appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
        selectedUri = uri
        selectedFile = null
        selectedName = queryDisplayName(appContext, uri) ?: uri.lastPathSegment ?: "Selected recording"
        selectedContentType = resolveContentType(appContext, uri, selectedName)
        selectedStartedAt = Instant.now().toString()
        resetResults()
        hint = "Recording selected. Choose Local or Shared GPU."
    }

    fun clearSelectedRecording() {
        selectedUri = null
        selectedFile = null
        selectedName = ""
        resetResults()
        hint = "Select a recording to begin."
    }

    private fun resetResults() {
        transcriber.reset()
        currentMeeting = null
        currentLocalRecord = null
        cloudJob = null
        cloudStatus = ""
    }

    // ---- on-device transcription -----------------------------------------------------------

    fun prepareModel() {
        errorMessage = ""
        transcriber.prepareModel()
    }

    fun startLocalTranscription(localOnly: Boolean = keepLocalOnly) {
        val uri = selectedUri ?: return
        if (transcriptionState.value.running) {
            transcriber.cancel()
            return
        }
        currentMeeting = null
        currentLocalRecord = null
        pendingLocalAudio = selectedFile
        transcriber.reset()
        transcriber.start(
            uri = uri,
            ownerId = ownerId,
            title = selectedName.ifBlank { "Local recording" },
            startedAt = selectedStartedAt,
            language = if (language == "auto") null else language,
            recordingKey = selectedFile?.absolutePath,
            localOnly = localOnly
        )
    }

    fun cancelLocalTranscription() = transcriber.cancel()

    private fun onLocalTranscriptSaved(record: LocalMeetingRecord) {
        if (record.ownerId != ownerId) return
        val audio = pendingLocalAudio
        viewModelScope.launch {
            if (audio != null) {
                withContext(Dispatchers.IO) { audioLinks.link(AudioKeys.event(record.eventId), audio.name) }
            }
            showLocal(record)
            if (record.localOnly) {
                val localItem = RecordingItem(
                    id = record.eventId,
                    title = record.title,
                    status = "local_saved",
                    source = "android_offline",
                    createdAt = record.createdAt,
                    meetingId = null,
                    transcriptId = null,
                    isLocalOnly = true
                )
                history = (history.filterNot { it.id == record.eventId } + localItem)
                    .sortedByDescending { it.createdAt }
                deviceText = deviceText + (record.eventId to record.transcript)
                transcriber.postStatus("Local-only transcript saved on this device. No audio or transcript was uploaded.")
                return@launch
            }
            try {
                services.sync.syncPending()
                val meetingId = withContext(Dispatchers.IO) {
                    store.list(ownerId).firstOrNull { it.eventId == record.eventId }?.meetingId
                }
                if (meetingId != null) {
                    if (audio != null) syncRecordingNotes(audio, meetingId)
                    val meeting = backend.getMeeting(meetingId)
                    if (audio != null) {
                        withContext(Dispatchers.IO) { audioLinks.link(AudioKeys.meeting(meetingId), audio.name) }
                    }
                    showMeeting(meeting)
                    transcriber.postStatus("Transcription complete. Transcript synced to your workspace.")
                    tab = WorkspaceTab.HISTORY
                } else {
                    transcriber.postStatus("Transcript saved locally. Sync will retry when you are online.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                transcriber.postStatus("Transcript saved locally. Sync will retry when you are online.")
                errorMessage = describe(error, "")
            }
            refreshHistory()
        }
    }

    // ---- shared GPU transcription ----------------------------------------------------------

    fun startSharedGpuTranscription(model: String? = null, initialPrompt: String? = null) {
        val uri = selectedUri ?: return
        if (cloudBusy) return
        val name = selectedName
        val existingFile = selectedFile
        val requestedLanguage = if (language == "auto") null else language
        val uploadFingerprint = listOf(
            uri.toString(),
            name,
            selectedContentType,
            requestedLanguage.orEmpty(),
            model.orEmpty(),
            initialPrompt.orEmpty(),
            existingFile?.length()?.toString().orEmpty(),
            existingFile?.lastModified()?.toString().orEmpty()
        ).joinToString("\u001f")
        val uploadIdempotencyKey = pendingCloudUploadKey(uploadFingerprint)
        cloudRun = viewModelScope.launch {
            cloudBusy = true
            activeCloudJobId = null
            cloudStatus = "Preparing secure upload…"
            cloudJob = null
            errorMessage = ""
            KeepAlive.acquire(appContext, "Uploading and transcribing")
            var stagedFile: File? = null
            try {
                val file = existingFile ?: copyRecordingToCache(appContext, uri, name).also { stagedFile = it }
                val contentType = resolveContentType(appContext, uri, name)
                var job = backend.createCloudUpload(
                    file = file,
                    fileName = name.ifBlank { file.name },
                    contentType = contentType,
                    language = requestedLanguage,
                    model = model,
                    initialPrompt = initialPrompt,
                    idempotencyKey = uploadIdempotencyKey,
                    onJobCreated = { jobId ->
                        activeCloudJobId = jobId
                        // Link early: the job may finish while the app is closed, and its audio should still play.
                        existingFile?.let { recorded ->
                            viewModelScope.launch(Dispatchers.IO) { audioLinks.link(AudioKeys.job(jobId), recorded.name) }
                        }
                    }
                ) { sent, total ->
                    cloudStatus = "Uploading audio… " + (sent * 100L / total.coerceAtLeast(1L)) + "%"
                }
                cloudJob = job
                clearPendingCloudUploadKey()
                if (existingFile != null) {
                    withContext(Dispatchers.IO) {
                        val sidecar = recordingNotesFile(existingFile)
                        if (sidecar.isFile) {
                            services.recordingsDir.mkdirs()
                            sidecar.copyTo(pendingJobNotesFile(job.jobId), overwrite = true)
                            sidecar.delete()
                        }
                    }
                }
                cloudStatus = "Upload complete. Waiting for the shared GPU worker…"
                refreshHistory()

                val backoff = PollBackoff()
                val deadline = SystemClock.elapsedRealtime() + MAX_CLOUD_WAIT_MS
                var failures = 0
                while (job.status in ACTIVE_JOB_STATUSES) {
                    if (SystemClock.elapsedRealtime() > deadline) {
                        cloudStatus = "Still processing. You can leave this screen; the transcript will appear in My recordings when it is ready."
                        refreshHistory()
                        return@launch
                    }
                    delay(backoff.next())
                    try {
                        job = backend.getCloudJob(job.jobId)
                        failures = 0
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (expired: SessionExpiredException) {
                        throw expired
                    } catch (network: IOException) {
                        // A network blip must not abandon a job that keeps running server-side.
                        if (++failures >= MAX_POLL_FAILURES) throw network
                        continue
                    }
                    cloudJob = job
                    cloudStatus = when (job.status) {
                        "queued" -> "Queued for transcription…"
                        "processing" -> "Transcribing on the shared GPU worker…"
                        "succeeded" -> "Transcription complete."
                        else -> job.status.replace('_', ' ')
                    }
                }
                val meetingId = job.meetingId
                if (job.status == "succeeded" && !meetingId.isNullOrBlank()) {
                    syncRecordingNotesFile(pendingJobNotesFile(job.jobId), meetingId)
                    if (existingFile != null) syncRecordingNotes(existingFile, meetingId)
                    val meeting = backend.getMeeting(meetingId)
                    existingFile?.let { recorded ->
                        withContext(Dispatchers.IO) { audioLinks.link(AudioKeys.meeting(meetingId), recorded.name) }
                    }
                    meetingNotes = null
                    showMeeting(meeting, extraKeys = listOf(AudioKeys.job(job.jobId)))
                    tab = WorkspaceTab.HISTORY
                    refreshHistory()
                } else if (job.status == "cancelled") {
                    cloudStatus = "This transcription was cancelled. Your original audio remains on this device."
                    refreshHistory()
                } else if (job.status == "failed") {
                    errorMessage = job.errorCode ?: "Transcription failed. Your original audio remains on this device."
                } else {
                    errorMessage = "Transcription ended with status: " + job.status
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                cloudStatus = "Upload or transcription could not be completed."
                errorMessage = describe(error, "Unable to send this recording to the shared GPU worker.")
                refreshHistory()
            } finally {
                stagedFile?.delete()
                cloudBusy = false
                KeepAlive.release(appContext)
            }
        }
    }

    // ---- history ---------------------------------------------------------------------------

    fun refreshHistory() {
        if (historyJob?.isActive == true) return
        historyJob = viewModelScope.launch {
            historyLoading = true
            historyError = ""
            try {
                try {
                    remoteItems = backend.loadRecordings()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // Keep showing the last known recordings plus anything still only on this device.
                    historyError = describe(error, "Unable to refresh recordings.")
                }
                remoteItems.filter { it.status == "succeeded" && !it.meetingId.isNullOrBlank() }.forEach { item ->
                    try { syncRecordingNotesFile(pendingJobNotesFile(item.id), item.meetingId!!) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { errorMessage = describe(error, "Saved recording notes will retry on the next refresh.") }
                }
                val syncedLocal = withContext(Dispatchers.IO) { store.list(ownerId).filter { it.meetingId != null } }
                syncedLocal.forEach { record ->
                    val meetingId = record.meetingId ?: return@forEach
                    val audio = withContext(Dispatchers.IO) {
                        audioLinks.resolve(services.recordingsDir, listOf(AudioKeys.event(record.eventId)), record.title)
                    }
                    if (audio != null && recordingNotesFile(audio).isFile) {
                        try { syncRecordingNotes(audio, meetingId) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { errorMessage = describe(error, "Saved recording notes will retry on the next refresh.") }
                    }
                }
                val localOnly = localOnlyItems()
                deviceText = loadDeviceText()
                history = (remoteItems + localOnly).sortedByDescending { it.createdAt }
                loadHistoryFilterFacets()
                if (withContext(Dispatchers.IO) { store.pendingSync(ownerId).isNotEmpty() }) triggerSync()
            } finally {
                historyLoading = false
            }
        }
    }

    private suspend fun localOnlyItems(): List<RecordingItem> = withContext(Dispatchers.IO) {
        store.list(ownerId).filter { it.meetingId == null }.map { record ->
            RecordingItem(
                id = record.eventId,
                title = record.title,
                status = "local_saved",
                source = "android_offline",
                createdAt = record.createdAt,
                meetingId = null,
                transcriptId = null,
                isLocalOnly = true
            )
        }
    }

    /** Uploads offline transcripts in the background; refreshes the list if any went through. */
    private fun triggerSync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            val result = try {
                services.sync.syncPending()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            if (result.retryableFailures > 0) SyncWorker.enqueue(appContext, keepIfPending = true)
            if (result.synced > 0) refreshHistory()
        }
    }

    fun openRecording(item: RecordingItem) {
        if (item.isLocalOnly) {
            viewModelScope.launch {
                val record = withContext(Dispatchers.IO) { store.list(ownerId).firstOrNull { it.eventId == item.id } }
                if (record != null) showLocal(record)
                meetingNotes = null
                meetingNotesStatus = ""
                tab = WorkspaceTab.HISTORY
            }
            return
        }
        val meetingId = item.meetingId ?: return
        viewModelScope.launch {
            errorMessage = ""
            try {
                val meeting = backend.getMeeting(meetingId)
                meetingNotes = null
                meetingNotesStatus = ""
                showMeeting(meeting, extraKeys = listOf(AudioKeys.job(item.id)))
                tab = WorkspaceTab.HISTORY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Unable to open this transcript.")
            }
        }
    }

    // ---- open recording: audio, speaker names, close -----------------------------------------

    private fun showMeeting(meeting: MeetingDetail, extraKeys: List<String> = emptyList()) {
        currentMeeting = meeting
        currentLocalRecord = null
        loadNotesTemplates()
        // Match Web: retrieve the API-owned durable intelligence job/artifact; never enqueue from the client.
        loadNotes()
        onDetailChanged(
            AudioKeys.meeting(meeting.meetingId),
            meeting.title,
            extraKeys,
            useLocalSpeakerAliases = false
        )
        loadMeetingPhotoAttachments(meeting.meetingId)
        loadMeetingAnnotations(meeting.meetingId)
    }

    private fun showLocal(record: LocalMeetingRecord) {
        currentLocalRecord = record
        currentMeeting = null
        photoAttachments = emptyList()
        photoAttachmentStatus = ""
        remoteAudioClips = emptyList()
        savedAudioClips = audioEdits.clips
        meetingMarks = emptyList()
        humanNotes = emptyList()
        meetingFolderId = null
        meetingTags = emptyList()
        onDetailChanged(
            AudioKeys.event(record.eventId), record.title,
            listOfNotNull(record.meetingId?.let(AudioKeys::meeting))
        )
    }

    /** Loads the speaker names and, when the recording is still on this phone, its audio. */
    private fun onDetailChanged(
        key: String,
        title: String,
        extraKeys: List<String>,
        useLocalSpeakerAliases: Boolean = true
    ) {
        val request = ++detailRequest
        speakerAliases = emptyMap()
        player.release()
        currentAudio = null
        audioEdits = AudioEdits()
        remoteAudioClips = emptyList()
        savedAudioClips = emptyList()
        audioClipStatus = ""
        photoAttachments = emptyList()
        photoAttachmentStatus = ""
        remoteAudioClips = emptyList()
        savedAudioClips = emptyList()
        viewModelScope.launch {
            val (aliases, audio) = withContext(Dispatchers.IO) {
                (if (useLocalSpeakerAliases) speakerAliasStore.get(key) else emptyMap()) to
                    audioLinks.resolve(services.recordingsDir, listOf(key) + extraKeys, title)
            }
            if (request != detailRequest) return@launch // another recording was opened meanwhile
            speakerAliases = aliases
            currentAudio = audio
            if (audio != null) {
                player.load(audio)
                loadAudioEditsAndAnalysis(request, audio)
            }
        }
    }

    /** Restores the saved trim, then analyses the audio for the waveform and silence map (P2-04/05/06). */
    private suspend fun loadAudioEditsAndAnalysis(request: Int, audio: File) {
        val edits = withContext(Dispatchers.IO) { AudioEdits.load(audio) }
        if (request != detailRequest) return
        audioEdits = edits
        savedAudioClips = (edits.clips + remoteAudioClips).distinctBy { it.id }.sortedBy { it.startMs }
        player.setTrim(edits.trim)
        val analysis = try {
            AudioAnalyzer.analyze(getApplication<Application>(), audio)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null // playback still works without a waveform
        }
        if (request == detailRequest && analysis != null) player.setAnalysis(analysis)
    }

    private fun currentKey(): String? =
        currentMeeting?.let { AudioKeys.meeting(it.meetingId) } ?: currentLocalRecord?.let { AudioKeys.event(it.eventId) }

    fun closeDetail() {
        detailRequest++
        player.release()
        currentAudio = null
        audioEdits = AudioEdits()
        audioClipStatus = ""
        photoAttachments = emptyList()
        photoAttachmentStatus = ""
        currentMeeting = null
        currentLocalRecord = null
        meetingNotes = null
        meetingNotesStatus = ""
        meetingMarks = emptyList()
        humanNotes = emptyList()
        meetingFolderId = null
        meetingTags = emptyList()
        speakerAliases = emptyMap()
    }

    // ---- playback --------------------------------------------------------------------------

    fun togglePlayback() {
        if (!RecordingController.state.value.active) player.toggle()
    }

    fun seekPlayback(positionMs: Int) = player.seekTo(positionMs)

    fun setPlaybackSpeed(speed: Float) = player.setSpeed(speed)

    fun setSkipSilence(enabled: Boolean) = player.setSkipSilence(enabled)

    /** Sets or clears the non-destructive trim window and remembers it beside the audio file. */
    fun setTrim(spec: TrimSpec?) {
        player.setTrim(spec)
        saveAudioEdits(audioEdits.copy(trim = player.state.value.trim))
    }

    private fun saveAudioEdits(edits: AudioEdits) {
        audioEdits = edits
        val audio = currentAudio ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                AudioEdits.save(audio, edits)
            } catch (_: IOException) {
                // Not saving the trim only means it is forgotten next time; the audio is untouched.
            }
        }
    }

    /** Persist a named highlight locally and upload a separate WAV rendition for synced meetings. */
    fun saveNamedAudioClip(label: String) {
        val trim = player.state.value.trim
        if (trim == null) { audioClipStatus = "Set a trim range before saving a named highlight."; return }
        val cleanLabel = label.trim().take(160)
        if (cleanLabel.isBlank()) { audioClipStatus = "Enter a name for this highlight."; return }
        val clip = AudioClip(java.util.UUID.randomUUID().toString(), cleanLabel, trim.startMs, trim.endMs)
        saveAudioEdits(audioEdits.withClip(clip))
        savedAudioClips = (audioEdits.clips + remoteAudioClips).distinctBy { it.id }.sortedBy { it.startMs }
        val meetingId = currentMeeting?.meetingId
        val audio = currentAudio
        if (meetingId == null || audio == null) {
            audioClipStatus = "Saved on this device. Open a synced meeting to share it."
            return
        }
        audioClipStatus = "Saving highlight and uploading a private shareable clip…"
        viewModelScope.launch {
            val temp = File(getApplication<Application>().cacheDir, "audio-clips/" + clip.id + ".wav")
            try {
                withContext(Dispatchers.IO) {
                    temp.parentFile?.mkdirs()
                    val written = temp.outputStream().use { output ->
                        AudioAnalyzer.writeClipWav(
                            getApplication<Application>(),
                            audio,
                            TimeRangeMs(clip.startMs, clip.endMs),
                            output
                        )
                    }
                    check(written && temp.length() > 44L) { "That highlight range contains no audio." }
                }
                val remote = backend.createMeetingAudioClip(meetingId, clip, temp)
                remoteAudioClips = (remoteAudioClips.filterNot { it.id == remote.id } + remote).sortedBy { it.startMs }
                savedAudioClips = (audioEdits.clips + remoteAudioClips).distinctBy { it.id }.sortedBy { it.startMs }
                audioClipStatus = "Highlight saved and synced. You can share its temporary link."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                audioClipStatus = "Saved locally, but cloud sharing failed: " + (error.message ?: "retry when online")
            } finally {
                temp.delete()
            }
        }
    }

    private fun loadMeetingPhotoAttachments(meetingId: String) {
        viewModelScope.launch {
            try {
                val photos = backend.loadMeetingPhotoAttachments(meetingId)
                if (currentMeeting?.meetingId == meetingId) photoAttachments = photos
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentMeeting?.meetingId == meetingId) {
                    photoAttachmentStatus = describe(error, "Attached photos could not be loaded.")
                }
            }
        }
    }

    fun uploadMeetingPhoto(uri: Uri) {
        val meetingId = currentMeeting?.meetingId ?: return
        if (photoAttachmentBusy) return
        photoAttachmentBusy = true
        photoAttachmentStatus = "Preparing private photo upload…"
        viewModelScope.launch {
            val app = getApplication<Application>()
            val temp = File(app.cacheDir, "meeting-photos/photo-${UUID.randomUUID()}.upload")
            try {
                val contentType = app.contentResolver.getType(uri)?.lowercase()
                    ?.takeIf { it in setOf("image/jpeg", "image/png", "image/webp") }
                    ?: throw IOException("Choose a JPEG, PNG or WebP image.")
                withContext(Dispatchers.IO) {
                    temp.parentFile?.mkdirs()
                    val input = app.contentResolver.openInputStream(uri)
                        ?: throw IOException("The selected photo could not be opened.")
                    input.use { source ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > 10L * 1024L * 1024L) {
                                    throw IOException("Photos must be no larger than 10 MiB.")
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    if (temp.length() == 0L) throw IOException("The selected photo is empty.")
                }
                val extension = when (contentType) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> "jpg"
                }
                backend.createMeetingPhotoAttachment(
                    meetingId,
                    temp,
                    "photo-${UUID.randomUUID()}.$extension",
                    contentType
                )
                val refreshed = backend.loadMeetingPhotoAttachments(meetingId)
                if (currentMeeting?.meetingId == meetingId) {
                    photoAttachments = refreshed
                    photoAttachmentStatus = "Photo attached. Its private preview link expires after 15 minutes."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                photoAttachmentStatus = describe(error, "The photo could not be attached.")
            } finally {
                temp.delete()
                photoAttachmentBusy = false
            }
        }
    }

    fun deleteMeetingPhotoAttachment(photoId: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        if (photoAttachmentBusy) return
        photoAttachmentBusy = true
        viewModelScope.launch {
            try {
                backend.deleteMeetingPhotoAttachment(meetingId, photoId)
                val refreshed = backend.loadMeetingPhotoAttachments(meetingId)
                if (currentMeeting?.meetingId == meetingId) {
                    photoAttachments = refreshed
                    photoAttachmentStatus = "Photo deleted from private storage."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                photoAttachmentStatus = describe(error, "The photo could not be deleted.")
            } finally {
                photoAttachmentBusy = false
            }
        }
    }

    /** Remove the local sidecar entry and, when present, the owner-scoped cloud clip. */
    fun deleteNamedAudioClip(clipId: String) {
        val remote = remoteAudioClips.any { it.id == clipId }
        val meetingId = currentMeeting?.meetingId
        if (!remote || meetingId == null) {
            saveAudioEdits(audioEdits.withoutClip(clipId))
            savedAudioClips = (audioEdits.clips + remoteAudioClips).filterNot { it.id == clipId }
            audioClipStatus = "Highlight removed."
            return
        }
        audioClipStatus = "Removing shared highlight…"
        viewModelScope.launch {
            try {
                backend.deleteMeetingAudioClip(meetingId, clipId)
                remoteAudioClips = remoteAudioClips.filterNot { it.id == clipId }
                saveAudioEdits(audioEdits.withoutClip(clipId))
                savedAudioClips = (audioEdits.clips + remoteAudioClips).distinctBy { it.id }.sortedBy { it.startMs }
                audioClipStatus = "Highlight removed from this device and cloud storage."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                audioClipStatus = "Could not remove the cloud highlight: " + (error.message ?: "retry")
            }
        }
    }

    /** Shares a short-lived signed URL; the URL expires after 15 minutes. */
    fun shareNamedAudioClip(clipId: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                val url = backend.getMeetingAudioClipShareUrl(meetingId, clipId)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                getApplication<Application>().startActivity(
                    Intent.createChooser(send, "Share audio highlight").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                audioClipStatus = "Could not create a share link: " + (error.message ?: "retry")
            }
        }
    }

    /** Writes the trimmed range (or [range]) as a WAV to [target]; reports the outcome through [audioClipStatus]. */
    fun saveAudioClip(target: Uri, range: TimeRangeMs? = null) {
        val audio = currentAudio ?: return
        val window = range ?: player.state.value.trim?.let { TimeRangeMs(it.startMs, it.endMs) }
        if (window == null) {
            audioClipStatus = "Set a trim range first, then save it as a clip."
            return
        }
        audioClipStatus = "Saving clip…"
        viewModelScope.launch {
            audioClipStatus = try {
                val written = getApplication<Application>().contentResolver.openOutputStream(target, "wt")?.use { out ->
                    AudioAnalyzer.writeClipWav(getApplication<Application>(), audio, window, out)
                } ?: false
                if (written) "Clip saved." else "That range has no audio."
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                "The clip could not be saved."
            }
        }
    }

    fun playFrom(startSeconds: Double) {
        if (!RecordingController.state.value.active) player.playFrom(startSeconds)
    }

    fun pausePlayback() = player.pause()

    // ---- search ----------------------------------------------------------------------------

    fun updateHistoryCriteria(criteria: HistoryCriteria) {
        historyCriteria = criteria
    }

    fun clearHistoryCriteria() {
        historyCriteria = HistoryCriteria()
    }

    private fun loadHistoryFilterFacets() {
        if (historyEntitiesLoading) return
        val target = history.map { it.id to (it.meetingId ?: "") }
        if (target.isEmpty()) {
            historyFolders = emptyList()
            historyTags = emptyList()
            historySpeakers = emptySet()
            historyFacets = emptyMap()
            return
        }
        viewModelScope.launch {
            historyEntitiesLoading = true
            try {
                val folders = backend.loadFolders()
                val tags = backend.loadTags()
                val folderByMeeting = linkedMapOf<String, String?>()
                val tagsByMeeting = linkedMapOf<String, Set<String>>()
                val speakersByMeeting = linkedMapOf<String, Set<String>>()
                val distinctSpeakers = linkedSetOf<String>()
                // Keep requests bounded to the currently displayed owner-scoped page.
                val meetingIds = target.asSequence().map { it.second }.filter { it.isNotBlank() }.distinct().take(100).toList()
                val entityFacetsByMeeting = try {
                    backend.loadMeetingSearchFacets(meetingIds)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Entity facets are optional until the Wave 2 API migration is released.
                    emptyMap()
                }
                for (id in meetingIds) {
                    try {
                        folderByMeeting[id] = backend.getMeetingFolder(id)
                        tagsByMeeting[id] = backend.loadMeetingTags(id).map { it.name }.toSet()
                        val detail = backend.getMeeting(id)
                        val names = buildSet {
                            for (index in 0 until detail.speakers.length()) {
                                val speaker = detail.speakers.optJSONObject(index) ?: continue
                                val name = speaker.optString("name").takeIf { it.isNotBlank() }
                                    ?: speaker.optString("label").takeIf { it.isNotBlank() }
                                    ?: speaker.optString("speaker_id").takeIf { it.isNotBlank() }
                                if (name != null) add(name)
                            }
                        }
                        speakersByMeeting[id] = names
                        distinctSpeakers.addAll(names)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Optional metadata failures do not hide the underlying recording.
                    }
                }
                if (target != history.map { it.id to (it.meetingId ?: "") }) return@launch
                historyFolders = folders
                historyTags = tags
                historySpeakers = distinctSpeakers
                historyFacets = buildMap {
                    target.forEach { (_, id) ->
                        if (id.isNotBlank()) {
                            val entityFacets = entityFacetsByMeeting[id] ?: MeetingFacets()
                            put(id, MeetingFacets(
                                participants = entityFacets.participants,
                                speakers = speakersByMeeting[id].orEmpty(),
                                customers = entityFacets.customers,
                                projects = entityFacets.projects,
                                topics = entityFacets.topics,
                                tags = tagsByMeeting[id].orEmpty(),
                                folderId = folderByMeeting[id]
                            ))
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                historyError = describe(error, "Some recording filter metadata could not be loaded.")
            } finally {
                historyEntitiesLoading = false
            }
        }
    }

    fun updateSearch(query: String) {
        searchQuery = query
        searchJob?.cancel()
        val term = query.trim()
        if (term.length < HistorySearch.MIN_REMOTE_QUERY_LENGTH) {
            remoteMatchIds = emptySet()
            searching = false
            return
        }
        searchJob = viewModelScope.launch {
            searching = true
            try {
                delay(SEARCH_DEBOUNCE_MS)
                remoteMatchIds = try {
                    backend.searchTranscripts(term)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    describe(error, "") // a lapsed session still routes the user to sign-in
                    emptySet()
                }
            } finally {
                if (isActive) searching = false // a newer search that replaced this one owns the flag
            }
        }
    }

    private suspend fun loadDeviceText(): Map<String, String> = withContext(Dispatchers.IO) {
        buildMap<String, String> {
            store.list(ownerId).forEach { record ->
                put(record.eventId, record.transcript)
                record.meetingId?.let { put(it, record.transcript) }
            }
        }
    }

    // ---- rename, edit, delete, export ------------------------------------------------------

    /** Runs an edit that changes stored data, reporting failures and refreshing the list afterwards. */
    private fun launchEdit(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            errorMessage = ""
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, failure)
            }
            refreshHistory()
        }
    }

    fun renameCurrent(newTitle: String) {
        val title = newTitle.trim()
        val meeting = currentMeeting
        val local = currentLocalRecord
        if (title.isEmpty() || (meeting == null && local == null)) return
        launchEdit("Unable to rename this recording.") {
            if (meeting != null) {
                backend.renameMeeting(meeting.meetingId, title)
                if (currentMeeting?.meetingId == meeting.meetingId) currentMeeting = meeting.copy(title = title)
                history = history.map { if (it.meetingId == meeting.meetingId) it.copy(title = title) else it }
            } else if (local != null) {
                val renamed = withContext(Dispatchers.IO) { store.rename(ownerId, local.eventId, title) }
                if (renamed && currentLocalRecord?.eventId == local.eventId) currentLocalRecord = local.copy(title = title)
                history = history.map { if (it.id == local.eventId) it.copy(title = title) else it }
            }
        }
    }

    /** Saves transcript corrections to the workspace or to the unsynced local record. */
    fun editLocalTranscript(newText: String) {
        val text = newText.trim()
        if (text.isEmpty()) return
        val meeting = currentMeeting
        if (meeting != null) {
            viewModelScope.launch {
                try {
                    backend.updateMeetingTranscript(meeting.meetingId, text)
                    if (currentMeeting?.meetingId == meeting.meetingId) {
                        currentMeeting = meeting.copy(transcript = text)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    errorMessage = describe(error, "Unable to save the corrected transcript.")
                }
            }
            return
        }
        val local = currentLocalRecord ?: return
        launchEdit("Unable to save the corrected transcript.") {
            val saved = withContext(Dispatchers.IO) {
                store.updateTranscript(ownerId, local.eventId, text)
            }
            if (saved) {
                if (currentLocalRecord?.eventId == local.eventId) {
                    currentLocalRecord = local.copy(transcript = text)
                }
            } else {
                errorMessage = "This transcript has already synced to your workspace."
            }
        }
    }

    fun renameSpeaker(speakerId: String, name: String) {
        val key = currentKey() ?: return
        val meeting = currentMeeting
        viewModelScope.launch {
            try {
                if (meeting != null) {
                    withContext(Dispatchers.IO) {
                        backend.setSpeakerDisplayName(meeting.meetingId, speakerId, name)
                    }
                }
                val updated = withContext(Dispatchers.IO) {
                    speakerAliasStore.set(key, speakerId, name)
                    speakerAliasStore.get(key)
                }
                if (currentKey() == key) speakerAliases = updated
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = "Speaker name was not saved. " + (error.message ?: "Please try again.")
            }
        }
    }

    fun deleteCurrent() {
        val meeting = currentMeeting
        val local = currentLocalRecord
        when {
            meeting != null -> deleteMeeting(meeting.meetingId, meeting.title, jobId = null)
            local != null -> deleteLocalRecord(local)
        }
    }

    fun deleteItem(item: RecordingItem) {
        val meetingId = item.meetingId
        when {
            item.isLocalOnly -> viewModelScope.launch {
                withContext(Dispatchers.IO) { store.find(ownerId, item.id) }?.let { deleteLocalRecord(it) }
            }
            meetingId != null -> deleteMeeting(meetingId, item.title, jobId = item.id)
            else -> launchEdit("Unable to remove this job.") {
                backend.deleteJob(item.id)
                // Removing a failed job never deletes the user's own recording; only the link goes.
                withContext(Dispatchers.IO) { audioLinks.unlink(AudioKeys.job(item.id)) }
            }
        }
    }

    private fun deleteMeeting(meetingId: String, title: String, jobId: String?) {
        launchEdit("Unable to delete this recording.") {
            backend.deleteMeeting(meetingId)
            if (currentMeeting?.meetingId == meetingId) closeDetail()
            val removedLocal = withContext(Dispatchers.IO) { store.deleteByMeetingId(ownerId, meetingId) }
            val keys = listOf(AudioKeys.meeting(meetingId)) +
                removedLocal.map { AudioKeys.event(it.eventId) } +
                listOfNotNull(jobId?.let(AudioKeys::job))
            purgeLocalCopies(keys, title)
            history = history.filterNot { it.meetingId == meetingId }
        }
    }

    private fun deleteLocalRecord(record: LocalMeetingRecord) {
        launchEdit("Unable to delete this transcript.") {
            if (currentLocalRecord?.eventId == record.eventId) closeDetail()
            withContext(Dispatchers.IO) { store.delete(ownerId, record.eventId) }
            purgeLocalCopies(listOf(AudioKeys.event(record.eventId)), record.title)
            history = history.filterNot { it.id == record.eventId }
        }
    }

    /** Removes speaker names and links for deleted transcripts, and audio that nothing else uses. */
    private suspend fun purgeLocalCopies(keys: List<String>, title: String?) = withContext(Dispatchers.IO) {
        keys.forEach(speakerAliasStore::clear)
        audioLinks.unlinkAndCollectOrphans(keys, title).forEach { name ->
            File(services.recordingsDir, name).takeIf { it.isFile }?.let { audio ->
                audio.delete()
                AudioEdits.sidecarFor(audio).delete() // trim/clip edits belong to the audio file
            }
        }
    }

    /** The open recording as shareable text; null when nothing is open. */
    fun exportDocument(): ExportDocument? =
        currentMeeting?.let { TranscriptExport.documentFor(it, speakerAliases, meetingNotes) }
            ?: currentLocalRecord?.let { TranscriptExport.documentFor(it) }

    // ---- cancelling shared-GPU jobs --------------------------------------------------------

    /** Stops the upload or wait that is in progress and cancels the job on the server if it exists. */
    fun cancelSharedGpuTranscription() {
        if (!cloudBusy) return
        val jobId = activeCloudJobId
        clearPendingCloudUploadKey()
        cloudRun?.cancel()
        cloudStatus = "Cancelling…"
        launchEdit("Unable to cancel the job.") {
            cloudStatus = if (jobId == null) {
                "Cancelled before the upload finished."
            } else {
                backend.cancelCloudJob(jobId)
                "Cancelled. Your original audio remains on this device."
            }
        }
    }

    /** Cancels a queued, uploading or processing job listed in My recordings. */
    fun cancelJob(item: RecordingItem) {
        launchEdit("Unable to cancel this job.") {
            val job = backend.cancelCloudJob(item.id)
            if (cloudJob?.jobId == item.id) {
                clearPendingCloudUploadKey()
                cloudRun?.cancel()
                cloudJob = job
                cloudStatus = "Cancelled. Your original audio remains on this device."
            }
        }
    }

    fun loadNotesTemplates() {
        if (notesTemplates.isNotEmpty()) return
        viewModelScope.launch {
            try {
                val loaded = backend.loadNotesTemplates()
                notesTemplates = loaded
                if (loaded.none { it.id == selectedNotesTemplateId }) {
                    selectedNotesTemplateId = loaded.firstOrNull {
                        it.isBuiltin && it.name.equals("General meeting", ignoreCase = true)
                    }?.id ?: loaded.firstOrNull()?.id ?: selectedNotesTemplateId
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Summary templates could not be loaded.")
            }
        }
    }

    fun createNotesTemplate(name: String, prompt: String, sectionNames: List<String>) {
        viewModelScope.launch {
            try {
                val template = backend.createNotesTemplate(name, prompt, sectionNames)
                notesTemplates = (notesTemplates + template).sortedBy { it.name.lowercase() }
                selectNotesTemplate(template.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Custom summary template could not be saved.")
            }
        }
    }

    fun selectNotesTemplate(templateId: String) {
        if (templateId == selectedNotesTemplateId) return
        selectedNotesTemplateId = templateId
        meetingNotes = null
        meetingNotesStatus = ""
        loadNotes()
    }

    // ---- meeting notes ---------------------------------------------------------------------

    fun updateNotesTone(value: String) {
        if (value !in setOf("professional", "concise", "warm", "executive")) return
        notesTone = value
        meetingNotes = null
        meetingNotesStatus = ""
    }

    fun updateNotesOutputLanguage(value: String) {
        if (value !in setOf("auto", "en", "hi", "zh", "ja", "ko")) return
        notesOutputLanguage = value
        meetingNotes = null
        meetingNotesStatus = ""
    }

    fun loadNotes(tone: String = notesTone, outputLanguage: String = notesOutputLanguage) {
        notesTone = tone
        notesOutputLanguage = outputLanguage
        runNotes(generate = false, tone = tone, outputLanguage = outputLanguage)
    }

    fun generateNotes(tone: String = notesTone, outputLanguage: String = notesOutputLanguage) {
        notesTone = tone
        notesOutputLanguage = outputLanguage
        runNotes(generate = true, tone = tone, outputLanguage = outputLanguage)
    }

    private fun notesProfileValue(payload: JSONObject, key: String, fallback: String): String =
        payload.optString(key).takeIf { it.isNotBlank() && it != "null" } ?: fallback

    private fun runNotes(generate: Boolean, tone: String, outputLanguage: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        if (notesBusy) return
        viewModelScope.launch {
            notesBusy = true
            errorMessage = ""
            meetingNotesStatus = if (generate) "Queuing meeting notes on your PC…" else "Checking saved meeting notes…"
            try {
                var response = if (generate) {
                    backend.generateMeetingNotes(
                        meetingId,
                        selectedNotesTemplateId,
                        regenerate = meetingNotes != null,
                        tone = tone,
                        outputLanguage = outputLanguage
                    )
                } else {
                    var latest = backend.getMeetingNotesStatus(
                        meetingId, selectedNotesTemplateId, tone, outputLanguage
                    )
                    // The API may enqueue automatic intelligence just after transcription commits.
                    // Wait for that durable job to appear, matching the Web client's status polling.
                    if (latest.optString("status") == "not_started") {
                        meetingNotesStatus = "Transcript ready. Waiting for automatic meeting intelligence…"
                        for (attempt in 0 until AUTO_NOTES_QUEUE_WAIT_ATTEMPTS) {
                            delay(2_500)
                            latest = backend.getMeetingNotesStatus(
                                meetingId, selectedNotesTemplateId, tone, outputLanguage
                            )
                            if (latest.optString("status") != "not_started") break
                        }
                    }
                    when (latest.optString("status")) {
                        "queued", "processing", "failed", "cancelled" -> latest
                        "succeeded" -> backend.getMeetingNotes(
                            meetingId,
                            notesProfileValue(latest, "template_id", selectedNotesTemplateId),
                            notesProfileValue(latest, "tone", tone),
                            notesProfileValue(latest, "output_language", outputLanguage)
                        )
                        else -> {
                            meetingNotesStatus = "Transcript ready. Waiting for automatic meeting intelligence processing…"
                            return@launch
                        }
                    }
                }

                var notes = response.optJSONObject("notes")
                if (notes != null) {
                    meetingNotes = notes
                    meetingNotesStatus = "Saved notes are available across Android and web."
                } else {
                    val jobId = response.optString("job_id").takeIf { it.isNotBlank() && it != "null" }
                    var jobStatus = response.optString("status")
                    if (jobStatus == "succeeded") {
                        notes = backend.getMeetingNotes(
                            meetingId,
                            notesProfileValue(response, "template_id", selectedNotesTemplateId),
                            notesProfileValue(response, "tone", tone),
                            notesProfileValue(response, "output_language", outputLanguage)
                        ).optJSONObject("notes")
                    } else if (jobStatus == "failed" || jobStatus == "cancelled") {
                        throw IOException(
                            response.optString("error_code").ifBlank {
                                if (jobStatus == "cancelled") "Meeting intelligence generation was cancelled."
                                else "Meeting intelligence generation failed."
                            }
                        )
                    } else if (jobId == null) {
                        throw IOException(
                            if (jobStatus == "not_started") "No saved notes exist yet. Generate notes to start."
                            else "The meeting-notes job was not returned by the server."
                        )
                    } else {
                        meetingNotesStatus = if (jobStatus == "queued") {
                            "Meeting notes are queued for your PC…"
                        } else {
                            "Your PC is generating meeting notes…"
                        }
                        for (attempt in 0 until NOTES_POLL_ATTEMPTS) {
                            delay(2_500)
                            response = backend.getMeetingNotesJob(meetingId, jobId)
                            jobStatus = response.optString("status")
                            when (jobStatus) {
                                "succeeded" -> {
                                    notes = backend.getMeetingNotes(
                                        meetingId,
                                        notesProfileValue(response, "template_id", selectedNotesTemplateId),
                                        notesProfileValue(response, "tone", tone),
                                        notesProfileValue(response, "output_language", outputLanguage)
                                    ).optJSONObject("notes")
                                    break
                                }
                                "failed" -> throw IOException(
                                    response.optString("error_code").ifBlank { "Meeting notes generation failed on the local PC." }
                                )
                                "queued" -> meetingNotesStatus = "Meeting notes are queued for your PC…"
                                "processing" -> meetingNotesStatus = "Your PC is generating meeting notes…"
                            }
                        }
                    }
                    meetingNotes = notes
                        ?: throw IOException("Meeting notes are still processing. Refresh this meeting to check again.")
                    meetingNotesStatus = "Notes saved to your shared workspace. They are available on web as well."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpException) {
                if (!generate && error.code == 404) {
                    meetingNotes = null
                    meetingNotesStatus = "No saved notes for this template yet. Generate notes to create one."
                    errorMessage = ""
                } else {
                    errorMessage = describe(error, "Meeting notes could not be loaded.")
                    meetingNotesStatus = ""
                }
            } catch (error: Exception) {
                errorMessage = describe(error, "Meeting notes could not be loaded.")
                meetingNotesStatus = ""
            } finally {
                notesBusy = false
            }
        }
    }

    private fun loadMeetingAnnotations(meetingId: String) {
        viewModelScope.launch {
            try {
                meetingMarks = backend.loadMeetingMarks(meetingId)
                humanNotes = backend.loadHumanNotes(meetingId)
                meetingFolders = backend.loadFolders()
                availableTags = backend.loadTags()
                meetingFolderId = backend.getMeetingFolder(meetingId)
                meetingTags = backend.loadMeetingTags(meetingId)
                remoteAudioClips = backend.loadMeetingAudioClips(meetingId)
                savedAudioClips = (audioEdits.clips + remoteAudioClips).distinctBy { it.id }.sortedBy { it.startMs }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // The transcript remains usable if optional annotations are unavailable.
                errorMessage = describe(error, "Meeting annotations could not be loaded.")
            }
        }
    }

    fun addCurrentBookmark() {
        val meetingId = currentMeeting?.meetingId ?: return
        val positionSeconds = playerState.value.positionMs.coerceAtLeast(0) / 1000.0
        viewModelScope.launch {
            try {
                val mark = backend.createMeetingMark(meetingId, positionSeconds)
                meetingMarks = (meetingMarks + mark).sortedBy { it.startSeconds }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Bookmark could not be saved.")
            }
        }
    }

    fun deleteMeetingBookmark(markId: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                backend.deleteMeetingMark(meetingId, markId)
                meetingMarks = meetingMarks.filterNot { it.id == markId }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Bookmark could not be deleted.")
            }
        }
    }

    fun addHumanNote(body: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        if (body.isBlank()) return
        val positionSeconds = playerState.value.takeIf { it.loaded }
            ?.let { it.positionMs.coerceAtLeast(0) / 1000.0 }
        viewModelScope.launch {
            try {
                val note = backend.createHumanNote(meetingId, body, positionSeconds)
                humanNotes = humanNotes + note
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Meeting note could not be saved.")
            }
        }
    }

    fun assignCurrentFolder(folderId: String?) {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                backend.setMeetingFolder(meetingId, folderId)
                meetingFolderId = folderId
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Folder assignment could not be saved.")
            }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            try {
                val folder = backend.createFolder(name)
                meetingFolders = (meetingFolders + folder).sortedBy { it.name.lowercase() }
                assignCurrentFolder(folder.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Folder could not be created.")
            }
        }
    }

    fun createTag(name: String) {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                val tag = backend.createTag(name)
                availableTags = (availableTags + tag).sortedBy { it.name.lowercase() }
                backend.assignMeetingTag(meetingId, tag.id)
                meetingTags = meetingTags + tag
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Tag could not be created.")
            }
        }
    }

    fun toggleMeetingTag(tag: WorkspaceTag) {
        val meetingId = currentMeeting?.meetingId ?: return
        viewModelScope.launch {
            try {
                if (meetingTags.any { it.id == tag.id }) {
                    backend.unassignMeetingTag(meetingId, tag.id)
                    meetingTags = meetingTags.filterNot { it.id == tag.id }
                } else {
                    backend.assignMeetingTag(meetingId, tag.id)
                    meetingTags = meetingTags + tag
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = describe(error, "Tag assignment could not be saved.")
            }
        }
    }

    // ---- My Actions -------------------------------------------------------------------------

    private fun applyLocalReminderPreferences(prefs: NotificationPrefs) {
        actionItems.forEach { ActionReminderWorker.schedule(appContext, it, prefs) }
    }

    fun refreshActions() {
        viewModelScope.launch {
            actionsLoading = true
            actionsError = ""
            try {
                actionItems = backend.loadActionItems()
                notificationPrefs?.let(::applyLocalReminderPreferences)
                    ?: actionItems.forEach { ActionReminderWorker.cancel(appContext, it.id) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionsError = describe(error, "Unable to load your actions.")
            } finally {
                actionsLoading = false
            }
        }
    }

    fun refreshPromiseDelivery(windowDays: Int = 90) {
        viewModelScope.launch {
            promiseDeliveryLoading = true
            promiseDeliveryError = ""
            try {
                promiseDeliveryReport = backend.loadPromiseDelivery(windowDays)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                promiseDeliveryError = describe(error, "Promise-to-delivery analytics could not be loaded.")
            } finally {
                promiseDeliveryLoading = false
            }
        }
    }

    fun refreshCommitments() {
        viewModelScope.launch {
            commitmentsLoading = true
            commitmentsError = ""
            try {
                commitments = backend.loadCommitments()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to load the commitment ledger.")
            } finally {
                commitmentsLoading = false
            }
        }
    }

    fun reviewCommitment(id: String, reviewState: String) {
        viewModelScope.launch {
            commitmentsError = ""
            try {
                val updated = backend.reviewCommitment(id, reviewState)
                commitments = commitments.map { if (it.id == updated.id) updated else it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to review this commitment.")
            }
        }
    }

    fun closeCommitment(id: String, evidence: String) {
        viewModelScope.launch {
            commitmentsError = ""
            try {
                val updated = backend.closeCommitment(id, evidence)
                commitments = commitments.map { if (it.id == updated.id) updated else it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to close this commitment.")
            }
        }
    }

    fun loadCarryForwardSuggestions(meetingId: String) {
        viewModelScope.launch {
            commitmentsError = ""
            try {
                carrySuggestions = backend.loadCarryForwardSuggestions(meetingId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to find carry-forward suggestions.")
                carrySuggestions = emptyList()
            }
        }
    }

    fun carryCommitment(id: String, meetingId: String) {
        viewModelScope.launch {
            commitmentsError = ""
            try {
                backend.carryForwardCommitment(id, meetingId)
                commitments = backend.loadCommitments()
                carrySuggestions = backend.loadCarryForwardSuggestions(meetingId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to carry this commitment forward.")
            }
        }
    }

    fun toggleCommitmentHistory(id: String) {
        if (expandedCommitmentId == id) {
            expandedCommitmentId = null
            return
        }
        expandedCommitmentId = id
        if (commitmentEvents.containsKey(id)) return
        viewModelScope.launch {
            try {
                val rows = backend.loadCommitmentEvents(id)
                commitmentEvents = commitmentEvents + (id to rows)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                commitmentsError = describe(error, "Unable to load commitment history.")
            }
        }
    }

    fun createActionItem(
        meetingId: String,
        text: String,
        assignee: String?,
        dueDate: String?
    ) {
        if (myActionsMutationBusy) return
        viewModelScope.launch {
            myActionsMutationBusy = true
            actionsError = ""
            try {
                val item = backend.createActionItem(
                    meetingId = meetingId,
                    text = text,
                    assignee = assignee,
                    dueDate = dueDate,
                    evidenceStartSeconds = null
                )
                actionItems = (actionItems + item).sortedWith(
                    compareBy<WorkspaceActionItem> { it.dueDate ?: "9999-12-31" }
                        .thenByDescending { it.createdAt }
                )
                notificationPrefs?.let { ActionReminderWorker.schedule(appContext, item, it) }
                    ?: ActionReminderWorker.cancel(appContext, item.id)
                refreshWorkflow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionsError = describe(error, "Unable to save this action.")
            } finally {
                myActionsMutationBusy = false
            }
        }
    }

    fun updateActionStatus(item: WorkspaceActionItem, status: String) {
        if (myActionsMutationBusy) return
        viewModelScope.launch {
            myActionsMutationBusy = true
            actionsError = ""
            try {
                val updated = backend.updateActionStatus(item.id, status)
                actionItems = actionItems.map { if (it.id == updated.id) updated else it }
                notificationPrefs?.let { ActionReminderWorker.schedule(appContext, updated, it) }
                    ?: ActionReminderWorker.cancel(appContext, updated.id)
                refreshWorkflow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionsError = describe(error, "Unable to update this action.")
            } finally {
                myActionsMutationBusy = false
            }
        }
    }

    fun deleteActionItem(item: WorkspaceActionItem) {
        if (myActionsMutationBusy) return
        viewModelScope.launch {
            myActionsMutationBusy = true
            actionsError = ""
            try {
                backend.deleteActionItem(item.id)
                actionItems = actionItems.filterNot { it.id == item.id }
                ActionReminderWorker.cancel(appContext, item.id)
                refreshWorkflow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                actionsError = describe(error, "Unable to delete this action.")
            } finally {
                myActionsMutationBusy = false
            }
        }
    }

    // ---- Phase 5: workflow approvals, audit/rollback, notifications, push ---------------------

    private inline fun workflowCall(fallback: String, crossinline block: suspend () -> Unit) {
        viewModelScope.launch {
            workflowError = ""
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                workflowError = describe(error, fallback)
            }
        }
    }

    fun refreshWorkflow() {
        viewModelScope.launch {
            workflowLoading = true
            workflowError = ""
            try {
                workflowSnapshot = backend.loadMyActions()
                notifications = backend.loadNotifications("unread")
                val prefs = backend.loadNotificationPrefs()
                notificationPrefs = prefs
                applyLocalReminderPreferences(prefs)
                // Keep the server-side subscription current (token rotation, reinstall).
                if (prefs.pushEnabled && PushRegistrar.isAvailable(appContext)) {
                    runCatching { PushRegistrar.enable(appContext, backend) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                workflowError = describe(error, "Unable to load workflow actions.")
            } finally {
                workflowLoading = false
            }
        }
    }

    fun decideApproval(approval: WorkflowApprovalRow, approve: Boolean, reason: String?) {
        if (myActionsMutationBusy || !Phase5Rules.canDecide(approval, Instant.now().toString())) return
        viewModelScope.launch {
            myActionsMutationBusy = true
            workflowError = ""
            try {
                backend.decideWorkflowApproval(approval.id, approve, reason)
                workflowNotice = if (approve) "Approved. The action is queued." else "Rejected. Nothing will run."
                workflowSnapshot = backend.loadMyActions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                workflowError = describe(error, "Unable to record your decision.")
            } finally {
                myActionsMutationBusy = false
            }
        }
    }

    fun openWorkflowHistory(action: WorkflowActionRow) = workflowCall("Unable to load history.") {
        val events = backend.loadWorkflowAudit(action.id)
        val attempts = backend.loadWorkflowAttempts(action.id)
        workflowHistory = WorkflowHistory(action, events, attempts)
    }

    fun closeWorkflowHistory() {
        workflowHistory = null
    }

    fun proposeRollback(action: WorkflowActionRow, reason: String) {
        if (myActionsMutationBusy || !Phase5Rules.canProposeRollback(action) ||
            !Phase5Rules.validRollbackReason(reason)
        ) return
        viewModelScope.launch {
            myActionsMutationBusy = true
            workflowError = ""
            try {
                // One key per user confirmation: a retry of the same tap reuses this idempotency key.
                val key = Phase5Rules.rollbackIdempotencyKey(action.id, rollbackNonce(action.id))
                backend.proposeWorkflowRollback(action.id, reason, key)
                rollbackNonces.remove(action.id)
                workflowNotice = "Rollback proposed. It runs only after you approve it."
                workflowHistory = null
                workflowSnapshot = backend.loadMyActions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                workflowError = describe(error, "Unable to propose a rollback.")
            } finally {
                myActionsMutationBusy = false
            }
        }
    }

    private val rollbackNonces = mutableMapOf<String, String>()

    /** Same nonce until the proposal succeeds, so a retried tap reuses the same idempotency key. */
    private fun rollbackNonce(actionId: String): String =
        rollbackNonces.getOrPut(actionId) { java.util.UUID.randomUUID().toString().take(12) }

    fun markNotificationRead(notification: AppNotification) =
        workflowCall("Unable to mark this notification as read.") {
            backend.setNotificationStatus(notification.id, "read")
            notifications = notifications.filterNot { it.id == notification.id }
        }

    fun dismissNotification(notification: AppNotification) =
        workflowCall("Unable to dismiss this notification.") {
            backend.setNotificationStatus(notification.id, "dismissed")
            notifications = notifications.filterNot { it.id == notification.id }
        }

    fun clearWorkflowNotice() {
        workflowNotice = ""
    }

    fun setReminderLeadDays(days: List<Int>) {
        val current = notificationPrefs ?: return
        if (days.isEmpty()) return
        workflowCall("Unable to save reminder settings.") {
            val saved = backend.saveNotificationPrefs(current.copy(reminderLeadDays = days))
            notificationPrefs = saved
            applyLocalReminderPreferences(saved)
        }
    }

    fun saveReminderPreferences(timezone: String, remindersEnabled: Boolean, leadDays: List<Int>) {
        val current = notificationPrefs ?: return
        val cleanTimezone = timezone.trim()
        val validTimezone = cleanTimezone in java.time.ZoneId.getAvailableZoneIds() ||
            cleanTimezone == "UTC"
        val allowedLeadDays = setOf(0, 1, 2, 3, 7)
        if (!validTimezone) {
            reminderPreferencesError = "Enter a valid IANA timezone, for example Asia/Kolkata."
            reminderPreferencesNotice = ""
            return
        }
        if (leadDays.isEmpty() || leadDays.any { it !in allowedLeadDays }) {
            reminderPreferencesError = "Choose one or more supported reminder lead times (due, 1, 2, 3 or 7 days)."
            reminderPreferencesNotice = ""
            return
        }
        if (reminderPreferencesSaving) return
        viewModelScope.launch {
            reminderPreferencesSaving = true
            reminderPreferencesError = ""
            reminderPreferencesNotice = ""
            try {
                val saved = backend.saveNotificationPrefs(
                    current.copy(
                        timezone = cleanTimezone,
                        remindersEnabled = remindersEnabled,
                        reminderLeadDays = leadDays.distinct().sortedDescending()
                    )
                )
                notificationPrefs = saved
                applyLocalReminderPreferences(saved)
                reminderPreferencesNotice = "Reminder preferences saved."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reminderPreferencesError = describe(error, "Unable to save reminder settings.")
            } finally {
                reminderPreferencesSaving = false
            }
        }
    }

    /** Enables or disables FCM push. The caller has already obtained the notification permission. */
    fun setPushEnabled(enabled: Boolean) {
        val current = notificationPrefs ?: return
        if (enabled && !PushRegistrar.isAvailable(appContext)) {
            workflowError = "Push notifications are not configured in this build."
            return
        }
        workflowCall("Unable to change push notifications.") {
            if (enabled) {
                PushRegistrar.enable(appContext, backend)
            } else {
                PushRegistrar.disable(appContext, backend)
            }
            val saved = backend.saveNotificationPrefs(
                current.copy(pushEnabled = enabled)
            )
            notificationPrefs = saved
            applyLocalReminderPreferences(saved)
            workflowNotice = if (enabled) "Push reminders are on for this device." else "Push reminders are off."
        }
    }

    private fun describe(error: Throwable, fallback: String): String {
        if (error is SessionExpiredException) requiresSignIn = true
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }

    companion object {
        private val ACTIVE_JOB_STATUSES = setOf("queued", "processing", "upload_pending")
        private const val MAX_CLOUD_WAIT_MS = 45L * 60L * 1000L
        private const val MAX_POLL_FAILURES = 5
        private const val NOTES_POLL_ATTEMPTS = 180
        private const val AUTO_NOTES_QUEUE_WAIT_ATTEMPTS = 12
        private const val SEARCH_DEBOUNCE_MS = 350L

        fun factory(ownerId: String) = viewModelFactory {
            initializer { MeetingViewModel(this[APPLICATION_KEY] as Application, ownerId) }
        }
    }
}
