package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.TimeZone

// Phase 6 completion UI (P6-03 venues, P6-04 in-record map, P6-08 conference/offsite mode).
// All three are stateless apart from local form fields: data and actions come from LocationIntelligenceCard.

private val StartColor = Color(0xFF1F4F91)
private val EndColor = Color(0xFF15803D)
private val GridColor = Color(0xFFB8C0CC)

private fun describePoint(point: LocationMapPoint): String {
    val place = point.venueLabel
        ?: (String.format(java.util.Locale.US, "%.3f, %.3f", point.latitude, point.longitude))
    return point.boundary.uppercase() + ": " + place + " (" + point.precision + ")"
}

/**
 * In-record map. Draws a tile-free plot from the API's normalised positions, so viewing a meeting never
 * contacts a map provider. A real map app opens only after the user reads the disclosure and confirms.
 */
@Composable
internal fun LocationMapPlotView(plot: LocationMapPlot, onOpenMap: (latitude: Double, longitude: Double) -> Unit) {
    var handoffTarget by remember { mutableStateOf<LocationMapPoint?>(null) }

    if (!plot.hasPlot) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (plot.status == "consent_required") "Location consent is off for this meeting, so no map is shown."
                else "No coordinates were saved for this meeting, so there is nothing to plot.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
            plot.labels.forEach { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        return
    }

    val summary = "Location plot. " + plot.points.joinToString("; ") { describePoint(it) } +
        (plot.straightLineMeters?.let { ". Straight-line distance " + formatMeters(it) } ?: "")
    val start = plot.points.firstOrNull { it.boundary == "start" }
    val end = plot.points.firstOrNull { it.boundary == "end" }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .semantics { contentDescription = summary }
        ) {
            val inset = size.width * 0.1f
            val span = size.width - inset * 2f
            fun px(x: Float) = inset + x * span
            fun py(y: Float) = inset + y * span

            drawRect(
                color = GridColor,
                topLeft = Offset(inset, inset),
                size = Size(span, span),
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            )
            if (start != null && end != null) {
                drawLine(
                    color = Color(0xFF64748B),
                    start = Offset(px(start.x), py(start.y)),
                    end = Offset(px(end.x), py(end.y)),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                )
            }
            plot.points.forEach { point ->
                val centre = Offset(px(point.x), py(point.y))
                val color = if (point.boundary == "start") StartColor else EndColor
                point.uncertaintyFraction?.let { fraction ->
                    val radius = (fraction * span).coerceAtLeast(6.dp.toPx())
                    drawCircle(color = color.copy(alpha = 0.15f), radius = radius, center = centre)
                    drawCircle(color = color.copy(alpha = 0.45f), radius = radius, center = centre, style = Stroke(width = 1.dp.toPx()))
                }
                drawCircle(color = color, radius = 6.dp.toPx(), center = centre)
            }
            plot.scaleBarFraction?.let { fraction ->
                val y = size.height - inset / 2f
                drawLine(
                    color = Color(0xFF64748B),
                    start = Offset(inset, y),
                    end = Offset(inset + fraction * span, y),
                    strokeWidth = 3.dp.toPx()
                )
            }
        }
        plot.points.forEach { Text(describePoint(it), color = Muted, style = MaterialTheme.typography.bodySmall) }
        plot.scaleBarMeters?.let { Text("Scale bar: " + formatMeters(it) + " · north is up", color = Muted, style = MaterialTheme.typography.bodySmall) }
        plot.straightLineMeters?.let { Text("Straight-line distance: " + formatMeters(it), color = Muted, style = MaterialTheme.typography.bodySmall) }
        if (plot.points.any { it.uncertaintyFraction != null }) {
            Text("Shaded circles show the rounding uncertainty of approximate locations.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("No basemap: nothing is loaded from a map provider to draw this plot.", color = Muted, style = MaterialTheme.typography.bodySmall)
        plot.points.forEach { point ->
            OutlinedButton(onClick = { handoffTarget = point }, modifier = Modifier.fillMaxWidth()) {
                Text("Open " + point.boundary + " in a map app…")
            }
        }
    }

    handoffTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { handoffTarget = null },
            title = { Text("Open a map app?") },
            text = { Text(plot.handoffDisclosure) },
            confirmButton = {
                TextButton(onClick = {
                    handoffTarget = null
                    onOpenMap(target.latitude, target.longitude)
                }) { Text("Open map") }
            },
            dismissButton = { TextButton(onClick = { handoffTarget = null }) { Text("Cancel") } }
        )
    }
}

