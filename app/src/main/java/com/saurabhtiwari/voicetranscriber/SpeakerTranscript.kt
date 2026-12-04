package com.saurabhtiwari.voicetranscriber

import org.json.JSONArray
import java.util.Locale

/** Word-level timing and optional ASR confidence returned by the API. */
data class TranscriptWord(
    val word: String,
    val startSeconds: Double,
    val endSeconds: Double,
    /** 0..1 ASR probability; null when the provider did not return confidence. */
    val probability: Double?
)

/** One uninterrupted stretch of speech by the same speaker (or by nobody known). */
data class TranscriptTurn(
    val speakerId: String?,
    val label: String?,
    /** Index into the colour palette, in order of first appearance; -1 for unknown speakers. */
    val colorIndex: Int,
    val startSeconds: Double,
    val text: String,
    val words: List<TranscriptWord> = emptyList()
)

data class SpeakerStat(
    val speakerId: String,
    val label: String,
    val colorIndex: Int,
    val seconds: Double,
    /** 0..1 share of all attributed speaking time. */
    val share: Double
)

data class SpeakerTranscript(val turns: List<TranscriptTurn>, val speakers: List<SpeakerStat>) {
    /** False when the server returned no speaker information, so callers show the plain transcript. */
    val hasSpeakers: Boolean get() = speakers.isNotEmpty()
}

/**
 * Turns the server's segments into speaker turns for display.
 * Tolerant by design: missing fields, blank text and unknown speakers never throw.
 * Word timings/confidence are preserved even when adjacent segments are merged into one speaker turn.
 */
object SpeakerTranscripts {
    fun build(segments: JSONArray, speakers: JSONArray): SpeakerTranscript {
        val labels = LinkedHashMap<String, String>()
        val reportedSeconds = HashMap<String, Double>()
        for (i in 0 until speakers.length()) {
            val row = speakers.optJSONObject(i) ?: continue
            val id = row.optNullableString("speaker_id") ?: continue
            labels[id] = row.optNullableString("display_name") ?: row.optNullableString("label") ?: defaultLabel(id)
            reportedSeconds[id] = row.optDouble("speaking_seconds", 0.0).coerceAtLeast(0.0)
        }

        val pieces = readPieces(segments)
        val colorOf = LinkedHashMap<String, Int>()
        for (piece in pieces) {
            val id = piece.speakerId ?: continue
            colorOf.getOrPut(id) { colorOf.size }
            labels.getOrPut(id) { defaultLabel(id) }
        }
        for (id in labels.keys) colorOf.getOrPut(id) { colorOf.size }

        val turns = ArrayList<TranscriptTurn>()
        for (piece in pieces) {
            val last = turns.lastOrNull()
            if (last != null && last.speakerId == piece.speakerId) {
                turns[turns.lastIndex] = last.copy(
                    text = last.text + " " + piece.text,
                    words = last.words + piece.words
                )
            } else {
                turns.add(
                    TranscriptTurn(
                        speakerId = piece.speakerId,
                        label = piece.speakerId?.let { labels[it] },
                        colorIndex = piece.speakerId?.let { colorOf[it] } ?: -1,
                        startSeconds = piece.start,
                        text = piece.text,
                        words = piece.words
                    )
                )
            }
        }

        val computed = HashMap<String, Double>()
        for (piece in pieces) {
            val id = piece.speakerId ?: continue
            computed[id] = (computed[id] ?: 0.0) + (piece.end - piece.start)
        }
        val ids = colorOf.keys.sortedBy { colorOf[it] }
        val seconds = ids.associateWith { id -> reportedSeconds[id]?.takeIf { it > 0.0 } ?: computed[id] ?: 0.0 }
        val total = seconds.values.sum()
        val stats = ids.map { id ->
            SpeakerStat(
                speakerId = id,
                label = labels[id] ?: defaultLabel(id),
                colorIndex = colorOf.getValue(id),
                seconds = seconds.getValue(id),
                share = if (total > 0.0) seconds.getValue(id) / total else 0.0
            )
        }
        return SpeakerTranscript(turns, stats)
    }

    private class Piece(
        val speakerId: String?,
        val start: Double,
        val end: Double,
        val text: String,
        val words: List<TranscriptWord>
    )

    private fun readPieces(segments: JSONArray): List<Piece> {
        val pieces = ArrayList<Piece>()
        for (i in 0 until segments.length()) {
            val row = segments.optJSONObject(i) ?: continue
            val text = row.optString("text").trim()
            if (text.isEmpty()) continue
            val start = row.optDouble("start", 0.0).let { if (it.isNaN()) 0.0 else it.coerceAtLeast(0.0) }
            val end = row.optDouble("end", start).let { if (it.isNaN()) start else it.coerceAtLeast(start) }
            pieces.add(Piece(row.optNullableString("speaker_id"), start, end, text, readWords(row.optJSONArray("words"), start, end)))
        }
        return pieces
    }

    private fun readWords(rows: JSONArray?, segmentStart: Double, segmentEnd: Double): List<TranscriptWord> {
        if (rows == null) return emptyList()
        val words = ArrayList<TranscriptWord>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val word = row.optString("word").trim()
            if (word.isEmpty()) continue
            val startValue = row.optDouble("start", segmentStart)
            val endValue = row.optDouble("end", segmentEnd)
            val start = (if (startValue.isNaN()) segmentStart else startValue).coerceAtLeast(0.0)
            val end = (if (endValue.isNaN()) segmentEnd else endValue).coerceAtLeast(start)
            val rawProbability = if (row.has("probability") && !row.isNull("probability")) row.optDouble("probability", Double.NaN) else Double.NaN
            val probability = rawProbability.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
            words.add(TranscriptWord(word, start, end, probability))
        }
        return words
    }

    fun segmentLines(segments: JSONArray): List<TranscriptTurn> =
        readPieces(segments).map { TranscriptTurn(null, null, -1, it.start, it.text, it.words) }

    /** speaker_3 -> Speaker 3; anything else is shown as it came. */
    fun defaultLabel(speakerId: String): String {
        val number = Regex("^speaker[_ -]?(\\d+)$", RegexOption.IGNORE_CASE).find(speakerId)?.groupValues?.get(1)
        return if (number != null) "Speaker $number" else speakerId
    }

    fun formatTimestamp(seconds: Double): String {
        val total = seconds.toLong().coerceAtLeast(0L)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val secs = total % 60
        return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
        else String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }

    /** Millisecond-resolution clock for individual transcript words. */
    fun formatWordTimestamp(seconds: Double): String {
        val safeSeconds = if (seconds.isFinite()) seconds.coerceAtLeast(0.0) else 0.0
        val totalMillis = (safeSeconds * 1000.0).toLong()
        val hours = totalMillis / 3_600_000
        val minutes = (totalMillis % 3_600_000) / 60_000
        val secs = (totalMillis % 60_000) / 1000
        val millis = totalMillis % 1000
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d.%03d", hours, minutes, secs, millis)
        } else {
            String.format(Locale.ROOT, "%d:%02d.%03d", minutes, secs, millis)
        }
    }
}
