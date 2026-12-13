package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SpecialistAgentsContent(vm: MeetingViewModel) {
    var selectedAgent by remember { mutableStateOf("briefing") }
    var question by remember {
        mutableStateOf("Prepare a concise weekly briefing of priorities, open commitments and risks.")
    }
    var meetingId by remember { mutableStateOf("") }
    var entityId by remember { mutableStateOf("") }
    var createProposal by remember { mutableStateOf(false) }
    var agentMenuExpanded by remember { mutableStateOf(false) }
    var meetingMenuExpanded by remember { mutableStateOf(false) }

    val proposalAgents = setOf("follow-up", "workflow", "escalation", "commitment")
    val canCreateProposal = selectedAgent in proposalAgents
    val selectedDescriptor = vm.specialistAgents.firstOrNull { it.name == selectedAgent }
    val availableMeetings = vm.history.filter { it.status == "succeeded" && !it.meetingId.isNullOrBlank() }

    LaunchedEffect(Unit) {
        if (vm.specialistAgents.isEmpty()) vm.refreshSpecialistAgents()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Specialist Agents", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Run evidence-grounded specialists over your permitted meeting and executive-memory records. The API owns retrieval, execution and audit history.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Specialist", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { agentMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("\${selectedAgent.replace('-', ' ').replaceFirstChar { it.uppercase() }} Agent")
                }
                DropdownMenu(
                    expanded = agentMenuExpanded,
                    onDismissRequest = { agentMenuExpanded = false }
                ) {
                    vm.specialistAgents.forEach { agent ->
                        DropdownMenuItem(
                            text = { Text("\${agent.name.replace('-', ' ').replaceFirstChar { it.uppercase() }} Agent") },
                            onClick = {
                                selectedAgent = agent.name
                                if (agent.name !in proposalAgents) createProposal = false
                                agentMenuExpanded = false
                            }
                        )
                    }
                }
                if (selectedDescriptor != null) {
                    Text(selectedDescriptor.description, style = MaterialTheme.typography.bodySmall)
                    Text(selectedDescriptor.autonomy, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (vm.specialistAgentsLoading) {
                    CircularProgressIndicator()
                } else if (vm.specialistAgentError.isNotBlank()) {
                    Text(vm.specialistAgentError, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = vm::refreshSpecialistAgents) { Text("Retry") }
                } else {
                    Text("Agent directory is not available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Evidence scope", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { meetingMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    val selectedMeeting = availableMeetings.firstOrNull { it.meetingId == meetingId }
                    Text(selectedMeeting?.title ?: "All permitted records")
                }
                DropdownMenu(
                    expanded = meetingMenuExpanded,
                    onDismissRequest = { meetingMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("All relevant permitted records") },
                        onClick = { meetingId = ""; meetingMenuExpanded = false }
                    )
                    availableMeetings.forEach { meeting ->
                        DropdownMenuItem(
                            text = { Text(meeting.title) },
                            onClick = { meetingId = meeting.meetingId.orEmpty(); meetingMenuExpanded = false }
                        )
                    }
                }
                OutlinedTextField(
                    value = entityId,
                    onValueChange = { entityId = it },
                    label = { Text("Optional account / project entity ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Text(
                    "The agent can only retrieve records available to your signed-in account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Instruction", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("What should the agent do?") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    minLines = 4
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = createProposal,
                        onCheckedChange = { createProposal = it },
                        enabled = canCreateProposal
                    )
                    Text("Create an internal draft for approval", style = MaterialTheme.typography.bodySmall)
                }
                if (createProposal && canCreateProposal) {
                    Text(
                        "The draft is saved to My Actions for explicit approval. It is not sent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Button(
                    onClick = {
                        vm.runSpecialistAgent(
                            name = selectedAgent,
                            question = question,
                            meetingId = meetingId.ifBlank { null },
                            entityId = entityId.ifBlank { null },
                            createProposal = createProposal
                        )
                    },
                    enabled = !vm.specialistAgentBusy &&
                        selectedDescriptor != null &&
                        question.trim().length >= 3,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (vm.specialistAgentBusy) {
                        CircularProgressIndicator()
                    } else {
                        Text("Run agent")
                    }
                }
                if (vm.specialistAgentError.isNotBlank()) {
                    Text(vm.specialistAgentError, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        vm.specialistAgentResult?.let { result ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("\${result.agent.replace('-', ' ').replaceFirstChar { it.uppercase() }} Agent result",
                        style = MaterialTheme.typography.titleMedium)
                    Text(result.status.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(result.answer, style = MaterialTheme.typography.bodyMedium)
                    result.confidence?.let {
                        Text("Confidence: \${it}", style = MaterialTheme.typography.labelSmall)
                    }
                    result.proposedAction?.let { proposal ->
                        Text("Draft saved for explicit approval", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Text(proposal.draft, style = MaterialTheme.typography.bodyMedium)
                        Text("Approval status: \${proposal.status.replace('_', ' ')}",
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Evidence citations", style = MaterialTheme.typography.titleMedium)
                    if (result.citations.isEmpty()) {
                        Text("No relevant evidence citations were available.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        result.citations.forEach { citation ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(citation.title, style = MaterialTheme.typography.titleSmall)
                                Text("“\${citation.quote}”", style = MaterialTheme.typography.bodySmall)
                                val source = citation.meetingId ?: "Executive memory"
                                val time = citation.startSeconds?.let {
                                    " · \${it.toInt() / 60}:\${(it.toInt() % 60).toString().padStart(2, '0')}"
                                }.orEmpty()
                                Text(source + time, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