/**
 * Saved venues. Suggestions come only from the user's own saved venues and are applied by an explicit tap.
 * [suggestionsFor] names the snapshot the [suggestions] were requested for, so a different selection shows none.
 */
@Composable
internal fun VenueLibraryCard(
    enabled: Boolean,
    snapshotChoices: List<SnapshotChoice>,
    venues: List<LocationVenueSummary>,
    suggestions: List<LocationVenueSuggestion>,
    suggestionsFor: String?,
    busy: Boolean,
    onSave: (snapshotId: String, name: String) -> Unit,
    onSuggest: (snapshotId: String) -> Unit,
    onApply: (snapshotId: String, venueId: String) -> Unit,
    onDelete: (LocationVenueSummary) -> Unit
) {
    var selectedSnapshotId by rememberSaveable { mutableStateOf("") }
    var venueName by rememberSaveable { mutableStateOf("") }
    var pickerExpanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LocationVenueSummary?>(null) }
    val selected = snapshotChoices.firstOrNull { it.id == selectedSnapshotId }
    val visibleSuggestions = if (selected != null && suggestionsFor == selected.id) suggestions else emptyList()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Saved venues", fontWeight = FontWeight.SemiBold)
        Text(
            "Name a place once and reuse it. Matching uses only your own saved venues, never an outside lookup, and a suggestion is applied only when you tap it.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
        if (!enabled) {
            Text("Turn on location tagging to use saved venues.", color = Muted, style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Box {
            OutlinedButton(
                onClick = { pickerExpanded = true },
                enabled = snapshotChoices.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(selected?.label ?: if (snapshotChoices.isEmpty()) "Load a meeting with a saved location first" else "Choose a snapshot")
            }
            DropdownMenu(expanded = pickerExpanded, onDismissRequest = { pickerExpanded = false }) {
                snapshotChoices.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(choice.label) },
                        onClick = { selectedSnapshotId = choice.id; pickerExpanded = false }
                    )
                }
            }
        }
        OutlinedTextField(
            value = venueName,
            onValueChange = { venueName = it.take(200) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Venue name") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { selected?.let { onSave(it.id, venueName.trim()); venueName = "" } },
                enabled = selected != null && venueName.isNotBlank() && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Save as venue") }
            OutlinedButton(
                onClick = { selected?.let { onSuggest(it.id) } },
                enabled = selected != null && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Suggest") }
        }
        visibleSuggestions.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.name + " · " + formatMeters(item.distanceMeters) + " away", modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { selected?.let { onApply(it.id, item.venueId) } },
                    enabled = !busy
                ) { Text("Use") }
            }
        }
        venues.forEach { venue ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(venue.name + " · radius " + venue.radiusMeters + " m", modifier = Modifier.weight(1f))
                TextButton(onClick = { pendingDelete = venue }, enabled = !busy) { Text("Delete") }
            }
        }
        if (venues.isEmpty()) Text("No saved venues yet.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }

    pendingDelete?.let { venue ->
        ConfirmDialog(
            title = "Delete saved venue?",
            message = "\"" + venue.name + "\" will be removed. Labels already applied to snapshots stay as they are.",
            confirmLabel = "Delete",
            onConfirm = { pendingDelete = null; onDelete(venue) },
            onDismiss = { pendingDelete = null }
        )
    }
}

