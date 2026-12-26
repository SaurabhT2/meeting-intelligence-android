package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private data class TranslationLanguageOption(val code: String, val label: String)

private val TRANSLATION_LANGUAGE_OPTIONS = listOf(
    TranslationLanguageOption("hi", "Hindi"),
    TranslationLanguageOption("mr", "Marathi"),
    TranslationLanguageOption("bn", "Bengali"),
    TranslationLanguageOption("gu", "Gujarati"),
    TranslationLanguageOption("ta", "Tamil"),
    TranslationLanguageOption("te", "Telugu"),
    TranslationLanguageOption("kn", "Kannada"),
    TranslationLanguageOption("ml", "Malayalam"),
    TranslationLanguageOption("pa", "Punjabi"),
    TranslationLanguageOption("ur", "Urdu"),
    TranslationLanguageOption("en", "English"),
    TranslationLanguageOption("ar", "Arabic"),
    TranslationLanguageOption("de", "German"),
    TranslationLanguageOption("es", "Spanish"),
    TranslationLanguageOption("fr", "French"),
    TranslationLanguageOption("it", "Italian"),
    TranslationLanguageOption("ja", "Japanese"),
    TranslationLanguageOption("ko", "Korean"),
    TranslationLanguageOption("pt", "Portuguese"),
    TranslationLanguageOption("ru", "Russian"),
    TranslationLanguageOption("zh", "Chinese")
)

/**
 * Native translation panel for saved workspace transcripts. Inference stays on the
 * Windows Local Agent; this client only creates and polls the owner-authenticated API job.
 */
@Composable
internal fun TranscriptTranslationPanel(meeting: MeetingDetail) {
    val context = LocalContext.current
    val backend = remember(context) { WorkspaceServices.from(context).backend }
    val scope = rememberCoroutineScope()
    var selectedLanguage by remember(meeting.meetingId) { mutableStateOf("hi") }
    var menuExpanded by remember { mutableStateOf(false) }
    var busy by remember(meeting.meetingId) { mutableStateOf(false) }
    var message by remember(meeting.meetingId) { mutableStateOf("") }
    var error by remember(meeting.meetingId) { mutableStateOf("") }
    var translation by remember(meeting.meetingId) { mutableStateOf<TranscriptTranslation?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Translate transcript", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Translation runs locally through your Windows Local Agent. The original transcript is never overwritten.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { menuExpanded = true },
                    enabled = !busy
                ) {
                    Text(TRANSLATION_LANGUAGE_OPTIONS.first { it.code == selectedLanguage }.label)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    TRANSLATION_LANGUAGE_OPTIONS.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                selectedLanguage = option.code
                                translation = null
                                message = ""
                                error = ""
                                menuExpanded = false
                            }
                        )
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            error = ""
                            message = "Submitting translation to your Windows Local Agent…"
                            translation = null
                            try {
                                val created = backend.createTranscriptTranslation(
                                    meetingId = meeting.meetingId,
                                    transcriptId = meeting.transcriptId.orEmpty(),
                                    targetLanguage = selectedLanguage
                                )
                                translation = created
                                when (created.status) {
                                    "succeeded" -> message = "Translation completed."
                                    "failed" -> message = "Local translation failed. The original transcript is unchanged."
                                    "queued", "processing" -> {
                                        message = "Queued for local inference. Waiting for the Windows Local Agent…"
                                        var latest = created
                                        for (attempt in 0 until 120) {
                                            delay(2_500)
                                            latest = backend.getTranscriptTranslation(
                                                meetingId = meeting.meetingId,
                                                translationId = created.translationId
                                            )
                                            translation = latest
                                            if (latest.status == "succeeded" || latest.status == "failed") {
                                                break
                                            }
                                        }
                                        message = when (latest.status) {
                                            "succeeded" -> "Translation completed."
                                            "failed" -> "Local translation failed. The original transcript is unchanged."
                                            else -> "Translation is still processing. Keep this meeting open to see the result; the original transcript remains available."
                                        }
                                    }
                                    else -> message = "Translation status: ${created.status}."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: "Unable to translate this transcript."
                                message = ""
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy && meeting.transcriptId != null && meeting.transcript.isNotBlank()
                ) {
                    if (busy) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    } else {
                        Text("Translate locally")
                    }
                }
            }
            if (meeting.transcriptId == null) {
                Text(
                    "This meeting does not expose a saved transcript ID, so translation cannot be started.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = Muted)
            if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            translation?.let { result ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${result.targetLanguage.uppercase(Locale.ROOT)} translation", fontWeight = FontWeight.SemiBold)
                    Text(result.status.replaceFirstChar { it.uppercase() }, color = Muted)
                }
                if (result.status == "failed") {
                    Text(
                        "Translation failed: ${result.errorCode ?: "LOCAL_TRANSLATION_FAILED"}. The source transcript remains unchanged.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (result.status == "succeeded") {
                    if (result.translatedSegments.isEmpty()) {
                        Text(result.translatedText.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        result.translatedSegments.forEach { segment ->
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val metadata = buildList {
                                    segment.start?.let { add(String.format(Locale.ROOT, "%.1fs", it)) }
                                    segment.speakerId?.takeIf { it.isNotBlank() }?.let(::add)
                                }.joinToString(" · ")
                                if (metadata.isNotBlank()) {
                                    Text(metadata, color = Muted, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(segment.originalText, color = Muted, style = MaterialTheme.typography.bodySmall)
                                Text(segment.translatedText, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
