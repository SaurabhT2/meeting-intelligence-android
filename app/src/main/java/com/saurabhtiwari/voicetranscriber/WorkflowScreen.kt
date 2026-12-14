package com.saurabhtiwari.voicetranscriber

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.Instant

/** Actions tab: personal tasks (existing) and the Phase 5 workflow panel behind a simple switch. */
@Composable
internal fun ActionsTabContent(vm: MeetingViewModel) {
    val selectedPanel = vm.actionsPanel
    val snapshot = vm.workflowSnapshot
    val pending = snapshot?.pendingApprovals?.size ?: 0
    var rejecting by remember { mutableStateOf<WorkflowApprovalRow?>(null) }
    var rollingBack by remember { mutableStateOf<WorkflowActionRow?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = selectedPanel == "tasks", onClick = { vm.actionsPanel = "tasks"; vm.refreshActions(); vm.refreshWorkflow() }, label = { Text("Tasks") })
            FilterChip(
                selected = selectedPanel == "workflow",
                onClick = { vm.actionsPanel = "workflow"; vm.refreshWorkflow() },
                label = { Text(if (pending > 0) "Workflow ($pending)" else "Workflow") }
            )
            FilterChip(
                selected = selectedPanel == "ledger",
                onClick = { vm.actionsPanel = "ledger"; vm.refreshCommitments() },
                label = { Text("Commitment Ledger") }
            )
            FilterChip(
                selected = selectedPanel == "delivery",
                onClick = { vm.actionsPanel = "delivery" },
                label = { Text("Delivery") }
            )
        }
        if (selectedPanel == "tasks") {
            snapshot?.let { SummaryCard(it.summary) }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (snapshot?.pendingApprovals?.isNotEmpty() == true) {
                    Text("Needs your approval", style = MaterialTheme.typography.titleSmall)
                    snapshot.pendingApprovals.forEach { approval ->
                        ApprovalCard(
                            approval = approval,
                            busy = vm.myActionsMutationBusy,
                            onApprove = { vm.decideApproval(approval, true, null) },
                            onReject = { rejecting = approval }
                        )
                    }
                }
                snapshot?.workflowActions?.count { it.status == "approved" }?.takeIf { it > 0 }?.let { count ->
                    Text(
                        "$count approved workflow action(s) are waiting for the workflow worker.",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                val highlights = snapshot?.workflowActions.orEmpty().filter {
                    (it.status == "succeeded" && it.resultDraft != null) || it.status == "rolled_back"
                }
                if (highlights.isNotEmpty()) {
                    Text("Workflow updates", style = MaterialTheme.typography.titleSmall)
                    highlights.forEach { action ->
                        ActionCard(
                            action = action,
                            mutationBusy = vm.myActionsMutationBusy,
                            onHistory = { vm.openWorkflowHistory(action) },
                            onRollback = { rollingBack = action }
                        )
                    }
                }
                if (vm.notifications.isNotEmpty()) {
                    Text("Reminders", style = MaterialTheme.typography.titleSmall)
                    vm.notifications.forEach { notification ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(notification.title, style = MaterialTheme.typography.titleSmall)
                                if (notification.body.isNotBlank()) Text(notification.body)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { vm.markNotificationRead(notification) }) { Text("Mark read") }
                                    TextButton(onClick = { vm.dismissNotification(notification) }) { Text("Dismiss") }
                                }
                            }
                        }
                    }
                }
            }
        }
        when (selectedPanel) {
            "workflow" -> WorkflowContent(vm)
            "ledger" -> CommitmentLedgerContent(vm)
            "delivery" -> PromiseDeliveryContent(vm)
            else -> ActionsContent(
                actions = vm.actionItems,
                meetings = vm.history,
                loading = vm.actionsLoading,
                mutationBusy = vm.myActionsMutationBusy,
                error = vm.actionsError,
                onRefresh = { vm.refreshActions(); vm.refreshWorkflow() },
                onCreate = vm::createActionItem,
                onStatusChange = vm::updateActionStatus,
                onDelete = vm::deleteActionItem,
                modifier = Modifier.weight(1f)
            )
        }
    }
    rejecting?.let { approval ->
        ReasonDialog(
            title = "Reject this action?",
            hint = "Reason (optional)",
            confirmLabel = "Reject",
            minLength = 0,
            busy = vm.myActionsMutationBusy,
            onDismiss = { rejecting = null },
            onConfirm = { reason ->
                vm.decideApproval(approval, false, reason)
                rejecting = null
            }
        )
    }
    rollingBack?.let { action ->
        ReasonDialog(
            title = "Propose rollback?",
            hint = "Why should this be undone? (required)",
            confirmLabel = "Propose",
            minLength = Phase5Rules.MIN_REASON_LENGTH,
            busy = vm.myActionsMutationBusy,
            onDismiss = { rollingBack = null },
            onConfirm = { reason ->
                vm.proposeRollback(action, reason)
                rollingBack = null
            }
        )
    }
    if (selectedPanel == "tasks") {
        vm.workflowHistory?.let { history ->
            HistoryDialog(
                history = history,
                onClose = vm::closeWorkflowHistory,
                onRollback = {
                    vm.closeWorkflowHistory()
                    rollingBack = history.action
                }
            )
        }
    }
}