/** Conference and offsite mode: group meetings into a named multi-day event and read a per-day briefing. */
@Composable
internal fun LocationEventsCard(
    enabled: Boolean,
    loadedMeetingId: String,
    events: List<LocationEventSummary>,
    briefing: LocationEventBriefing?,
    busy: Boolean,
    onCreate: (name: String, kind: String, startsOn: String, endsOn: String, timezone: String, venue: String?) -> Unit,
    onAttach: (eventId: String) -> Unit,
    onDetach: (eventId: String) -> Unit,
    onShowBriefing: (eventId: String) -> Unit,
    onDelete: (eventId: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("conference") }
    var startsOn by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var endsOn by rememberSaveable { mutableStateOf("") }
    var timezone by rememberSaveable { mutableStateOf(TimeZone.getDefault().id) }
    var venue by rememberSaveable { mutableStateOf("") }
    var selectedEventId by rememberSaveable { mutableStateOf("") }
    var pickerExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val selected = events.firstOrNull { it.id == selectedEventId }
    val windowOk = isValidEventWindow(startsOn, endsOn.ifBlank { startsOn })
    val zoneOk = isKnownTimeZone(timezone)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Conference and offsite mode", fontWeight = FontWeight.SemiBold)
        Text(
            "Group meetings from a multi-day conference or offsite. Grouping is explicit: only meetings you attach are included, and nothing is guessed from dates or places.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
        if (!enabled) {
            Text("Turn on location tagging to use events.", color = Muted, style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(200) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Event name") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { kind = "conference" }, modifier = Modifier.weight(1f)) {
                Text(if (kind == "conference") "✓ Conference" else "Conference")
            }
            OutlinedButton(onClick = { kind = "offsite" }, modifier = Modifier.weight(1f)) {
                Text(if (kind == "offsite") "✓ Offsite" else "Offsite")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = startsOn,
                onValueChange = { startsOn = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("First day (yyyy-mm-dd)") }
            )
            OutlinedTextField(
                value = endsOn,
                onValueChange = { endsOn = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Last day (optional)") }
            )
        }
        OutlinedTextField(
            value = timezone,
            onValueChange = { timezone = it.take(64) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Time zone, for example Asia/Kolkata") }
        )
        OutlinedTextField(
            value = venue,
            onValueChange = { venue = it.take(500) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Venue (optional)") }
        )
        if (!windowOk) {
            Text(
                "Use dates like 2026-12-01; the last day cannot be before the first and an event can span at most 31 days.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (!zoneOk) {
            Text("Unknown time zone. Use a name like Asia/Kolkata or UTC.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Button(
            onClick = {
                onCreate(name.trim(), kind, startsOn.trim(), endsOn.trim().ifBlank { startsOn.trim() }, timezone.trim(), venue.trim().ifBlank { null })
                name = ""
                venue = ""
            },
            enabled = name.isNotBlank() && windowOk && zoneOk && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Create event") }

        Box {
            OutlinedButton(
                onClick = { pickerExpanded = true },
                enabled = events.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    selected?.let { it.name + " · " + it.startsOn + " · " + it.meetingCount + " meeting" + (if (it.meetingCount == 1) "" else "s") }
                        ?: if (events.isEmpty()) "No events yet" else "Choose an event"
                )
            }
            DropdownMenu(expanded = pickerExpanded, onDismissRequest = { pickerExpanded = false }) {
                events.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.name + " · " + item.kind + " · " + item.startsOn) },
                        onClick = { selectedEventId = item.id; pickerExpanded = false }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { selected?.let { onAttach(it.id) } },
                enabled = selected != null && loadedMeetingId.isNotBlank() && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Attach meeting") }
            OutlinedButton(
                onClick = { selected?.let { onDetach(it.id) } },
                enabled = selected != null && loadedMeetingId.isNotBlank() && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Remove") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { selected?.let { onShowBriefing(it.id) } },
                enabled = selected != null && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Show briefing") }
            TextButton(
                onClick = { confirmDelete = true },
                enabled = selected != null && !busy,
                modifier = Modifier.weight(1f)
            ) { Text("Delete event") }
        }

        briefing?.let { result ->
            Text(
                result.name + " · " + result.meetingCount + " meeting" + (if (result.meetingCount == 1) "" else "s") + " · " + result.timezone,
                fontWeight = FontWeight.SemiBold
            )
            if (result.venues.isNotEmpty()) {
                Text("Venues: " + result.venues.joinToString(", "), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            result.days.forEach { day ->
                Text(day.date + if (day.outsideWindow) " · outside the event dates" else "", fontWeight = FontWeight.Medium)
                if (day.lines.isEmpty()) Text("No meetings attached for this day.", color = Muted, style = MaterialTheme.typography.bodySmall)
                day.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            if (result.linkedEntities.isNotEmpty()) {
                Text("Linked accounts and projects: " + result.linkedEntities.joinToString(", "), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            if (result.inferencePolicy.isNotBlank()) {
                Text(result.inferencePolicy, color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    if (confirmDelete && selected != null) {
        ConfirmDialog(
            title = "Delete event?",
            message = "\"" + selected.name + "\" will be removed. Its meetings, transcripts and recordings are kept.",
            confirmLabel = "Delete",
            onConfirm = { confirmDelete = false; selectedEventId = ""; onDelete(selected.id) },
            onDismiss = { confirmDelete = false }
        )
    }
}
