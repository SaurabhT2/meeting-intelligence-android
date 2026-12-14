package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class WorkspaceDestination(
    val label: String,
    val tab: WorkspaceTab,
    val actionPanel: String? = null
)

/** Persistent command centre: navigation stays attached to the ask affordance on every screen. */
@Composable
internal fun WorkspaceCommandBar(
    backend: WorkspaceBackend,
    onNavigate: (WorkspaceTab, String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var answerDetail by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showAnswer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submitQuestion() {
        val cleanQuestion = question.trim()
        if (cleanQuestion.length < 3 || busy) return
        scope.launch {
            busy = true
            error = ""
            answer = ""
            answerDetail = ""
            try {
                val result = backend.askMeetings(cleanQuestion)
                answer = result.optString("answer").ifBlank { "The assistant returned an empty answer." }
                val citations = result.optJSONArray("citations")?.length() ?: 0
                val confidence = result.optString("confidence").takeIf { it.isNotBlank() && it != "null" }
                answerDetail = buildList {
                    if (citations > 0) add("$citations meeting citations")
                    if (confidence != null) add("$confidence confidence")
                }.joinToString(" · ")
                showAnswer = true
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to ask your workspace."
            } finally {
                busy = false
            }
        }
    }
    // Keep the same three navigation groups as Web. Native-only Ask and Specialist Agents
    // remain in Intelligence because they are workspace capabilities, not configuration.
    val destinationGroups = listOf(
        "Workspace" to listOf(
            WorkspaceDestination("Home", WorkspaceTab.OVERVIEW),
            WorkspaceDestination("New meeting", WorkspaceTab.TRANSCRIBE),
            WorkspaceDestination("Prior meetings", WorkspaceTab.HISTORY)
        ),
        "Intelligence" to listOf(
            WorkspaceDestination("Actions", WorkspaceTab.ACTIONS, "tasks"),
            WorkspaceDestination("Workflow approvals", WorkspaceTab.ACTIONS, "workflow"),
            WorkspaceDestination("Commitments", WorkspaceTab.ACTIONS, "ledger"),
            WorkspaceDestination("Delivery", WorkspaceTab.ACTIONS, "delivery"),
            WorkspaceDestination("Insights", WorkspaceTab.MEMORY),
            WorkspaceDestination("Locations", WorkspaceTab.LOCATION),
            WorkspaceDestination("Ask your workspace", WorkspaceTab.ASK),
            WorkspaceDestination("Specialist agents", WorkspaceTab.AGENTS)
        ),
        "Configuration" to listOf(
            WorkspaceDestination("Integrations", WorkspaceTab.INTEGRATIONS),
            WorkspaceDestination("Profile", WorkspaceTab.PROFILE),
            WorkspaceDestination("Privacy", WorkspaceTab.PRIVACY)
        )
    )

    if (showAnswer) {
        AlertDialog(
            onDismissRequest = { showAnswer = false },
            title = { Text("Workspace answer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(answer)
                    if (answerDetail.isNotBlank()) Text(answerDetail, color = Muted)
                }
            },
            confirmButton = { TextButton(onClick = { showAnswer = false }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = {
                    showAnswer = false
                    onNavigate(WorkspaceTab.ASK, null)
                }) { Text("Open Ask") }
            }
        )
    }

    Surface(color = Color.White, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(1000); error = "" },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitQuestion() }),
                    placeholder = { Text("Ask anything about your meetings…") },
                    leadingIcon = {
                        androidx.compose.foundation.layout.Box {
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Default.Menu, contentDescription = "Open workspace navigation", tint = Ink)
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                destinationGroups.forEach { (section, destinations) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                section.uppercase(),
                                                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                                color = Muted
                                            )
                                        },
                                        enabled = false,
                                        onClick = {}
                                    )
                                    destinations.forEach { destination ->
                                        DropdownMenuItem(
                                            text = { Text(destination.label) },
                                            onClick = {
                                                expanded = false
                                                onNavigate(destination.tab, destination.actionPanel)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = ::submitQuestion,
                            enabled = question.trim().length >= 3 && !busy
                        ) {
                            if (busy) CircularProgressIndicator(modifier = Modifier.padding(2.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.ArrowForward, contentDescription = "Ask")
                        }
                    }
                )
            }
            if (error.isNotBlank()) Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }
    }
}
