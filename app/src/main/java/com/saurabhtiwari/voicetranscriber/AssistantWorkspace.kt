package com.saurabhtiwari.voicetranscriber

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class AssistantMode(val label: String) {
    ASK("Ask"),
    REPORT("Report"),
    ANALYZE("Analyze")
}

/** Rows shown before "Show all"; the tab already scrolls, so the list cannot be lazy. */
private const val INITIAL_MEETING_ROWS = 25

private const val REPORT_SHARE_LIMIT = 150_000
private const val MAX_FOCUS_CHARS = 500

/**
 * The Ask tab body: switches between asking a question ([ask]), a report from selected meetings (P3-07)
 * and unanswered-question / contradiction analysis of selected meetings (P3-13, P3-14).
 */
@Composable
internal fun AssistantWorkspace(
    backend: WorkspaceBackend,
    meetings: List<RecordingItem>,
    ask: @Composable () -> Unit
) {
    var mode by remember { mutableStateOf(AssistantMode.ASK) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { mode = option },
                    label = { Text(option.label) }
                )
            }
        }
        when (mode) {
            AssistantMode.ASK -> ask()
            AssistantMode.REPORT -> SelectedMeetingsPanel(backend, meetings, analysis = false)
            AssistantMode.ANALYZE -> SelectedMeetingsPanel(backend, meetings, analysis = true)
        }
    }
}

/** Unanswered questions and contradictions from an Ask response; draws nothing when there are none. */
@Composable
internal fun AssistantInsights(response: JSONObject) {
    val result = remember(response) { AssistantReports.parse(response) }
    InsightLists(result)
}

@Composable
private fun InsightLists(result: AssistantResult) {
    if (!result.hasInsights) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InsightGroup("Unanswered questions", result.unansweredQuestions)
        InsightGroup("Possible contradictions", result.contradictions)
        Text(
            "Flagged by the assistant from the cited evidence. Check the source before relying on them.",
            color = Muted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun InsightGroup(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AmberTint).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = Amber, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
        items.forEach { item ->
            Text("\u2022 $item", color = Ink, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Everything needed to show, save, copy and share one finished report or analysis. */
private class PanelOutcome(
    val raw: JSONObject,
    val result: AssistantResult,
    val question: String,
    val title: String,
    val meetingIds: List<String>,
    val meetingTitles: List<String>
)

@Composable
private fun SelectedMeetingsPanel(
    backend: WorkspaceBackend,
    meetings: List<RecordingItem>,
    analysis: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val eligible = remember(meetings) { AssistantReports.eligibleMeetings(meetings) }
    var selected by remember { mutableStateOf(listOf<String>()) }
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(ReportKind.OVERVIEW) }
    var focus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<PanelOutcome?>(null) }
    var saved by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    // A meeting deleted elsewhere silently drops out of the selection.
    val chosen = remember(selected, eligible) {
        selected.filter { id -> eligible.any { it.meetingId == id } }
    }
    val filtered = remember(eligible, query) { AssistantReports.filterByTitle(eligible, query) }
    val visible = if (showAll || query.isNotBlank()) filtered else filtered.take(INITIAL_MEETING_ROWS)

    fun generate() {
        if (chosen.isEmpty() || busy) return
        val ids = chosen
        val titles = eligible.filter { it.meetingId in ids }.map { it.title }
        val question = if (analysis) AssistantReports.analysisQuestion(focus)
        else AssistantReports.reportQuestion(kind, focus)
        val title = AssistantReports.savedTitle(if (analysis) "Meeting analysis" else kind.titlePrefix, ids.size)
        job = scope.launch {
            busy = true
            error = ""
            outcome = null
            saved = false
            try {
                val response = backend.askMeetings(question, meetingIds = ids)
                outcome = PanelOutcome(
                    raw = response,
                    result = AssistantReports.parse(response),
                    question = question,
                    title = title,
                    meetingIds = ids,
                    meetingTitles = titles
                )
            } catch (cancelled: CancellationException) {
                error = "Stopped waiting. The request may still finish on your PC."
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message
                    ?: if (analysis) "Unable to analyze these meetings." else "Unable to generate the report."
            } finally {
                busy = false
                job = null
            }
        }
    }

    fun save() {
        val current = outcome ?: return
        scope.launch {
            try {
                backend.saveAssistantAnswer(current.question, current.raw, current.title, current.meetingIds)
                saved = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to save this result."
            }
        }
    }

    fun playSource(citation: AssistantCitation) {
        val seconds = citation.startSeconds ?: return
        scope.launch {
            try {
                val audio = backend.getMeetingAudioDownload(citation.meetingId)
                val url = audio.getString("url") + "#t=" + seconds.toInt()
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to open source audio."
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (analysis) "Find open questions and contradictions" else "Report from selected meetings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (analysis) {
                "Pick up to ${AssistantReports.MAX_MEETINGS} meetings. The assistant lists questions that were " +
                    "never answered and claims that conflict between meetings, with the evidence it relied on."
            } else {
                "Pick up to ${AssistantReports.MAX_MEETINGS} meetings and a report type. The report is written " +
                    "by your PC's local model from cited meeting evidence."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Muted
        )

        if (!analysis) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReportKind.entries.forEach { option ->
                    FilterChip(
                        selected = kind == option,
                        onClick = { kind = option },
                        enabled = !busy,
                        label = { Text(option.label) }
                    )
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Filter recordings by title") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (chosen.size >= AssistantReports.MAX_MEETINGS) {
                    "${chosen.size} selected (maximum)"
                } else {
                    "${chosen.size} of ${AssistantReports.MAX_MEETINGS} selected"
                },
                color = Muted,
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { selected = emptyList<String>() }, enabled = chosen.isNotEmpty() && !busy) {
                Text("Clear")
            }
        }

        if (eligible.isEmpty()) {
            InfoMessage(
                "No synced recordings with a transcript yet. Finished recordings appear here after they sync.",
                AmberTint,
                Amber
            )
        } else if (visible.isEmpty()) {
            Text("No recordings match this filter.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        visible.forEach { item ->
            val meetingId = item.meetingId ?: return@forEach
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !busy) { selected = AssistantReports.toggle(chosen, meetingId) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = meetingId in chosen,
                    onCheckedChange = { selected = AssistantReports.toggle(chosen, meetingId) },
                    enabled = !busy
                )
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.createdAt.take(10), color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (!showAll && query.isBlank() && filtered.size > INITIAL_MEETING_ROWS) {
            TextButton(onClick = { showAll = true }) { Text("Show all ${filtered.size} recordings") }
        }

        OutlinedTextField(
            value = focus,
            onValueChange = { focus = it.take(MAX_FOCUS_CHARS) },
            label = { Text("Optional focus") },
            placeholder = {
                Text(if (analysis) "e.g. pricing and the launch date" else "e.g. what changed since the kickoff")
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
            enabled = !busy
        )

        Button(
            onClick = { generate() },
            enabled = !busy && chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Default.AutoAwesome, null)
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    busy -> "Working on your PC…"
                    analysis -> "Analyze selected meetings"
                    else -> "Generate report"
                }
            )
        }
        if (busy) {
            OutlinedButton(onClick = { job?.cancel() }, modifier = Modifier.fillMaxWidth()) { Text("Stop waiting") }
        }
        if (error.isNotBlank()) InfoMessage(error, Color(0xFFFFEEEE), Color(0xFFB33C46))

        outcome?.let { current ->
            OutcomeCard(
                outcome = current,
                analysis = analysis,
                saved = saved,
                onSave = { save() },
                onCopy = { copyReport(context, current) },
                onShare = { shareReport(context, current) },
                onPlaySource = { playSource(it) }
            )
        }
    }
}