@Composable
private fun WorkflowContent(vm: MeetingViewModel) {
    val snapshot = vm.workflowSnapshot
    var rejecting by remember { mutableStateOf<WorkflowApprovalRow?>(null) }
    var rollingBack by remember { mutableStateOf<WorkflowActionRow?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Approvals and workflow", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::refreshWorkflow, enabled = !vm.workflowLoading) {
                    Text(if (vm.workflowLoading) "Loading…" else "Refresh")
                }
            }
        }
        if (vm.workflowError.isNotBlank()) {
            item { Text(vm.workflowError, color = MaterialTheme.colorScheme.error) }
        }
        if (vm.workflowNotice.isNotBlank()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(vm.workflowNotice, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::clearWorkflowNotice) { Text("OK") }
                }
            }
        }
        snapshot?.let { data ->
            item { SummaryCard(data.summary) }

            if (data.pendingApprovals.isNotEmpty()) {
                item { Text("Needs your approval", style = MaterialTheme.typography.titleSmall) }
                items(data.pendingApprovals, key = { it.id }) { approval ->
                    ApprovalCard(
                        approval = approval,
                        busy = vm.myActionsMutationBusy,
                        onApprove = { vm.decideApproval(approval, true, null) },
                        onReject = { rejecting = approval }
                    )
                }
            }

            item { Text("Workflow actions", style = MaterialTheme.typography.titleSmall) }
            if (data.workflowActions.isEmpty()) {
                item { Text("No workflow actions yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(data.workflowActions, key = { it.id }) { action ->
                ActionCard(
                    action = action,
                    mutationBusy = vm.myActionsMutationBusy,
                    onHistory = { vm.openWorkflowHistory(action) },
                    onRollback = { rollingBack = action }
                )
            }
        }
        if (snapshot == null && !vm.workflowLoading && vm.workflowError.isBlank()) {
            item { Text("Nothing to show yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        if (vm.notifications.isNotEmpty()) {
            item { Text("Reminders", style = MaterialTheme.typography.titleSmall) }
            items(vm.notifications, key = { it.id }) { notification ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(notification.title, style = MaterialTheme.typography.titleSmall)
                        if (notification.body.isNotBlank()) Text(notification.body)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.markNotificationRead(notification) }) { Text("Mark read") }
                            TextButton(onClick = { vm.dismissNotification(notification) }) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        item { ReminderSettingsCard(vm) }
        item { Row(Modifier.padding(bottom = 24.dp)) {} }
    }

    rejecting?.let { approval ->
        ReasonDialog(
            title = "Reject this action?",
            hint = "Reason (optional)",
            confirmLabel = "Reject",
            minLength = 0,
            onDismiss = { rejecting = null },
            onConfirm = { reason ->
                vm.decideApproval(approval, false, reason)
                rejecting = null
            }
        )
    }
    rollingBack?.let { action ->
        ReasonDialog(
            title = "Propose rollback?",
            hint = "Why should this be undone? (required)",
            confirmLabel = "Propose",
            minLength = Phase5Rules.MIN_REASON_LENGTH,
            onDismiss = { rollingBack = null },
            onConfirm = { reason ->
                vm.proposeRollback(action, reason)
                rollingBack = null
            }
        )
    }
    vm.workflowHistory?.let { history ->
        HistoryDialog(
            history = history,
            onClose = vm::closeWorkflowHistory,
            onRollback = {
                vm.closeWorkflowHistory()
                rollingBack = history.action
            }
        )
    }
}

@Composable
private fun SummaryCard(summary: MyActionsSummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${summary.openCommitments} open commitments", style = MaterialTheme.typography.titleSmall)
            Text(
                "Overdue ${summary.overdue} · Today ${summary.dueToday} · This week ${summary.dueSoon} · " +
                    "Later ${summary.dueLater} · No date ${summary.unscheduled}",
                style = MaterialTheme.typography.bodySmall
            )
            Text("${summary.pendingApprovals} awaiting approval", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ApprovalCard(
    approval: WorkflowApprovalRow,
    busy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val canDecide = Phase5Rules.canDecide(approval, Instant.now().toString())
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val action = approval.action
            Text(action?.actionType?.replace('_', ' ') ?: "Agent proposal", style = MaterialTheme.typography.titleSmall)
            if (action?.draft != null) {
                Text(action.draft, style = MaterialTheme.typography.bodyMedium)
            } else if (action != null) {
                Text("Destination: ${action.destination.replace('_', ' ')}", style = MaterialTheme.typography.bodySmall)
            }
            if (action != null && action.evidenceCount > 0) {
                Text("${action.evidenceCount} evidence references", style = MaterialTheme.typography.labelSmall)
            }
            approval.expiresAt?.let { Text("Expires $it", style = MaterialTheme.typography.bodySmall) }
            if (approval.action == null) {
                Text(
                    "Action details are unavailable. Approval is disabled.",
                    color = MaterialTheme.colorScheme.error
                )
            } else if (canDecide) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onApprove, enabled = !busy) { Text("Approve") }
                    OutlinedButton(onClick = onReject, enabled = !busy) { Text("Reject") }
                }
            } else {
                Text("This approval has expired.", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun ActionCard(
    action: WorkflowActionRow,
    mutationBusy: Boolean,
    onHistory: () -> Unit,
    onRollback: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(action.summary, style = MaterialTheme.typography.titleSmall)
            Text(Phase5Rules.statusLabel(action.status), style = MaterialTheme.typography.bodySmall)
            if (action.status == "failed") {
                val detail = action.failureMessage ?: action.failureCode
                if (detail != null) Text(detail, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (action.status == "succeeded" && action.resultDraft != null) {
                Text("Agent draft ready for review", style = MaterialTheme.typography.labelMedium)
                Text(action.resultDraft, style = MaterialTheme.typography.bodyMedium)
                Text("${action.actionType} · No external message was sent", style = MaterialTheme.typography.labelSmall)
            }
            if (action.status == "rolled_back") {
                Text("Follow-up draft revoked", style = MaterialTheme.typography.labelMedium)
                Text(action.rollbackReason ?: "No reason recorded", style = MaterialTheme.typography.bodySmall)
                Text("Internal draft retained in audit history; no external message was sent.", style = MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onHistory, enabled = !mutationBusy) { Text("History") }
                if (Phase5Rules.canProposeRollback(action)) {
                    TextButton(onClick = onRollback, enabled = !mutationBusy) { Text("Propose rollback") }
                }
            }
        }
    }
}

@Composable
private fun ReasonDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    minLength: Int,
    busy: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    val valid = reason.trim().length >= minLength && reason.trim().length <= Phase5Rules.MAX_REASON_LENGTH
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it.take(Phase5Rules.MAX_REASON_LENGTH) },
                label = { Text(hint) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason) }, enabled = valid && !busy) {
                Text(if (busy) "Working…" else confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
private fun HistoryDialog(history: WorkflowHistory, onClose: () -> Unit, onRollback: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(history.action.summary) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Text("Attempts", style = MaterialTheme.typography.titleSmall) }
                if (history.attempts.isEmpty()) item { Text("No execution attempts.") }
                items(history.attempts) { attempt ->
                    Text(
                        "#${attempt.attemptNumber} ${attempt.status.replace('_', ' ')}" +
                            (attempt.errorCode?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                item { Text("Audit trail", style = MaterialTheme.typography.titleSmall) }
                if (history.events.isEmpty()) item { Text("No audit events.") }
                items(history.events) { event ->
                    Text(
                        "${event.createdAt.take(16).replace('T', ' ')} · ${event.eventType} (${event.actorType})" +
                            (event.detail?.let { " — $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            if (Phase5Rules.canProposeRollback(history.action)) {
                TextButton(onClick = onRollback) { Text("Roll back…") }
            } else {
                TextButton(onClick = onClose) { Text("Close") }
            }
        },
        dismissButton = {
            if (Phase5Rules.canProposeRollback(history.action)) TextButton(onClick = onClose) { Text("Close") }
        }
    )
}

@Composable
internal fun ReminderSettingsCard(vm: MeetingViewModel) {
    val prefs = vm.notificationPrefs ?: return
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setPushEnabled(true)
    }
    val context = LocalContext.current
    var timezone by remember(prefs.timezone) { mutableStateOf(prefs.timezone) }
    var remindersEnabled by remember(prefs.remindersEnabled) { mutableStateOf(prefs.remindersEnabled) }
    var leadDays by remember(prefs.reminderLeadDays) { mutableStateOf(prefs.reminderLeadDays.toSet()) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reminders", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = timezone,
                onValueChange = { timezone = it },
                label = { Text("Timezone (IANA)") },
                placeholder = { Text("Asia/Kolkata") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Enable in-app due-date reminders", modifier = Modifier.weight(1f))
                Switch(
                    checked = remindersEnabled,
                    onCheckedChange = { remindersEnabled = it }
                )
            }
            Text("Remind before due date (days)", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 1, 2, 3, 7).forEach { day ->
                    FilterChip(
                        selected = day in leadDays,
                        onClick = {
                            leadDays = if (day in leadDays) leadDays - day else leadDays + day
                        },
                        label = { Text(if (day == 0) "Due" else day.toString() + "d") },
                        enabled = remindersEnabled
                    )
                }
            }
            Button(
                onClick = { vm.saveReminderPreferences(timezone, remindersEnabled, leadDays.toList()) },
                enabled = !vm.reminderPreferencesSaving && timezone.isNotBlank() && leadDays.isNotEmpty() &&
                    (timezone != prefs.timezone || remindersEnabled != prefs.remindersEnabled ||
                        leadDays != prefs.reminderLeadDays.toSet())
            ) {
                if (vm.reminderPreferencesSaving) {
                    androidx.compose.material3.CircularProgressIndicator()
                } else {
                    Text("Save reminder preferences")
                }
            }
            if (vm.reminderPreferencesError.isNotBlank()) {
                Text(vm.reminderPreferencesError, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (vm.reminderPreferencesNotice.isNotBlank()) {
                Text(vm.reminderPreferencesNotice, color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Push reminders on this device")
                    if (!vm.pushAvailable) {
                        Text(
                            "Not available in this build (push is not configured).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = prefs.pushEnabled,
                    enabled = vm.pushAvailable || prefs.pushEnabled,
                    onCheckedChange = { enable ->
                        if (!enable) {
                            vm.setPushEnabled(false)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            androidx.core.content.ContextCompat.checkSelfPermission(
                                context, Manifest.permission.POST_NOTIFICATIONS
                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.setPushEnabled(true)
                        }
                    }
                )
            }
        }
    }
}
