package com.saurabhtiwari.voicetranscriber

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun AskMeetingsContent(backend: WorkspaceBackend) {
    var question by remember { mutableStateOf("") }
    var meetingId by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var savedAnswers by remember { mutableStateOf(org.json.JSONArray()) }
    var savedAnswersBusy by remember { mutableStateOf(false) }
    var savedAnswersError by remember { mutableStateOf("") }
    var assistantEnabled by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(backend) {
        assistantEnabled = try {
            backend.loadFeatureFlags().meetingAssistant
        } catch (_: Exception) {
            false
        }
        savedAnswersBusy = true
        try {
            savedAnswers = backend.listSavedAssistantAnswers()
        } catch (failure: Exception) {
            savedAnswersError = failure.message ?: "Unable to load saved answers."
        } finally {
            savedAnswersBusy = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Ask your meetings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Get source-grounded answers across up to 20 permitted meeting candidates. Add a meeting ID to limit the question to one meeting.",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted
        )
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Your question") },
            placeholder = { Text("What decisions did we make about the launch?") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5
        )
        OutlinedTextField(
            value = meetingId,
            onValueChange = { meetingId = it },
            label = { Text("Meeting ID (optional)") },
            placeholder = { Text("Ask across all meetings if blank") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    error = ""
                    answer = null
                    saved = false
                    try {
                        answer = backend.askMeetings(question, meetingId.trim().ifBlank { null })
                    } catch (failure: Exception) {
                        error = failure.message ?: "Unable to ask your meetings."
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = assistantEnabled && !busy && question.trim().length >= 3,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else androidx.compose.material3.Icon(Icons.Default.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text(if (busy) "Searching meetings…" else "Ask meetings")
        }
        if (!assistantEnabled) {
            Text("Meeting assistant is disabled by the current release configuration.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (error.isNotBlank()) InfoMessage(error, Color(0xFFFFEEEE), Color(0xFFB33C46))
        answer?.let { response ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Answer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(response.optString("answer"))
                    Text(
                        if (response.optBoolean("abstained")) "Insufficient evidence" else
                            "Confidence: " + response.optString("confidence", "low"),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted
                    )
                    AssistantInsights(response)
                    val citations = response.optJSONArray("citations") ?: org.json.JSONArray()
                    if (citations.length() > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    try {
                                        backend.saveAssistantAnswer(question, response)
                                        saved = true
                                        savedAnswers = backend.listSavedAssistantAnswers()
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "Unable to save this answer."
                                    }
                                }
                            },
                            enabled = !saved
                        ) {
                            Text(if (saved) "Saved to workspace" else "Save answer")
                        }
                    }
                    for (index in 0 until citations.length()) {
                        val citation = citations.optJSONObject(index) ?: continue
                        Card(colors = CardDefaults.cardColors(containerColor = BlueTint)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(citation.optString("title", "Meeting evidence"), fontWeight = FontWeight.SemiBold)
                                Text("“" + citation.optString("quote") + "”", style = MaterialTheme.typography.bodySmall)
                                val seconds = citation.optDouble("start_seconds", Double.NaN)
                                if (!seconds.isNaN()) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            try {
                                                val audio = backend.getMeetingAudioDownload(citation.getString("meeting_id"))
                                                val url = audio.getString("url") + "#t=" + seconds.toInt()
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            } catch (failure: Exception) {
                                                error = failure.message ?: "Unable to open source audio."
                                            }
                                        }
                                    }) {
                                        androidx.compose.material3.Icon(Icons.Default.PlayArrow, null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Play source at ${seconds.toInt()}s")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Saved answers",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                savedAnswersBusy = true
                                savedAnswersError = ""
                                try {
                                    savedAnswers = backend.listSavedAssistantAnswers()
                                } catch (failure: Exception) {
                                    savedAnswersError = failure.message ?: "Unable to refresh saved answers."
                                } finally {
                                    savedAnswersBusy = false
                                }
                            }
                        },
                        enabled = !savedAnswersBusy
                    ) {
                        if (savedAnswersBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("Refresh")
                    }
                }
                if (savedAnswersError.isNotBlank()) {
                    InfoMessage(savedAnswersError, Color(0xFFFFEEEE), Color(0xFFB33C46))
                }
                if (!savedAnswersBusy && savedAnswers.length() == 0) {
                    Text("No saved answers yet.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                for (index in 0 until savedAnswers.length()) {
                    val item = savedAnswers.optJSONObject(index) ?: continue
                    val answerId = item.optString("id")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.optString("title", "Saved answer"), fontWeight = FontWeight.SemiBold)
                        Text(item.optString("question"), style = MaterialTheme.typography.labelMedium, color = Muted)
                        Text(item.optString("answer"), style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.optString("confidence", "low") + " confidence",
                                style = MaterialTheme.typography.labelSmall,
                                color = Muted
                            )
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            backend.deleteSavedAssistantAnswer(answerId)
                                            savedAnswers = backend.listSavedAssistantAnswers()
                                        } catch (failure: Exception) {
                                            savedAnswersError = failure.message ?: "Unable to delete saved answer."
                                        }
                                    }
                                }
                            ) {
                                Text("Delete")
                            }
                        }
                    }
                    if (index < savedAnswers.length() - 1) {
                        androidx.compose.material3.HorizontalDivider()
                    }
                }
            }
        }
    }
}