@Composable
private fun OutcomeCard(
    outcome: PanelOutcome,
    analysis: Boolean,
    saved: Boolean,
    onSave: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onPlaySource: (AssistantCitation) -> Unit
) {
    val result = outcome.result
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(outcome.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                if (result.abstained) "Insufficient evidence" else "Confidence: " + result.confidence,
                style = MaterialTheme.typography.labelMedium,
                color = Muted
            )
            if (result.abstained) {
                InfoMessage(
                    "The selected meetings do not contain enough evidence to answer this. Nothing was invented.",
                    AmberTint,
                    Amber
                )
            }
            if (result.answer.isNotEmpty()) Text(result.answer)
            InsightLists(result)
            if (analysis && !result.hasInsights && !result.abstained) {
                Text(
                    "No unanswered questions or contradictions were flagged in these meetings.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (result.isSaveable) {
                    OutlinedButton(onClick = onSave, enabled = !saved) {
                        Text(if (saved) "Saved to workspace" else "Save")
                    }
                }
                OutlinedButton(onClick = onCopy) { Text("Copy") }
                OutlinedButton(onClick = onShare) { Text("Share") }
            }
            result.citations.forEach { citation ->
                Card(colors = CardDefaults.cardColors(containerColor = BlueTint)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(citation.title, fontWeight = FontWeight.SemiBold)
                        if (citation.quote.isNotEmpty()) {
                            Text("\u201C" + citation.quote + "\u201D", style = MaterialTheme.typography.bodySmall)
                        }
                        val seconds = citation.startSeconds
                        if (seconds != null) {
                            OutlinedButton(onClick = { onPlaySource(citation) }) {
                                Icon(Icons.Default.PlayArrow, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Play source at ${SpeakerTranscripts.formatTimestamp(seconds)}")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun markdownFor(outcome: PanelOutcome): String =
    AssistantReports.toMarkdown(outcome.title, outcome.question, outcome.result, outcome.meetingTitles)

private fun shareReport(context: Context, outcome: PanelOutcome) {
    val text = markdownFor(outcome)
    if (text.length > REPORT_SHARE_LIMIT) {
        showToast(context, "Too long to share as text.")
        return
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, outcome.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share report"))
    } catch (_: Exception) {
        showToast(context, "No app available to share with.")
    }
}

private fun copyReport(context: Context, outcome: PanelOutcome) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(outcome.title, markdownFor(outcome)))
        showToast(context, "Copied as Markdown")
    } catch (_: Exception) {
        showToast(context, "Could not copy this report.")
    }
}

private fun showToast(context: Context, message: String) =
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
