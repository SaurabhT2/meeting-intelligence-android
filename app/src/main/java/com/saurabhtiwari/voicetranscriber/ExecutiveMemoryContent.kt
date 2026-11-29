package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ExecutiveMemoryContent(
    briefing: ExecutiveMemoryBriefing?,
    loading: Boolean,
    error: String,
    onRefresh: (String) -> Unit,
    onReviewObservation: (String, String) -> Unit,
    onUpdateDecision: (ExecutiveMemoryDecision, String) -> Unit
) {
    var period by remember { mutableStateOf("week") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Executive Memory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Decisions, commitments and context across your meetings.", style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = period == "day", onClick = { period = "day"; onRefresh("day") }, label = { Text("Day") })
                    FilterChip(selected = period == "week", onClick = { period = "week"; onRefresh("week") }, label = { Text("Week") })
                }
                OutlinedButton(onClick = { onRefresh(period) }, enabled = !loading) { Text("Refresh") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Executive Memory retention · 365 days", fontWeight = FontWeight.SemiBold)
                Text(
                    "Derived memory is automatically deleted after 365 days. Original meetings, transcripts, recordings and Commitment Ledger items are not affected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (loading && briefing == null) {
            CircularProgressIndicator()
        } else if (briefing == null) {
            Text(error.ifBlank { "No Executive Memory briefing is available yet." }, color = MaterialTheme.colorScheme.error)
            Button(onClick = { onRefresh(period) }, enabled = !loading) { Text("Try again") }
        } else {
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Open", briefing.summary.openCommitments.toString(), Modifier.weight(1f))
                MetricCard("Overdue", briefing.summary.overdueCommitments.toString(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Due soon", briefing.summary.dueSoonCommitments.toString(), Modifier.weight(1f))
                MetricCard("Decisions", briefing.summary.pendingDecisions.toString(), Modifier.weight(1f))
            }

            MemorySection("Pending decisions", briefing.pendingDecisions.size) {
                briefing.pendingDecisions.take(8).forEach { decision ->
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(decision.title, fontWeight = FontWeight.SemiBold)
                        Text(decision.decisionText, style = MaterialTheme.typography.bodySmall)
                        Text(decision.status.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        if (decision.status == "proposed") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onUpdateDecision(decision, "accepted") }) { Text("Accept") }
                                OutlinedButton(onClick = { onUpdateDecision(decision, "rejected") }) { Text("Reject") }
                            }
                        }
                    }
                }
            }
            MemorySection("Open commitments", briefing.openCommitments.size) {
                briefing.openCommitments.take(8).forEach { item ->
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(item.text, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(item.assignee, item.dueDate).joinToString(" · ").ifBlank { "No owner or due date" }, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            MemorySection("Observations to review", briefing.observationsToReview.size) {
                briefing.observationsToReview.take(6).forEach { item ->
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(item.content, style = MaterialTheme.typography.bodyMedium)
                        Text("Meeting ${item.sourceMeetingId ?: "—"}", style = MaterialTheme.typography.labelSmall)
                        item.entityId?.let { Text("Suggested entity: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onReviewObservation(item.id, "confirmed") }) { Text("Confirm") }
                            OutlinedButton(onClick = { onReviewObservation(item.id, "rejected") }) { Text("Reject") }
                        }
                    }
                }
            }
            Text(
                "${briefing.summary.recentInteractions} recent interactions in the ${briefing.period} view",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun MemorySection(title: String, count: Int, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("$title · $count", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}
