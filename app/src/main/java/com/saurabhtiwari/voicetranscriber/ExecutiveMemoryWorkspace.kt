package com.saurabhtiwari.voicetranscriber

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

private fun memoryRows(value: JSONArray): List<JSONObject> =
    (0 until value.length()).mapNotNull(value::optJSONObject)

private fun JSONObject.memoryText(key: String, fallback: String = "—"): String =
    optString(key).takeIf { it.isNotBlank() && it != "null" } ?: fallback

private fun nullableMemoryValue(value: String): Any =
    value.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL

@Composable
fun ExecutiveMemoryWorkspace(backend: WorkspaceBackend) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("overview") }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("week") }
    var riskSeverity by remember { mutableStateOf("low") }
    var conflictFilter by remember { mutableStateOf("open") }
    var confirmDelete by remember { mutableStateOf(false) }

    var entities by remember { mutableStateOf(JSONArray()) }
    var aliases by remember { mutableStateOf(JSONArray()) }
    var observations by remember { mutableStateOf(JSONArray()) }
    var decisions by remember { mutableStateOf(JSONArray()) }
    var timeline by remember { mutableStateOf(JSONArray()) }
    var relationships by remember { mutableStateOf(JSONArray()) }
    var briefing by remember { mutableStateOf(JSONObject()) }
    var decisionLinks by remember { mutableStateOf(JSONArray()) }
    var ingestionRuns by remember { mutableStateOf(JSONArray()) }
    var retention by remember { mutableStateOf(JSONObject()) }
    var dashboard by remember { mutableStateOf(JSONObject()) }
    var priorities by remember { mutableStateOf(JSONArray()) }
    var escalations by remember { mutableStateOf(JSONArray()) }
    var risks by remember { mutableStateOf(JSONArray()) }
    var riskReviews by remember { mutableStateOf(JSONArray()) }
    var conflicts by remember { mutableStateOf(JSONArray()) }
    var searchResults by remember { mutableStateOf(JSONObject()) }
    var prepResult by remember { mutableStateOf(JSONObject()) }
    var exportResult by remember { mutableStateOf("") }

    val saveMemoryExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.write(exportResult)
                } ?: error("Could not open the selected file destination.")
            }.onSuccess { notice = "Memory export saved." }
                .onFailure { error = it.localizedMessage ?: "Memory export could not be saved." }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var entityName by remember { mutableStateOf("") }
    var entityType by remember { mutableStateOf("person") }
    var aliasDraft by remember { mutableStateOf("") }
    var relationshipSource by remember { mutableStateOf("") }
    var relationshipTarget by remember { mutableStateOf("") }
    var relationshipType by remember { mutableStateOf("works_with") }
    var relationshipSelectionSide by remember { mutableStateOf("source") }
    var priorityTitle by remember { mutableStateOf("") }
    var priorityDescription by remember { mutableStateOf("") }
    var priorityTargetDate by remember { mutableStateOf("") }
    var priorityEntityId by remember { mutableStateOf("") }
    var priorityNote by remember { mutableStateOf("") }
    var selectedEntityId by remember { mutableStateOf("") }
    var selectedObservationEntityId by remember { mutableStateOf("") }
    var supersedeDecisionId by remember { mutableStateOf("") }
    var reviewNote by remember { mutableStateOf("") }
    val observationEdits = remember { mutableStateMapOf<String, String>() }
    val decisionNotes = remember { mutableStateMapOf<String, String>() }
    val priorityNotes = remember { mutableStateMapOf<String, String>() }

    suspend fun fetchArray(path: String): JSONArray =
        JSONArray(backend.memoryRequest(path).ifBlank { "[]" })

    suspend fun refreshAll() {
        loading = true
        error = ""
        try {
            entities = fetchArray("/api/v1/memory/entities?limit=200")
            aliases = runCatching { fetchArray("/api/v1/memory/aliases?limit=500") }.getOrDefault(JSONArray())
            observations = fetchArray("/api/v1/memory/observations?review_state=suggested&limit=200")
            decisions = fetchArray("/api/v1/memory/decisions?limit=200")
            timeline = fetchArray("/api/v1/memory/timeline?limit=200")
            relationships = fetchArray("/api/v1/memory/relationships?limit=200")
            briefing = runCatching { JSONObject(backend.memoryRequest("/api/v1/memory/briefing?period=$period")) }.getOrDefault(JSONObject())
            decisionLinks = runCatching { fetchArray("/api/v1/memory/decision-links?limit=200") }.getOrDefault(JSONArray())
            ingestionRuns = runCatching { fetchArray("/api/v1/memory/ingestion-runs?limit=100") }.getOrDefault(JSONArray())
            retention = runCatching { JSONObject(backend.memoryRequest("/api/v1/memory/retention")) }.getOrDefault(JSONObject())
            dashboard = runCatching { JSONObject(backend.memoryRequest("/api/v1/memory/decision-dashboard?stale_after_days=14")) }.getOrDefault(JSONObject())
            priorities = runCatching { fetchArray("/api/v1/memory/priorities?limit=200") }.getOrDefault(JSONArray())
            escalations = runCatching { fetchArray("/api/v1/memory/escalations?limit=200") }.getOrDefault(JSONArray())
            val riskResponse = runCatching { JSONObject(backend.memoryRequest("/api/v1/memory/risks?min_severity=$riskSeverity")) }.getOrDefault(JSONObject())
            risks = riskResponse.optJSONArray("risks") ?: JSONArray()
            riskReviews = runCatching { fetchArray("/api/v1/memory/risk-reviews?limit=500") }.getOrDefault(JSONArray())
            conflicts = runCatching {
                fetchArray("/api/v1/memory/decision-conflicts?review_state=${if (conflictFilter == "all") "" else conflictFilter}&limit=200")
            }.getOrDefault(JSONArray())
        } catch (failure: Exception) {
            error = failure.message ?: "Executive Memory could not be loaded."
        } finally {
            loading = false
        }
    }

    suspend fun mutate(path: String, method: String, body: JSONObject? = null, message: String) {
        busy = path
        error = ""
        notice = ""
        try {
            backend.memoryRequest(path, method, body)
            notice = message
            refreshAll()
        } catch (failure: Exception) {
            error = failure.message ?: "The memory operation failed."
        } finally {
            busy = ""
        }
    }

    LaunchedEffect(period, riskSeverity, conflictFilter) { refreshAll() }

    val entityRows = memoryRows(entities)
    val decisionRows = memoryRows(decisions)
    val activeEntities = entityRows.filter { it.memoryText("lifecycle_state", "active") == "active" }
    val observationRows = memoryRows(observations)
    val priorityRows = memoryRows(priorities)
    val conflictRows = memoryRows(conflicts)
    val riskRows = memoryRows(risks)
    val escalationRows = memoryRows(escalations)
    val timelineRows = memoryRows(timeline)
    val pendingCount = decisionRows.count { it.memoryText("status") == "proposed" }
    val summary = briefing.optJSONObject("summary") ?: JSONObject()
    val dashSummary = dashboard.optJSONObject("summary") ?: JSONObject()

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all Executive Memory?") },
            text = { Text("This permanently removes entities, aliases, observations, decisions, interaction timelines and ingestion history. Meetings, transcripts and Commitment Ledger items remain. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { mutate("/api/v1/memory", "DELETE", message = "Executive Memory deleted.") }
                }) { Text("Delete permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Executive Memory", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Evidence-backed context across people, projects, decisions and meetings.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch { refreshAll() } }, enabled = !loading) { Text("Refresh") }
            OutlinedButton(onClick = {
                scope.launch {
                    busy = "export"
                    try {
                        exportResult = backend.memoryRequest("/api/v1/memory/export")
                        saveMemoryExport.launch("meeting-intelligence-memory-${java.time.LocalDate.now()}.json")
                    } catch (failure: Exception) { error = failure.message ?: "Export failed." }
                    finally { busy = "" }
                }
            }, enabled = busy != "export") { Text(if (busy == "export") "Exporting…" else "Export JSON") }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
        if (loading) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CircularProgressIndicator(); Text("Refreshing memory…") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoryMetric("Entities", activeEntities.size.toString(), Modifier.weight(1f))
            MemoryMetric("Review", observationRows.size.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoryMetric("Proposed", pendingCount.toString(), Modifier.weight(1f))
            MemoryMetric("Meetings", timelineRows.size.toString(), Modifier.weight(1f))
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val tabs = listOf("overview" to "Overview", "decisions" to "Decisions", "priorities" to "Priorities", "conflicts" to "Conflicts", "risks" to "Risks", "escalations" to "Escalations", "observations" to "Review", "entities" to "Entities", "timeline" to "Timeline")
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tabs.take(5).forEach { (id, label) ->
                    FilterChip(selected = tab == id, onClick = { tab = id }, label = { Text(label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tabs.drop(5).forEach { (id, label) ->
                    FilterChip(selected = tab == id, onClick = { tab = id }, label = { Text(label) })
                }
            }
        }

        when (tab) {
            "overview" -> {
                MemoryPanel("Pending decision dashboard") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemoryMetric("Pending", dashSummary.optInt("pending").toString(), Modifier.weight(1f))
                        MemoryMetric("Stale", dashSummary.optInt("stale").toString(), Modifier.weight(1f))
                        MemoryMetric("Conflicts", dashSummary.optInt("with_open_conflicts").toString(), Modifier.weight(1f))
                        MemoryMetric("Oldest days", dashSummary.optInt("oldest_age_days").toString(), Modifier.weight(1f))
                    }
                    val pending = dashboard.optJSONArray("pending_decisions") ?: JSONArray()
                    memoryRows(pending).take(8).forEach { item ->
                        val decision = item.optJSONObject("decision") ?: JSONObject()
                        Text("${decision.memoryText("title")} · ${item.optInt("age_days")} days pending · ${item.optJSONArray("open_conflict_ids")?.length() ?: 0} conflicts")
                    }
                    OutlinedButton(onClick = { tab = "decisions" }) { Text("Open decision ledger") }
                }
                MemoryPanel("Executive briefing") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = period == "day", onClick = { period = "day" }, label = { Text("Today") })
                        FilterChip(selected = period == "week", onClick = { period = "week" }, label = { Text("This week") })
                    }
                    memoryRows(briefing.optJSONArray("open_commitments") ?: JSONArray()).take(6).forEach { commitment ->
                        Text("${commitment.memoryText("text")} · ${commitment.memoryText("assignee", "Unassigned")} · ${commitment.memoryText("due_date", "No due date")}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemoryMetric("Open", summary.optInt("open_commitments").toString(), Modifier.weight(1f))
                        MemoryMetric("Overdue", summary.optInt("overdue_commitments").toString(), Modifier.weight(1f))
                        MemoryMetric("Due soon", summary.optInt("due_soon_commitments").toString(), Modifier.weight(1f))
                        MemoryMetric("Decisions", summary.optInt("pending_decisions").toString(), Modifier.weight(1f))
                    }
                    Text("Retention: ${retention.optInt("retention_days", 365)} days · Cleanup ${retention.memoryText("cleanup_schedule_utc", "02:17 UTC")}")
                    Text("Original meetings, transcripts, recordings and Commitment Ledger items are excluded from memory retention cleanup.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { confirmDelete = true }) { Text("Delete all Executive Memory") }
                }
                MemoryPanel("Search across memory") {
                    OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it.take(200) }, modifier = Modifier.fillMaxWidth(), label = { Text("Person, project or decision") }, singleLine = true)
                    Button(onClick = {
                        scope.launch {
                            if (searchQuery.trim().length < 2) return@launch
                            busy = "search"
                            try {
                                searchResults = JSONObject(backend.memoryRequest("/api/v1/memory/search?q=${URLEncoder.encode(searchQuery.trim(), "UTF-8")}&limit=20"))
                            } catch (failure: Exception) { error = failure.message ?: "Search failed." }
                            finally { busy = "" }
                        }
                    }, enabled = busy != "search" && searchQuery.trim().length >= 2) { Text(if (busy == "search") "Searching…" else "Search") }
                    if (searchResults.length() > 0) {
                        listOf("entities", "aliases", "decisions", "observations", "timeline", "commitments").forEach { key ->
                            val results = searchResults.optJSONArray(key) ?: JSONArray()
                            memoryRows(results).take(4).forEach { item ->
                                Text("${key.replaceFirstChar { it.uppercase() }} · ${item.memoryText("canonical_name", item.memoryText("title", item.memoryText("content", item.memoryText("summary", item.memoryText("text")))))}")
                            }
                        }
                    }
                }
                MemoryPanel("Ingestion health & recovery") {
                    val failedRuns = memoryRows(ingestionRuns).filter { it.memoryText("status") == "failed" }
                    if (failedRuns.isEmpty()) Text("No failed memory ingestion runs.")
                    failedRuns.forEach { run ->
                        Text("Meeting ${run.memoryText("meeting_id")} · Attempt ${run.optInt("attempt_count")} · ${run.memoryText("error_code")}")
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/ingestion-runs/${run.memoryText("id")}/retry", "POST", message = "Memory ingestion retry requested.") } }, enabled = busy.isBlank()) { Text("Retry ingestion") }
                    }
                }
            }
            "decisions" -> MemoryPanel("Decision ledger · ${decisionRows.size}") {
                decisionRows.forEach { decision ->
                    val id = decision.memoryText("id")
                    Text("${decision.memoryText("title")} · ${decision.memoryText("status")} · revision ${decision.optInt("current_revision", 1)}", fontWeight = FontWeight.SemiBold)
                    Text(decision.memoryText("decision_text"), style = MaterialTheme.typography.bodySmall)
                    Text("Meeting ${decision.memoryText("source_meeting_id")} · Evidence ${decision.optDouble("evidence_start_seconds", -1.0)} sec")
                    if (decision.memoryText("entity_id", "") != "") Text("Linked entity: ${activeEntities.find { it.memoryText("id") == decision.memoryText("entity_id") }?.memoryText("canonical_name") ?: decision.memoryText("entity_id")}")
                    memoryRows(decisionLinks).filter { it.memoryText("newer_decision_id") == id || it.memoryText("superseded_decision_id") == id }.forEach { link ->
                        Text("Decision history: ${link.memoryText("change_note")}")
                    }
                    Text("Link to an entity")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        activeEntities.forEach { entity -> FilterChip(selected = selectedEntityId == entity.memoryText("id"), onClick = { selectedEntityId = entity.memoryText("id") }, label = { Text(entity.memoryText("canonical_name")) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                if (selectedEntityId.isNotBlank()) mutate("/api/v1/memory/decisions/$id/revisions", "POST",
                                    JSONObject().put("expected_revision", decision.optInt("current_revision", 1)).put("entity_id", selectedEntityId).put("change_note", "Linked from Android."),
                                    "Decision linked to entity.")
                            }
                        }, enabled = selectedEntityId.isNotBlank() && busy.isBlank()) { Text("Link selected") }
                    }
                    if (decision.memoryText("status") == "proposed") {
                        OutlinedTextField(value = decisionNotes[id] ?: "", onValueChange = { decisionNotes[id] = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Review note") })
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { scope.launch { mutate("/api/v1/memory/decisions/$id/revisions", "POST", JSONObject().put("expected_revision", decision.optInt("current_revision", 1)).put("status", "accepted").put("change_note", decisionNotes[id] ?: "Accepted on Android."), "Decision accepted.") } }, enabled = busy.isBlank()) { Text("Accept") }
                            OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/decisions/$id/revisions", "POST", JSONObject().put("expected_revision", decision.optInt("current_revision", 1)).put("status", "rejected").put("change_note", decisionNotes[id] ?: "Rejected on Android."), "Decision rejected.") } }, enabled = busy.isBlank()) { Text("Reject") }
                        }
                    } else if (decision.memoryText("status") == "accepted") {
                        val previous = decisionRows.firstOrNull { it.memoryText("id") == supersedeDecisionId && it.memoryText("id") != id && it.memoryText("status") in listOf("accepted", "implemented") }
                        Text("Supersede an earlier decision")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            decisionRows.filter { it.memoryText("id") != id && it.memoryText("status") in listOf("accepted", "implemented") }.forEach { candidate ->
                                FilterChip(selected = supersedeDecisionId == candidate.memoryText("id"), onClick = { supersedeDecisionId = candidate.memoryText("id") }, label = { Text(candidate.memoryText("title")) })
                            }
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                if (previous != null) mutate("/api/v1/memory/decisions/$id/supersede", "POST",
                                    JSONObject().put("previous_decision_id", previous.memoryText("id")).put("expected_revision", previous.optInt("current_revision", 1)).put("change_note", decisionNotes[id] ?: "Superseded from Android."),
                                    "Previous decision superseded and linked.")
                            }
                        }, enabled = previous != null && busy.isBlank()) { Text("Supersede selected decision") }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { scope.launch { mutate("/api/v1/memory/decisions/$id/revisions", "POST", JSONObject().put("expected_revision", decision.optInt("current_revision", 1)).put("status", "implemented").put("change_note", "Marked implemented on Android."), "Decision marked implemented.") } }, enabled = busy.isBlank()) { Text("Implemented") }
                            OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/decisions/$id/revisions", "POST", JSONObject().put("expected_revision", decision.optInt("current_revision", 1)).put("status", "reversed").put("change_note", "Reversed on Android."), "Decision reversed.") } }, enabled = busy.isBlank()) { Text("Reverse") }
                        }
                    }
                    OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/decisions/$id", "DELETE", message = "Decision and revision history deleted.") } }, enabled = busy.isBlank()) { Text("Delete decision & history") }
                    Spacer(Modifier.height(8.dp))
                }
                val links = memoryRows(decisionLinks)
                links.forEach { link -> Text("Decision link · ${link.memoryText("change_note")}") }
            }
            "priorities" -> MemoryPanel("Strategic priorities") {
                OutlinedTextField(value = priorityTitle, onValueChange = { priorityTitle = it.take(240) }, modifier = Modifier.fillMaxWidth(), label = { Text("Priority or outcome") })
                OutlinedTextField(value = priorityDescription, onValueChange = { priorityDescription = it.take(4000) }, modifier = Modifier.fillMaxWidth(), label = { Text("Description") })
                OutlinedTextField(value = priorityTargetDate, onValueChange = { priorityTargetDate = it.take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("Target date (YYYY-MM-DD)") })
                Text("Link to an entity (optional)")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = priorityEntityId.isBlank(), onClick = { priorityEntityId = "" }, label = { Text("None") })
                    activeEntities.forEach { entity ->
                        FilterChip(selected = priorityEntityId == entity.memoryText("id"), onClick = { priorityEntityId = entity.memoryText("id") }, label = { Text(entity.memoryText("canonical_name")) })
                    }
                }
                Button(onClick = {
                    scope.launch {
                        mutate("/api/v1/memory/priorities", "POST", JSONObject().put("title", priorityTitle.trim()).put("description", nullableMemoryValue(priorityDescription)).put("target_date", nullableMemoryValue(priorityTargetDate)).put("entity_id", nullableMemoryValue(priorityEntityId)), "Strategic priority created.")
                        priorityTitle = ""; priorityDescription = ""; priorityTargetDate = ""; priorityEntityId = ""
                    }
                }, enabled = priorityTitle.isNotBlank() && busy.isBlank()) { Text("Create priority") }
                priorityRows.forEach { item ->
                    val id = item.memoryText("id")
                    Text("${item.memoryText("title")} · ${item.memoryText("status")}", fontWeight = FontWeight.SemiBold)
                    Text("Target ${item.memoryText("target_date")} · ${item.memoryText("description")}")
                    OutlinedTextField(value = priorityNotes[id] ?: "", onValueChange = { priorityNotes[id] = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Transition note") })
                    val next = when (item.memoryText("status")) {
                        "proposed" -> listOf("active", "dropped")
                        "active" -> listOf("at_risk", "paused", "achieved", "dropped")
                        "at_risk" -> listOf("active", "paused", "achieved", "dropped")
                        "paused" -> listOf("active", "dropped")
                        else -> emptyList()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        next.forEach { state ->
                            OutlinedButton(onClick = {
                                scope.launch { mutate("/api/v1/memory/priorities/$id/transition", "POST", JSONObject().put("expected_status", item.memoryText("status")).put("to_status", state).put("note", priorityNotes[id] ?: JSONObject.NULL), "Priority moved to $state.") }
                            }, enabled = busy.isBlank()) { Text(state.replace("_", " ")) }
                        }
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            try {
                                val events = fetchArray("/api/v1/memory/priorities/$id/events")
                                notice = events.toString()
                            } catch (failure: Exception) { error = failure.message ?: "Could not load priority history." }
                        }
                    }) { Text("View status history") }
                    Spacer(Modifier.height(8.dp))
                }
            }
            "conflicts" -> MemoryPanel("Decision conflict inbox") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("open", "confirmed", "dismissed", "all").forEach { state -> FilterChip(selected = conflictFilter == state, onClick = { conflictFilter = state }, label = { Text(state) }) }
                }
                Button(onClick = { scope.launch { mutate("/api/v1/memory/decision-conflicts/scan", "POST", message = "Decision conflict scan completed.") } }, enabled = busy.isBlank()) { Text("Scan for conflicts") }
                conflictRows.forEach { item ->
                    Text("${item.memoryText("conflict_type")} · ${(item.optDouble("similarity") * 100).toInt()}% · ${item.memoryText("review_state")}", fontWeight = FontWeight.SemiBold)
                    val a = decisionRows.find { it.memoryText("id") == item.memoryText("decision_a_id") }
                    val b = decisionRows.find { it.memoryText("id") == item.memoryText("decision_b_id") }
                    Text("${a?.memoryText("title", "Decision A")}: ${a?.memoryText("decision_text")}")
                    Text("${b?.memoryText("title", "Decision B")}: ${b?.memoryText("decision_text")}")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/decision-conflicts/${item.memoryText("id")}", "PATCH", JSONObject().put("review_state", "confirmed"), "Conflict confirmed. Source decisions unchanged.") } }, enabled = busy.isBlank()) { Text("Confirm") }
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/decision-conflicts/${item.memoryText("id")}", "PATCH", JSONObject().put("review_state", "dismissed"), "Conflict dismissed.") } }, enabled = busy.isBlank()) { Text("Dismiss") }
                    }
                }
            }
            "risks" -> MemoryPanel("Cross-meeting risks") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("low", "medium", "high").forEach { severity -> FilterChip(selected = riskSeverity == severity, onClick = { riskSeverity = severity }, label = { Text(severity) }) }
                }
                riskRows.forEach { item ->
                    val meetingIds = item.optJSONArray("meeting_ids") ?: JSONArray()
                    val meetingKey = (0 until meetingIds.length()).joinToString(",") { meetingIds.optString(it) }
                    val sourceKey = "${item.memoryText("risk_type")}:${item.memoryText("subject_type", "workspace")}:${item.memoryText("subject_id", meetingKey)}"
                    val existingReview = memoryRows(riskReviews).firstOrNull { it.memoryText("source_key") == sourceKey }
                    Text("${item.memoryText("severity")} · ${item.memoryText("title")} · ${existingReview?.memoryText("state", "open") ?: "open"}", fontWeight = FontWeight.SemiBold)
                    Text(item.memoryText("detail"))
                    Text("Evidence: ${item.optJSONObject("evidence")?.toString(2) ?: "Unavailable"}", style = MaterialTheme.typography.bodySmall)
                    if (existingReview == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/risk-reviews", "POST", JSONObject().put("source_key", sourceKey).put("risk_type", item.memoryText("risk_type")).put("state", "resolved").put("note", JSONObject.NULL), "Risk marked resolved. Source records unchanged.") } }, enabled = busy.isBlank()) { Text("Resolved") }
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/risk-reviews", "POST", JSONObject().put("source_key", sourceKey).put("risk_type", item.memoryText("risk_type")).put("state", "dismissed").put("note", JSONObject.NULL), "Risk dismissed.") } }, enabled = busy.isBlank()) { Text("Dismiss") }
                    }
                }
                if (riskRows.isEmpty()) Text("No risks match this severity filter.")
            }
            "escalations" -> MemoryPanel("Commitment and decision escalations") {
                Text("Suggestions never send messages. Review, accept, dismiss or resolve them explicitly.")
                Button(onClick = { scope.launch { mutate("/api/v1/memory/escalations/generate", "POST", message = "Escalation analysis completed.") } }, enabled = busy.isBlank()) { Text("Generate suggestions") }
                escalationRows.forEach { item ->
                    val id = item.memoryText("id")
                    Text("${item.memoryText("severity")} · ${item.memoryText("trigger_type")} · ${item.memoryText("state")}", fontWeight = FontWeight.SemiBold)
                    Text(item.memoryText("title"))
                    Text(item.memoryText("rationale"))
                    Text("Source ${item.memoryText("subject_type")} · ${item.memoryText("subject_id")}")
                    if (item.memoryText("suggested_recipient", "") .isNotBlank()) Text("Suggested recipient: ${item.memoryText("suggested_recipient")}")
                    if (item.memoryText("suggested_message", "").isNotBlank()) Text("Suggested message (not sent): ${item.memoryText("suggested_message")}")
                    Text("Evidence: ${item.optJSONObject("evidence")?.toString(2) ?: "Unavailable"}", style = MaterialTheme.typography.bodySmall)
                    val nextStates = when (item.memoryText("state")) {
                        "suggested" -> listOf("accepted", "dismissed")
                        "accepted" -> listOf("dismissed", "resolved")
                        else -> emptyList()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        nextStates.forEach { next ->
                            OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/escalations/$id", "PATCH", JSONObject().put("state", next).put("note", JSONObject.NULL), "Escalation marked $next.") } }, enabled = busy.isBlank()) { Text(next) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            "observations" -> MemoryPanel("Memory review · ${observationRows.size} awaiting review") {
                Text("Optional entity association. Select an entity before confirming or correcting an observation.")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = selectedObservationEntityId.isBlank(), onClick = { selectedObservationEntityId = "" }, label = { Text("Keep current") })
                    activeEntities.forEach { entity -> FilterChip(selected = selectedObservationEntityId == entity.memoryText("id"), onClick = { selectedObservationEntityId = entity.memoryText("id") }, label = { Text(entity.memoryText("canonical_name")) }) }
                }
                observationRows.forEach { item ->
                    val id = item.memoryText("id")
                    OutlinedTextField(value = observationEdits[id] ?: item.memoryText("content", ""), onValueChange = { observationEdits[id] = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Observation") }, minLines = 2)
                    Text("${item.memoryText("observation_type")} · Meeting ${item.memoryText("source_meeting_id")} · Evidence ${item.optDouble("evidence_start_seconds", -1.0)} sec")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { scope.launch {
                            val body = JSONObject().put("review_state", "confirmed")
                            if (selectedObservationEntityId.isNotBlank()) body.put("entity_id", selectedObservationEntityId)
                            mutate("/api/v1/memory/observations/$id/review", "PATCH", body, "Observation confirmed.")
                        } }, enabled = busy.isBlank()) { Text("Confirm") }
                        OutlinedButton(onClick = { scope.launch {
                            val body = JSONObject().put("review_state", "corrected").put("content", observationEdits[id] ?: item.memoryText("content"))
                            if (selectedObservationEntityId.isNotBlank()) body.put("entity_id", selectedObservationEntityId)
                            mutate("/api/v1/memory/observations/$id/review", "PATCH", body, "Observation correction saved.")
                        } }, enabled = busy.isBlank()) { Text("Save correction") }
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/observations/$id/review", "PATCH", JSONObject().put("review_state", "rejected"), "Observation rejected.") } }, enabled = busy.isBlank()) { Text("Reject") }
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/observations/$id", "DELETE", message = "Observation deleted.") } }, enabled = busy.isBlank()) { Text("Delete") }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (observationRows.isEmpty()) Text("No observations need review.")
            }
            "entities" -> MemoryPanel("People, accounts, projects and topics") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("person", "account", "project", "topic").forEach { type -> FilterChip(selected = entityType == type, onClick = { entityType = type }, label = { Text(type) }) }
                }
                OutlinedTextField(value = entityName, onValueChange = { entityName = it.take(240) }, modifier = Modifier.fillMaxWidth(), label = { Text("Canonical name") })
                Button(onClick = {
                    scope.launch { mutate("/api/v1/memory/entities", "POST", JSONObject().put("entity_type", entityType).put("canonical_name", entityName.trim()), "Memory entity created."); entityName = "" }
                }, enabled = entityName.isNotBlank() && busy.isBlank()) { Text("Add entity") }
                entityRows.forEach { item ->
                    Text("${item.memoryText("entity_type")} · ${item.memoryText("canonical_name")} · ${item.memoryText("lifecycle_state")}", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = aliasDraft, onValueChange = { aliasDraft = it.take(240) }, modifier = Modifier.fillMaxWidth(), label = { Text("Known alias for ${item.memoryText("canonical_name")}") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { scope.launch { mutate("/api/v1/memory/entities/${item.memoryText("id")}/aliases", "POST", JSONObject().put("alias", aliasDraft.trim()), "Alias added."); aliasDraft = "" } }, enabled = aliasDraft.isNotBlank() && busy.isBlank()) { Text("Add alias") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                try {
                                    prepResult = JSONObject(backend.memoryRequest("/api/v1/memory/meeting-prep?entity_id=${item.memoryText("id")}"))
                                    notice = "Meeting preparation loaded for ${item.memoryText("canonical_name")}."
                                } catch (failure: Exception) { error = failure.message ?: "Meeting preparation failed." }
                            }
                        }) { Text("Prepare meeting") }
                    }
                }
                if (prepResult.length() > 0) {
                    Text("Meeting preparation · ${prepResult.optJSONObject("entity")?.memoryText("canonical_name")}")
                    memoryRows(prepResult.optJSONArray("decisions") ?: JSONArray()).forEach { Text("Decision · ${it.memoryText("title")} · ${it.memoryText("decision_text")}") }
                    memoryRows(prepResult.optJSONArray("open_commitments") ?: JSONArray()).forEach { Text("Commitment · ${it.memoryText("text")}") }
                    memoryRows(prepResult.optJSONArray("observations") ?: JSONArray()).forEach { Text("Memory · ${it.memoryText("content")}") }
                }
                Text("Connect entities. Relationships are explicit and never inferred automatically.")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = relationshipSelectionSide == "source", onClick = { relationshipSelectionSide = "source" }, label = { Text("Choose source") })
                    FilterChip(selected = relationshipSelectionSide == "target", onClick = { relationshipSelectionSide = "target" }, label = { Text("Choose target") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    activeEntities.forEach { entity ->
                        val entityId = entity.memoryText("id")
                        FilterChip(
                            selected = if (relationshipSelectionSide == "source") relationshipSource == entityId else relationshipTarget == entityId,
                            onClick = { if (relationshipSelectionSide == "source") relationshipSource = entityId else relationshipTarget = entityId },
                            label = { Text(entity.memoryText("canonical_name")) }
                        )
                    }
                }
                Text("From: ${activeEntities.find { it.memoryText("id") == relationshipSource }?.memoryText("canonical_name") ?: "Not selected"} → To: ${activeEntities.find { it.memoryText("id") == relationshipTarget }?.memoryText("canonical_name") ?: "Not selected"}")
                OutlinedTextField(value = relationshipType, onValueChange = { relationshipType = it.take(100) }, modifier = Modifier.fillMaxWidth(), label = { Text("Relationship type") })
                Button(onClick = {
                    scope.launch { mutate("/api/v1/memory/relationships", "POST", JSONObject().put("source_entity_id", relationshipSource.trim()).put("target_entity_id", relationshipTarget.trim()).put("relationship_type", relationshipType.trim()).put("provenance", "user"), "Relationship added.") }
                }, enabled = relationshipSource.isNotBlank() && relationshipTarget.isNotBlank() && relationshipSource != relationshipTarget && busy.isBlank()) { Text("Add relationship") }
                memoryRows(aliases).forEach { Text("Alias · ${it.memoryText("alias")} → ${it.memoryText("entity_id")}") }
                memoryRows(relationships).forEach { Text("${it.memoryText("source_entity_id")} — ${it.memoryText("relationship_type")} → ${it.memoryText("target_entity_id")}") }
            }
            "timeline" -> MemoryPanel("Interaction timeline · ${timelineRows.size} entries") {
                timelineRows.forEach { item ->
                    Text(item.memoryText("summary"), fontWeight = FontWeight.SemiBold)
                    Text("Meeting ${item.memoryText("meeting_id")} · ${item.memoryText("occurred_at", item.memoryText("created_at"))}")
                }
                if (timelineRows.isEmpty()) Text("No meetings have been added to Executive Memory yet.")
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun MemoryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun MemoryPanel(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
