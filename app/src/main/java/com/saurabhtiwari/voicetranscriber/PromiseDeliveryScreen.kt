package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

data class PromiseDeliveryBucket(
    val total: Int,
    val deliveredOnTime: Int,
    val deliveredLate: Int,
    val deliveredWithoutDueDate: Int,
    val openOverdue: Int,
    val openNotYetDue: Int,
    val openWithoutDueDate: Int,
    val dropped: Int,
    val carriedForward: Int,
    val onTimeRate: Double?,
    val deliveryRate: Double?,
    val averageDaysLate: Double?,
    val averageDaysToClose: Double?
)

data class PromiseDeliveryAssignee(
    val assignee: String,
    val bucket: PromiseDeliveryBucket,
    val needsAttention: Boolean
)

data class RepeatedCarryForward(
    val commitmentId: String,
    val carryForwardDepth: Int
)

data class PromiseDeliveryReport(
    val generatedAt: String,
    val windowDays: Int,
    val overall: PromiseDeliveryBucket,
    val byAssignee: List<PromiseDeliveryAssignee>,
    val repeatedlyCarriedForward: List<RepeatedCarryForward>
)

private fun JSONObject.nullableNumber(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key)

private fun JSONObject.toPromiseDeliveryBucket() = PromiseDeliveryBucket(
    total = optInt("total"),
    deliveredOnTime = optInt("delivered_on_time"),
    deliveredLate = optInt("delivered_late"),
    deliveredWithoutDueDate = optInt("delivered_without_due_date"),
    openOverdue = optInt("open_overdue"),
    openNotYetDue = optInt("open_not_yet_due"),
    openWithoutDueDate = optInt("open_without_due_date"),
    dropped = optInt("dropped"),
    carriedForward = optInt("carried_forward"),
    onTimeRate = nullableNumber("on_time_rate"),
    deliveryRate = nullableNumber("delivery_rate"),
    averageDaysLate = nullableNumber("average_days_late"),
    averageDaysToClose = nullableNumber("average_days_to_close")
)

internal fun JSONObject.toPromiseDeliveryReport(): PromiseDeliveryReport {
    val assignees = optJSONArray("by_assignee") ?: JSONArray()
    val repeated = optJSONArray("repeatedly_carried_forward") ?: JSONArray()
    return PromiseDeliveryReport(
        generatedAt = optString("generated_at"),
        windowDays = optInt("window_days", 90),
        overall = (optJSONObject("overall") ?: JSONObject()).toPromiseDeliveryBucket(),
        byAssignee = (0 until assignees.length()).mapNotNull { index ->
            assignees.optJSONObject(index)?.let { row ->
                PromiseDeliveryAssignee(
                    assignee = row.optString("assignee", "Unassigned"),
                    bucket = row.toPromiseDeliveryBucket(),
                    needsAttention = row.optBoolean("needs_attention")
                )
            }
        },
        repeatedlyCarriedForward = (0 until repeated.length()).mapNotNull { index ->
            repeated.optJSONObject(index)?.let { row ->
                RepeatedCarryForward(
                    commitmentId = row.optString("commitment_id"),
                    carryForwardDepth = row.optInt("carry_forward_depth")
                )
            }
        }
    )
}

@Composable
internal fun PromiseDeliveryContent(vm: MeetingViewModel) {
    var windowDays by remember { mutableIntStateOf(90) }
    LaunchedEffect(windowDays) { vm.refreshPromiseDelivery(windowDays) }
    val report = vm.promiseDeliveryReport
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Promise to Delivery", style = MaterialTheme.typography.titleLarge)
                Text("Measure confirmed commitments against actual delivery.", style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.TextButton(onClick = { vm.refreshPromiseDelivery(windowDays) }, enabled = !vm.promiseDeliveryLoading) {
                Text(if (vm.promiseDeliveryLoading) "Loading…" else "Refresh")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(30, 90, 180, 365).forEach { days ->
                FilterChip(selected = windowDays == days, onClick = { windowDays = days }, label = { Text("${days}d") })
            }
        }
        if (vm.promiseDeliveryError.isNotBlank()) {
            Text(vm.promiseDeliveryError, color = MaterialTheme.colorScheme.error)
        }
        if (vm.promiseDeliveryLoading && report == null) {
            Text("Loading delivery analytics…")
        } else if (report != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Executive delivery summary", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Metric("Confirmed", report.overall.total.toString())
                        Metric("On time", percent(report.overall.onTimeRate))
                        Metric("Delivery", percent(report.overall.deliveryRate))
                        Metric("Overdue", report.overall.openOverdue.toString())
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Delivery outcomes · Last ${report.windowDays} days", style = MaterialTheme.typography.titleSmall)
                    MetricRow("Delivered on time", report.overall.deliveredOnTime.toString())
                    MetricRow("Delivered late", report.overall.deliveredLate.toString())
                    MetricRow("Delivered without due date", report.overall.deliveredWithoutDueDate.toString())
                    MetricRow("Open, not yet due", report.overall.openNotYetDue.toString())
                    MetricRow("Open, no due date", report.overall.openWithoutDueDate.toString())
                    MetricRow("Dropped", report.overall.dropped.toString())
                    MetricRow("Carried forward", report.overall.carriedForward.toString())
                    MetricRow("Average days late", report.overall.averageDaysLate?.let { "%.1f".format(it) } ?: "—")
                    Text("Only confirmed commitments count as promises. Carry-forward lineage is not double counted.", style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Delivery by owner", style = MaterialTheme.typography.titleSmall)
                    if (report.byAssignee.isEmpty()) Text("No confirmed commitments in this reporting window.", style = MaterialTheme.typography.bodySmall)
                    report.byAssignee.forEach { owner ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(owner.assignee, style = MaterialTheme.typography.bodyMedium)
                                if (owner.needsAttention) Text("Needs attention", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                            Text("Total ${owner.bucket.total} · On time ${owner.bucket.deliveredOnTime} · Late ${owner.bucket.deliveredLate} · Overdue ${owner.bucket.openOverdue}", style = MaterialTheme.typography.bodySmall, color = Muted)
                            Text("Delivery rate ${percent(owner.bucket.deliveryRate)} · Carry-forwards ${owner.bucket.carriedForward}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Repeatedly carried forward", style = MaterialTheme.typography.titleSmall)
                    if (report.repeatedlyCarriedForward.isEmpty()) Text("No open commitments have been carried forward repeatedly.", style = MaterialTheme.typography.bodySmall)
                    report.repeatedlyCarriedForward.forEach { item ->
                        Text("${item.commitmentId.take(8)} · ${item.carryForwardDepth} prior carry-forwards", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("Updated ${report.generatedAt}", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun Metric(title: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(title, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun MetricRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

private fun percent(value: Double?): String = value?.let { "${(it * 100).toInt()}%" } ?: "—"
