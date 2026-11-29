package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray

/** One row of "My recordings": a transcription job, a synced meeting, or a transcript only on this device. */
data class RecordingItem(
    val id: String,
    val title: String,
    val status: String,
    val source: String,
    val createdAt: String,
    val meetingId: String?,
    val transcriptId: String?,
    val errorCode: String? = null,
    val isLocalOnly: Boolean = false
)

data class CloudJob(
    val jobId: String,
    val status: String,
    val meetingId: String?,
    val transcriptId: String?,
    val errorCode: String?
)

data class MeetingDetail(
    val meetingId: String,
    val title: String,
    val source: String,
    val transcript: String,
    val language: String?,
    val model: String?,
    val segments: JSONArray,
    val speakers: JSONArray,
    val createdAt: String
)
 
/** Owner-scoped action surfaced in the cross-meeting My Actions workspace. */
data class WorkspaceActionItem(
    val id: String,
    val meetingId: String,
    val text: String,
    val assignee: String?,
    val dueDate: String?,
    val status: String,
    val evidenceStartSeconds: Double?,
    val createdAt: String,
    val completedAt: String?
)

data class WorkspaceMeetingMark(
    val id: String,
    val meetingId: String,
    val startSeconds: Double,
    val kind: String,
    val label: String?,
    val note: String?
)

data class WorkspaceHumanNote(
    val id: String,
    val meetingId: String,
    val startSeconds: Double?,
    val body: String,
    val createdAt: String
)

data class WorkspaceFolder(
    val id: String,
    val name: String
)

data class WorkspaceTag(
    val id: String,
    val name: String,
    val color: String?
)

data class WorkspaceNotesTemplate(
    val id: String,
    val name: String,
    val description: String,
    val isBuiltin: Boolean
)
